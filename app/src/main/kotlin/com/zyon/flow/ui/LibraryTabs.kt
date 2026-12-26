/**
 * Flow — the two library pages.
 *
 * HomeTab is the landing page: a studio launchpad with quick actions,
 * followed by the most recent edits and saved recipes. PhotosTab is the full
 * edge-to-edge library with filters, spring-animated sort order cycling,
 * floating Liquid Glass multi-select bar, albums, and project actions.
 *
 * Performance discipline:
 * - AGSL `.liquidGlass` is reserved strictly for fixed floating chrome
 *   (multi-select bar), never on scrolling grid tiles.
 * - Tactile card/tile press physics run purely in the draw/graphicsLayer phase
 *   (`tactilePressScale`) with zero recompositions on touch.
 * - `ImageBitmap` wrappers, paths, and filtered collections are memoized.
 */

package com.zyon.flow.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zyon.flow.R
import com.zyon.flow.edit.Album
import com.zyon.flow.edit.AlbumStore
import com.zyon.flow.edit.Project
import com.zyon.flow.edit.Recipe
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCanvas
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowDanger
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowGlassRimTop
import com.zyon.flow.ui.theme.FlowHeadline
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowLiquidGlassDefaults
import com.zyon.flow.ui.theme.FlowMono
import com.zyon.flow.ui.theme.FlowOnPrimary
import com.zyon.flow.ui.theme.FlowOutline
import com.zyon.flow.ui.theme.FlowSurface
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.LiquidGlassBar
import com.zyon.flow.ui.theme.LiquidGlassScope
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.glass
import com.zyon.flow.ui.theme.glassControl
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private enum class PhotoFilter { ALL, FAVOURITES, ALBUMS }

private enum class PhotoSort {
    RECENT,
    OLDEST,
    FAVOURITES,
    ;

    fun next(): PhotoSort = when (this) {
        RECENT -> OLDEST
        OLDEST -> FAVOURITES
        FAVOURITES -> RECENT
    }
}

/** Shared clearance for the floating Liquid Glass top header + status bar. */
@Composable
private fun topChromeClearance() =
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 76.dp

/** Shared clearance for the taller 70dp floating Liquid Glass bottom dock + navigation bar. */
@Composable
private fun bottomDockClearance() =
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 108.dp

/**
 * Zero-recomposition tactile press spring running purely in the graphicsLayer draw phase.
 * Keeps scrolling grids and dense cards locked at 60/120fps while preserving LiquidMotion feel.
 */
@Composable
private fun Modifier.tactilePressScale(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.97f,
): Modifier {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactionSource, pressedScale) {
        var pressCount = 0
        var animJob: Job? = null
        interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is PressInteraction.Press -> {
                    pressCount++
                    if (pressCount == 1) {
                        animJob?.cancel()
                        animJob = launch { scale.animateTo(pressedScale, LiquidMotion.PressSpring) }
                    }
                }
                is PressInteraction.Release,
                is PressInteraction.Cancel -> {
                    pressCount = (pressCount - 1).coerceAtLeast(0)
                    if (pressCount == 0) {
                        animJob?.cancel()
                        animJob = launch { scale.animateTo(1f, LiquidMotion.PressSpring) }
                    }
                }
            }
        }
    }
    return graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
    }
}

// ================================================================ INÍCIO

@Composable
internal fun HomeTab(
    projects: List<Project>,
    thumbs: Map<Long, Bitmap>,
    albums: List<Album>,
    recipes: List<Recipe>,
    onImport: () -> Unit,
    onEditLatest: () -> Unit = {},
    onImportCube: () -> Unit,
    onBatch: () -> Unit,
    onApplyRecipe: (Recipe) -> Unit,
    onOpen: (Project) -> Unit,
    onSeeAll: () -> Unit,
    onToggleFavorite: (Project) -> Unit,
    onDuplicate: (Project) -> Unit,
    onDelete: (Project) -> Unit,
    onAlbumsChanged: (List<Album>) -> Unit,
    onRequestThumb: (Project) -> Unit = {},
) {
    val context = LocalContext.current
    val recent = remember(projects) { projects.take(3) }
    val topRecipes = remember(recipes) { recipes.take(5) }
    var actionTarget by remember { mutableStateOf<Project?>(null) }

    val topClearance = topChromeClearance()
    val dockClearance = bottomDockClearance()
    val gridPadding = remember(topClearance, dockClearance) {
        PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topClearance,
            bottom = dockClearance,
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = gridPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // ---- Asymmetric Studio Launchpad
        item(key = "home_launchpad", contentType = "launchpad", span = { GridItemSpan(3) }) {
            StudioLaunchpad(
                onImport = onImport,
                onEditLatest = onEditLatest,
                onImportCube = onImportCube,
                onBatch = onBatch,
            )
        }

        // ---- Contact Sheet: Recent Edits
        item(key = "home_recent_header", contentType = "section_header", span = { GridItemSpan(3) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp, bottom = 4.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.home_recent),
                    color = FlowText,
                    fontFamily = FlowHeadline,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.15).sp,
                )
                Text(
                    text = stringResource(R.string.home_see_all),
                    color = if (projects.isNotEmpty()) FlowCream else FlowOutline,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = projects.isNotEmpty(), onClick = onSeeAll)
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }

        if (recent.isEmpty()) {
            item(key = "home_empty", contentType = "empty", span = { GridItemSpan(3) }) {
                EmptyLibrary(onImport)
            }
        } else {
            items(recent, key = { it.id }, contentType = { "contact_tile" }) { p ->
                val tag = p.lookTag()
                val pct = if (tag != null && !p.lutKey.isNullOrBlank()) {
                    " · ${(p.lutIntensity * 100).toInt()}%"
                } else {
                    ""
                }
                val caption = (tag ?: stringResource(R.string.lib_custom_look)) + pct
                val thumb = thumbs[p.id]
                LaunchedEffect(p.id, p.updatedAt, thumb == null) {
                    if (thumb == null) onRequestThumb(p)
                }
                ContactSheetTile(
                    thumb = thumb,
                    caption = caption,
                    onClick = { onOpen(p) },
                    onLongClick = { actionTarget = p },
                )
            }
        }

        // ---- Saved Recipes Unified Darkroom Panel
        if (topRecipes.isNotEmpty()) {
            item(key = "home_recipes", contentType = "recipes", span = { GridItemSpan(3) }) {
                SavedRecipesPanel(
                    recipes = topRecipes,
                    totalCount = recipes.size,
                    fallbackThumb = recent.firstOrNull()?.let { thumbs[it.id] },
                    onApply = onApplyRecipe,
                )
            }
        }

        if (projects.isNotEmpty()) {
            item(key = "home_footer", contentType = "footer", span = { GridItemSpan(3) }) {
                LibraryFooter(projects.size)
            }
        }
    }

    actionTarget?.let { target ->
        PhotoActionDialog(
            project = target,
            albums = albums,
            currentAlbum = null,
            onDismiss = { actionTarget = null },
            onToggleFavorite = {
                onToggleFavorite(target)
                actionTarget = null
            },
            onDuplicate = {
                onDuplicate(target)
                actionTarget = null
            },
            onAddToAlbum = { album ->
                onAlbumsChanged(AlbumStore.add(context, album.id, listOf(target.id)))
                actionTarget = null
            },
            onRemoveFromAlbum = null,
            onDelete = {
                actionTarget = null
                onDelete(target)
            },
        )
    }
}

@Composable
private fun StudioLaunchpad(
    onImport: () -> Unit,
    onEditLatest: () -> Unit,
    onImportCube: () -> Unit,
    onBatch: () -> Unit,
) {
    val primaryInteraction = remember { MutableInteractionSource() }
    val latestInteraction = remember { MutableInteractionSource() }
    val cubeInteraction = remember { MutableInteractionSource() }
    val batchInteraction = remember { MutableInteractionSource() }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Primary editorial pure-white CTA card with elastic tactile press physics
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tactilePressScale(primaryInteraction, pressedScale = 0.975f)
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(20.dp),
                    ambientColor = Color.Black.copy(alpha = 0.55f),
                    spotColor = Color.Black.copy(alpha = 0.72f),
                )
                .clip(RoundedCornerShape(20.dp))
                .background(FlowCream)
                .clickable(
                    interactionSource = primaryInteraction,
                    indication = null,
                    onClick = onImport,
                )
                .padding(horizontal = 18.dp, vertical = 17.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.hero_cta),
                    color = FlowOnPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.home_new_photo_hint),
                    color = FlowOnPrimary.copy(alpha = 0.72f),
                    fontSize = 13.sp,
                )
            }
            Spacer(Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(FlowOnPrimary),
                contentAlignment = Alignment.Center,
            ) {
                CameraPlusGlyph(FlowCream)
            }
        }

        // Quick-open latest camera roll shot pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .tactilePressScale(latestInteraction, pressedScale = 0.975f)
                .glassControl(
                    shape = RoundedCornerShape(16.dp),
                    tint = GlassTint.ACTIVE,
                    elevation = 6.dp,
                )
                .clickable(
                    interactionSource = latestInteraction,
                    indication = null,
                    onClick = onEditLatest,
                )
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LatestPhotoGlyph(FlowCream)
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = stringResource(R.string.v19_home_edit_latest),
                        color = FlowCream,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.v19_home_edit_latest_hint),
                        color = FlowTextDim,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "→",
                color = FlowCream.copy(alpha = 0.85f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        // Secondary 2-column smoked darkroom glass quick action tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .tactilePressScale(cubeInteraction, pressedScale = 0.968f)
                    .glassControl(
                        shape = RoundedCornerShape(16.dp),
                        tint = GlassTint.CONTROL,
                        elevation = 6.dp,
                    )
                    .clickable(
                        interactionSource = cubeInteraction,
                        indication = null,
                        onClick = onImportCube,
                    )
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                CubeOutlineGlyph(FlowCream)
                Text(
                    text = stringResource(R.string.home_import_cube),
                    color = FlowText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .tactilePressScale(batchInteraction, pressedScale = 0.968f)
                    .glassControl(
                        shape = RoundedCornerShape(16.dp),
                        tint = GlassTint.CONTROL,
                        elevation = 6.dp,
                    )
                    .clickable(
                        interactionSource = batchInteraction,
                        indication = null,
                        onClick = onBatch,
                    )
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                BatchGlyph(FlowCream)
                Text(
                    text = stringResource(R.string.home_batch_edit),
                    color = FlowText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactSheetTile(
    thumb: Bitmap?,
    caption: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val imageBitmap = remember(thumb) { thumb?.asImageBitmap() }

    Column(
        modifier = Modifier.tactilePressScale(interaction, pressedScale = 0.965f),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(14.dp))
                .background(FlowElevated)
                .border(1.dp, FlowGlassRimTop.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .combinedClickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onClick,
                    onLongClick = onLongClick,
                ),
        ) {
            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = caption,
            color = FlowTextDim,
            fontFamily = FlowMono,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SavedRecipesPanel(
    recipes: List<Recipe>,
    totalCount: Int,
    fallbackThumb: Bitmap?,
    onApply: (Recipe) -> Unit,
) {
    val fallbackImage = remember(fallbackThumb) { fallbackThumb?.asImageBitmap() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.home_saved_recipes),
                color = FlowText,
                fontFamily = FlowHeadline,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.15).sp,
            )
            Text(
                text = stringResource(R.string.lib_stat_recipes, totalCount),
                color = FlowOutline,
                fontFamily = FlowMono,
                fontSize = 12.sp,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glass(
                    shape = RoundedCornerShape(18.dp),
                    tint = GlassTint.PANEL,
                    elevation = 8.dp,
                ),
        ) {
            recipes.forEachIndexed { idx, recipe ->
                if (idx > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(FlowGlassRimTop.copy(alpha = 0.08f)),
                    )
                }
                val rowInteraction = remember(recipe.id) { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePressScale(rowInteraction, pressedScale = 0.985f)
                        .clickable(
                            interactionSource = rowInteraction,
                            indication = null,
                            onClick = { onApply(recipe) },
                        )
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(FlowElevated)
                                .border(1.dp, FlowGlassRimTop.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (fallbackImage != null) {
                                Image(
                                    bitmap = fallbackImage,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    filterQuality = FilterQuality.Medium,
                                    alpha = 0.45f,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Text(
                                text = recipe.badgeText(),
                                color = FlowCream,
                                fontFamily = FlowMono,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = recipe.name,
                                color = FlowText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = recipe.summaryNote().ifBlank { recipe.badgeText() }
                            Text(
                                text = meta,
                                color = FlowOutline,
                                fontFamily = FlowMono,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .glassControl(
                                shape = RoundedCornerShape(999.dp),
                                tint = GlassTint.CONTROL,
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_recipe_apply),
                            color = FlowText,
                            fontFamily = FlowMono,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPlusGlyph(tint: Color) {
    Box(
        Modifier
            .size(18.dp)
            .drawWithCache {
                val w = size.minDimension * 0.10f
                val stroke = Stroke(width = w)
                val bodyTopLeft = Offset(size.width * 0.10f, size.height * 0.24f)
                val bodySize = Size(size.width * 0.80f, size.height * 0.60f)
                val corner = CornerRadius(size.minDimension * 0.14f)
                val lensRadius = size.minDimension * 0.16f
                val lensCenter = Offset(size.width * 0.50f, size.height * 0.54f)
                val topStart = Offset(size.width * 0.34f, size.height * 0.16f)
                val topEnd = Offset(size.width * 0.66f, size.height * 0.16f)
                onDrawBehind {
                    drawRoundRect(tint, topLeft = bodyTopLeft, size = bodySize, cornerRadius = corner, style = stroke)
                    drawCircle(tint, radius = lensRadius, center = lensCenter, style = stroke)
                    drawLine(tint, topStart, topEnd, strokeWidth = w, cap = StrokeCap.Round)
                }
            },
    )
}

@Composable
private fun LatestPhotoGlyph(tint: Color) {
    Box(
        Modifier
            .size(18.dp)
            .drawWithCache {
                val s = size.minDimension
                val w = s * 0.10f
                val stroke = Stroke(width = w, cap = StrokeCap.Round)
                val center = Offset(s * 0.50f, s * 0.50f)
                val radius = s * 0.39f
                val handTop = Offset(s * 0.50f, s * 0.27f)
                val handRight = Offset(s * 0.67f, s * 0.57f)
                onDrawBehind {
                    drawCircle(tint, radius = radius, center = center, style = stroke)
                    drawLine(tint, center, handTop, strokeWidth = w, cap = StrokeCap.Round)
                    drawLine(tint, center, handRight, strokeWidth = w, cap = StrokeCap.Round)
                }
            },
    )
}

@Composable
private fun CubeOutlineGlyph(tint: Color) {
    Box(
        Modifier
            .size(17.dp)
            .drawWithCache {
                val w = size.minDimension * 0.10f
                val stroke = Stroke(width = w)
                val s = size.minDimension
                val hex = Path().apply {
                    moveTo(s * 0.5f, s * 0.08f)
                    lineTo(s * 0.88f, s * 0.29f)
                    lineTo(s * 0.88f, s * 0.71f)
                    lineTo(s * 0.5f, s * 0.92f)
                    lineTo(s * 0.12f, s * 0.71f)
                    lineTo(s * 0.12f, s * 0.29f)
                    close()
                }
                val center = Offset(s * 0.5f, s * 0.5f)
                val leftTop = Offset(s * 0.12f, s * 0.29f)
                val rightTop = Offset(s * 0.88f, s * 0.29f)
                val bottom = Offset(s * 0.5f, s * 0.92f)
                onDrawBehind {
                    drawPath(hex, tint, style = stroke)
                    drawLine(tint, leftTop, center, strokeWidth = w)
                    drawLine(tint, rightTop, center, strokeWidth = w)
                    drawLine(tint, center, bottom, strokeWidth = w)
                }
            },
    )
}

// ================================================================ MINHAS FOTOS

@Composable
internal fun LiquidGlassScope.PhotosTab(
    projects: List<Project>,
    thumbs: Map<Long, Bitmap>,
    albums: List<Album>,
    onImport: () -> Unit,
    onOpen: (Project) -> Unit,
    onToggleFavorite: (Project) -> Unit,
    onDuplicate: (Project) -> Unit,
    onDelete: (Project) -> Unit,
    onDeleteMany: (List<Project>) -> Unit,
    onAlbumsChanged: (List<Album>) -> Unit,
    onRequestThumb: (Project) -> Unit = {},
) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf(PhotoFilter.ALL) }
    var sort by remember { mutableStateOf(PhotoSort.RECENT) }
    var selectedAlbumId by remember { mutableStateOf<Long?>(null) }
    var creatingAlbum by remember { mutableStateOf(false) }
    var deletingAlbum by remember { mutableStateOf<Album?>(null) }
    var actionTarget by remember { mutableStateOf<Project?>(null) }

    // multi-select state
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var bulkAlbumPicker by remember { mutableStateOf(false) }

    // Always look up the live Album so edits/removals never show stale contents.
    val selectedAlbum = remember(albums, selectedAlbumId) {
        albums.firstOrNull { it.id == selectedAlbumId }
    }
    val inAlbumGrid = filter == PhotoFilter.ALBUMS && selectedAlbum == null

    val favourites = remember(projects) { projects.filter { it.favorite } }
    val filtered = remember(projects, favourites, filter, selectedAlbum) {
        when (filter) {
            PhotoFilter.ALL -> projects
            PhotoFilter.FAVOURITES -> favourites
            PhotoFilter.ALBUMS -> selectedAlbum?.let { a -> projects.filter { it.id in a.projectIds } } ?: emptyList()
        }
    }
    val shown = remember(filtered, sort) {
        when (sort) {
            PhotoSort.RECENT -> filtered.sortedByDescending { it.updatedAt }
            PhotoSort.OLDEST -> filtered.sortedBy { it.updatedAt }
            PhotoSort.FAVOURITES -> filtered.sortedWith(
                compareByDescending<Project> { it.favorite }.thenByDescending { it.updatedAt },
            )
        }
    }

    // Precompute album counts and cover projects once per project/album change rather than per item recomposition.
    val albumMeta = remember(albums, projects) {
        val byId = projects.associateBy { it.id }
        albums.associate { album ->
            var count = 0
            var coverProject: Project? = null
            for (id in album.projectIds) {
                val p = byId[id]
                if (p != null) {
                    if (coverProject == null) coverProject = p
                    count++
                }
            }
            album.id to (count to coverProject)
        }
    }

    // Keep selection ids valid if projects change
    val validSelectedIds = remember(selectedIds, shown) {
        val visibleSet = shown.map { it.id }.toSet()
        selectedIds.intersect(visibleSet)
    }

    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
    }

    val topClearance = topChromeClearance()
    val baseDockClearance = bottomDockClearance()
    val showSelectionBar = selecting && !inAlbumGrid
    val selectionClearance by animateDpAsState(
        targetValue = if (showSelectionBar) 66.dp else 0.dp,
        animationSpec = LiquidMotion.IndicatorDpSpring,
        label = "selectionDockClearance",
    )
    val totalBottom = baseDockClearance + selectionClearance
    val gridPadding = remember(topClearance, totalBottom) {
        PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topClearance,
            bottom = totalBottom,
        )
    }

    Box(Modifier.fillMaxSize()) {
        // Full-bleed edge-to-edge scrolling grid: header, filters, toolbar, and photos
        // all glide seamlessly behind the floating top glass header & bottom glass dock.
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = gridPadding,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            // ---- title row with quick tactile import action
            item(key = "photos_title", contentType = "title", span = { GridItemSpan(2) }) {
                val importInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.nav_photos),
                            color = FlowText,
                            fontFamily = FlowHeadline,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                        )
                        Text(
                            text = stringResource(R.string.photos_sub),
                            color = FlowTextDim,
                            fontSize = 13.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .tactilePressScale(importInteraction, pressedScale = 0.93f)
                            .shadow(
                                elevation = 8.dp,
                                shape = CircleShape,
                                ambientColor = Color.Black.copy(alpha = 0.45f),
                                spotColor = Color.Black.copy(alpha = 0.65f),
                            )
                            .clip(CircleShape)
                            .background(FlowCream)
                            .clickable(
                                interactionSource = importInteraction,
                                indication = null,
                                onClick = onImport,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlusGlyph(FlowOnPrimary, glyphSize = 18.dp)
                    }
                }
            }

            // ---- filter pills
            item(key = "photos_filters", contentType = "filters", span = { GridItemSpan(2) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterPill(
                        text = stringResource(R.string.filter_all) + " " + projects.size,
                        active = filter == PhotoFilter.ALL,
                        icon = null,
                    ) {
                        filter = PhotoFilter.ALL
                        selectedAlbumId = null
                        exitSelection()
                    }
                    FilterPill(
                        text = stringResource(R.string.filter_fav) + " " + favourites.size,
                        active = filter == PhotoFilter.FAVOURITES,
                        icon = "♥",
                    ) {
                        filter = PhotoFilter.FAVOURITES
                        selectedAlbumId = null
                        exitSelection()
                    }
                    FilterPill(
                        text = stringResource(R.string.filter_albums) + if (albums.isNotEmpty()) " ${albums.size}" else "",
                        active = filter == PhotoFilter.ALBUMS,
                        icon = "▤",
                    ) {
                        filter = PhotoFilter.ALBUMS
                        selectedAlbumId = null
                        exitSelection()
                    }
                }
            }

            // ---- album header bar when inside an album
            if (filter == PhotoFilter.ALBUMS && selectedAlbum != null) {
                item(key = "photos_album_bar", contentType = "album_bar", span = { GridItemSpan(2) }) {
                    val backInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .tactilePressScale(backInteraction, pressedScale = 0.96f)
                                .glassControl(
                                    shape = RoundedCornerShape(999.dp),
                                    tint = GlassTint.CONTROL,
                                )
                                .clickable(
                                    interactionSource = backInteraction,
                                    indication = null,
                                ) {
                                    selectedAlbumId = null
                                    exitSelection()
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text = "←", color = FlowCream, fontSize = 12.sp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = selectedAlbum.name,
                                color = FlowText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.lib_album_photos_count, shown.size),
                            color = FlowTextDim,
                            fontFamily = FlowMono,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            // ---- toolbar (sort + select)
            if (!inAlbumGrid) {
                item(key = "photos_toolbar", contentType = "toolbar", span = { GridItemSpan(2) }) {
                    val sortInteraction = remember { MutableInteractionSource() }
                    val selectInteraction = remember { MutableInteractionSource() }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .tactilePressScale(sortInteraction, pressedScale = 0.96f)
                                .glassControl(
                                    shape = RoundedCornerShape(999.dp),
                                    tint = GlassTint.CONTROL,
                                )
                                .clickable(
                                    interactionSource = sortInteraction,
                                    indication = null,
                                ) { sort = sort.next() }
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AnimatedContent(
                                targetState = sort,
                                transitionSpec = {
                                    (fadeIn(tween(LiquidMotion.FastFadeDurationMs)) +
                                        slideInVertically(LiquidMotion.expandSpec()) { it / 3 }) togetherWith
                                        (fadeOut(tween(LiquidMotion.FastFadeDurationMs)) +
                                            slideOutVertically(LiquidMotion.collapseSpec()) { -it / 3 })
                                },
                                label = "sortLabel",
                            ) { currentSort ->
                                val sortLabel = when (currentSort) {
                                    PhotoSort.RECENT -> stringResource(R.string.sort_recent)
                                    PhotoSort.OLDEST -> stringResource(R.string.lib_sort_oldest)
                                    PhotoSort.FAVOURITES -> stringResource(R.string.lib_sort_favs)
                                }
                                Text(
                                    text = sortLabel,
                                    color = FlowText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "▾",
                                color = FlowCream,
                                fontSize = 12.sp,
                            )
                        }

                        if (shown.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .tactilePressScale(selectInteraction, pressedScale = 0.96f)
                                    .glassControl(
                                        shape = RoundedCornerShape(999.dp),
                                        tint = if (selecting) GlassTint.ACTIVE else GlassTint.CONTROL,
                                    )
                                    .clickable(
                                        interactionSource = selectInteraction,
                                        indication = null,
                                    ) {
                                        if (selecting) exitSelection() else selecting = true
                                    }
                                    .padding(horizontal = 13.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(if (selecting) R.string.lib_select_done else R.string.select_mode),
                                    color = FlowCream,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // ---- grid content
            if (inAlbumGrid) {
                items(albums, key = { "alb_" + it.id }, contentType = { "album_tile" }) { album ->
                    val meta = albumMeta[album.id]
                    val count = meta?.first ?: 0
                    val coverProject = meta?.second
                    val cover = coverProject?.let { thumbs[it.id] }
                    LaunchedEffect(coverProject?.id, coverProject?.updatedAt, cover == null) {
                        if (cover == null && coverProject != null) onRequestThumb(coverProject)
                    }
                    AlbumTile(
                        album = album,
                        cover = cover,
                        count = count,
                        onClick = { selectedAlbumId = album.id },
                        onDelete = { deletingAlbum = album },
                    )
                }
                item(key = "albums_create", contentType = "create_album", span = { GridItemSpan(2) }) {
                    CreateAlbumCard(hasExisting = albums.isNotEmpty()) { creatingAlbum = true }
                }
                if (albums.isEmpty()) {
                    item(key = "albums_hint", contentType = "hint", span = { GridItemSpan(2) }) {
                        Text(
                            text = stringResource(R.string.albums_hint),
                            color = FlowTextDim,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                }
            } else {
                if (shown.isEmpty()) {
                    item(key = "photos_empty", contentType = "empty", span = { GridItemSpan(2) }) {
                        if (filter == PhotoFilter.ALL && selectedAlbum == null) {
                            EmptyLibrary(onImport)
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .glass(
                                        shape = RoundedCornerShape(18.dp),
                                        tint = GlassTint.PANEL,
                                        elevation = 6.dp,
                                    )
                                    .padding(horizontal = 20.dp, vertical = 28.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(
                                        if (selectedAlbum != null) R.string.lib_album_empty else R.string.photos_empty,
                                    ),
                                    color = FlowTextDim,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
                items(shown, key = { it.id }, contentType = { "photo_tile" }) { p ->
                    val tag = p.lookTag()
                    val isSelected = p.id in validSelectedIds
                    val thumb = thumbs[p.id]
                    LaunchedEffect(p.id, p.updatedAt, thumb == null) {
                        if (thumb == null) onRequestThumb(p)
                    }
                    PhotoTile(
                        thumb = thumb,
                        lookTag = tag ?: stringResource(R.string.lib_custom_look),
                        hasNamedLook = tag != null,
                        favorite = p.favorite,
                        compact = false,
                        selectable = selecting,
                        selected = isSelected,
                        modifier = Modifier.aspectRatio(1f),
                        onClick = {
                            if (selecting) {
                                selectedIds = if (isSelected) selectedIds - p.id else selectedIds + p.id
                            } else {
                                onOpen(p)
                            }
                        },
                        onLongClick = {
                            if (!selecting) actionTarget = p
                        },
                        onFavorite = if (selecting) null else {
                            { onToggleFavorite(p) }
                        },
                    )
                }

                if (shown.isNotEmpty()) {
                    item(key = "photos_footer", contentType = "footer", span = { GridItemSpan(2) }) {
                        LibraryFooter(shown.size)
                    }
                }
            }
        }

        // ---- Floating Liquid Glass multi-select action bar hovering cleanly above the taller dock
        AnimatedVisibility(
            visible = showSelectionBar,
            enter = slideInVertically(
                animationSpec = LiquidMotion.expandSpec(),
                initialOffsetY = { it / 2 },
            ) + fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = slideOutVertically(
                animationSpec = LiquidMotion.collapseSpec(),
                targetOffsetY = { it / 2 },
            ) + fadeOut(tween(LiquidMotion.FastFadeDurationMs)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
        ) {
            LiquidGlassBar(
                modifier = Modifier.fillMaxWidth(),
                height = 50.dp,
                tint = FlowLiquidGlassDefaults.DockTint,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.lib_selected_count, validSelectedIds.size),
                    color = FlowText,
                    fontFamily = FlowMono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                SelectionBarAction(
                    label = stringResource(R.string.lib_select_all),
                    tint = FlowCream,
                    danger = false,
                ) {
                    selectedIds = if (validSelectedIds.size == shown.size) {
                        emptySet()
                    } else {
                        shown.map { it.id }.toSet()
                    }
                }
                if (albums.isNotEmpty() && validSelectedIds.isNotEmpty()) {
                    SelectionBarAction(
                        label = stringResource(R.string.filter_albums),
                        tint = FlowText,
                        danger = false,
                    ) { bulkAlbumPicker = true }
                }
                if (validSelectedIds.isNotEmpty()) {
                    SelectionBarAction(
                        label = stringResource(R.string.delete),
                        tint = FlowDanger,
                        danger = true,
                    ) { confirmBulkDelete = true }
                }
            }
        }
    }

    actionTarget?.let { target ->
        PhotoActionDialog(
            project = target,
            albums = albums,
            currentAlbum = selectedAlbum,
            onDismiss = { actionTarget = null },
            onToggleFavorite = {
                onToggleFavorite(target)
                actionTarget = null
            },
            onDuplicate = {
                onDuplicate(target)
                actionTarget = null
            },
            onAddToAlbum = { album ->
                onAlbumsChanged(AlbumStore.add(context, album.id, listOf(target.id)))
                actionTarget = null
            },
            onRemoveFromAlbum = selectedAlbum?.let { album ->
                {
                    onAlbumsChanged(AlbumStore.remove(context, album.id, listOf(target.id)))
                    actionTarget = null
                }
            },
            onDelete = {
                actionTarget = null
                onDelete(target)
            },
        )
    }

    if (creatingAlbum) {
        AlbumNameDialog(
            onCreate = { name ->
                onAlbumsChanged(AlbumStore.create(context, name))
                creatingAlbum = false
            },
            onDismiss = { creatingAlbum = false },
        )
    }

    deletingAlbum?.let { album ->
        ConfirmDialog(
            title = stringResource(R.string.lib_album_delete_q, album.name),
            body = stringResource(R.string.lib_album_delete_body),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { deletingAlbum = null },
            onConfirm = {
                if (selectedAlbumId == album.id) selectedAlbumId = null
                onAlbumsChanged(AlbumStore.delete(context, album.id))
                deletingAlbum = null
            },
        )
    }

    if (confirmBulkDelete && validSelectedIds.isNotEmpty()) {
        val targets = shown.filter { it.id in validSelectedIds }
        ConfirmDialog(
            title = stringResource(R.string.lib_select_delete_q, targets.size),
            body = stringResource(R.string.delete_photo_body),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { confirmBulkDelete = false },
            onConfirm = {
                confirmBulkDelete = false
                exitSelection()
                onDeleteMany(targets)
            },
        )
    }

    if (bulkAlbumPicker && validSelectedIds.isNotEmpty()) {
        Dialog(onDismissRequest = { bulkAlbumPicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glass(
                        shape = RoundedCornerShape(22.dp),
                        tint = GlassTint.PANEL,
                        elevation = 18.dp,
                        rimAlpha = 0.28f,
                    )
                    .padding(18.dp),
            ) {
                Text(
                    text = stringResource(R.string.add_to_album),
                    color = FlowTextDim,
                    fontFamily = FlowMono,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(10.dp))
                albums.forEach { album ->
                    DialogActionRow(
                        icon = "▤",
                        iconTint = FlowCream.copy(alpha = 0.85f),
                        label = album.name,
                        onClick = {
                            onAlbumsChanged(AlbumStore.add(context, album.id, validSelectedIds))
                            bulkAlbumPicker = false
                            exitSelection()
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun SelectionBarAction(
    label: String,
    tint: Color,
    danger: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .tactilePressScale(interaction, pressedScale = 0.94f)
            .clip(RoundedCornerShape(999.dp))
            .background(if (danger) FlowDanger.copy(alpha = 0.18f) else FlowGlassRimTop.copy(alpha = 0.12f))
            .border(
                1.dp,
                if (danger) FlowDanger.copy(alpha = 0.42f) else FlowGlassRimTop.copy(alpha = 0.22f),
                RoundedCornerShape(999.dp),
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = tint,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

// ================================================================ pieces

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoTile(
    thumb: Bitmap?,
    lookTag: String,
    hasNamedLook: Boolean,
    favorite: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    selectable: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavorite: (() -> Unit)? = null,
) {
    val shape = remember { RoundedCornerShape(14.dp) }
    val interaction = remember { MutableInteractionSource() }
    val imageBitmap = remember(thumb) { thumb?.asImageBitmap() }
    val borderWidth = if (selectable) {
        animateDpAsState(
            targetValue = if (selected) 2.dp else 1.dp,
            animationSpec = LiquidMotion.IndicatorDpSpring,
            label = "photoTileBorderWidth",
        ).value
    } else {
        1.dp
    }
    val borderColor = if (selectable) {
        animateColorAsState(
            targetValue = if (selected) FlowCream else FlowGlassRimTop.copy(alpha = 0.14f),
            animationSpec = LiquidMotion.expandSpec(),
            label = "photoTileBorderColor",
        ).value
    } else {
        FlowGlassRimTop.copy(alpha = 0.14f)
    }

    Box(
        modifier = modifier
            .tactilePressScale(interaction, pressedScale = 0.97f)
            .clip(shape)
            .background(FlowElevated)
            .border(width = borderWidth, color = borderColor, shape = shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        if (imageBitmap != null) {
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // crisp editorial mono look badge
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(FlowCanvas.copy(alpha = 0.80f))
                .border(1.dp, FlowGlassRimTop.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasNamedLook) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(FlowCream),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = lookTag,
                color = FlowText,
                fontFamily = FlowMono,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // selection checkbox OR favourite indicator
        if (selectable) {
            val checkBg by animateColorAsState(
                targetValue = if (selected) FlowCream else FlowCanvas.copy(alpha = 0.75f),
                animationSpec = LiquidMotion.expandSpec(),
                label = "selectCheckBg",
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(checkBg)
                    .border(
                        1.dp,
                        if (selected) FlowCream else FlowGlassRimTop.copy(alpha = 0.24f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Text(
                        text = "✓",
                        color = FlowOnPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        } else if (onFavorite != null) {
            val showHeart = !compact || favorite
            if (showHeart) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(FlowCanvas.copy(alpha = 0.78f))
                        .border(1.dp, FlowGlassRimTop.copy(alpha = 0.18f), CircleShape)
                        .clickable(onClick = onFavorite),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (favorite) "♥" else "♡",
                        color = if (favorite) FlowCream else FlowTextDim,
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterPill(
    text: String,
    active: Boolean,
    icon: String?,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val bgColor by animateColorAsState(
        targetValue = if (active) FlowCream else FlowSurface.copy(alpha = 0.78f),
        animationSpec = LiquidMotion.expandSpec(),
        label = "filterPillBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) FlowCream else FlowGlassRimTop.copy(alpha = 0.18f),
        animationSpec = LiquidMotion.expandSpec(),
        label = "filterPillBorder",
    )
    val textColor by animateColorAsState(
        targetValue = if (active) FlowOnPrimary else FlowTextDim,
        animationSpec = LiquidMotion.expandSpec(),
        label = "filterPillText",
    )
    val iconColor by animateColorAsState(
        targetValue = if (active) FlowOnPrimary else if (icon == "♥") FlowCream else FlowTextDim,
        animationSpec = LiquidMotion.expandSpec(),
        label = "filterPillIcon",
    )

    Row(
        modifier = Modifier
            .tactilePressScale(interaction, pressedScale = 0.95f)
            .clip(RoundedCornerShape(999.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Text(
                text = icon,
                color = iconColor,
                fontSize = 12.sp,
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = text,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun AlbumTile(
    album: Album,
    cover: Bitmap?,
    count: Int,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val coverImage = remember(cover) { cover?.asImageBitmap() }

    Column(
        modifier = Modifier
            .tactilePressScale(interaction, pressedScale = 0.97f)
            .glass(
                shape = RoundedCornerShape(16.dp),
                tint = GlassTint.PANEL,
                elevation = 6.dp,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(94.dp)
                .background(FlowSurface),
            contentAlignment = Alignment.Center,
        ) {
            if (coverImage != null) {
                Image(
                    bitmap = coverImage,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(text = "▤", color = FlowCream.copy(alpha = 0.45f), fontSize = 24.sp)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(FlowBlack.copy(alpha = 0.68f))
                    .border(1.dp, FlowGlassRimTop.copy(alpha = 0.16f), CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "×", color = FlowTextDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = album.name,
                color = FlowText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.lib_album_photos_count, count),
                color = FlowTextDim,
                fontFamily = FlowMono,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun CreateAlbumCard(hasExisting: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePressScale(interaction, pressedScale = 0.975f)
            .glass(
                shape = RoundedCornerShape(18.dp),
                tint = GlassTint.PANEL,
                elevation = 6.dp,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(if (hasExisting) R.string.lib_new_album else R.string.album_create),
                color = FlowText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.album_create_sub),
                color = FlowTextDim,
                fontSize = 10.sp,
            )
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .glassControl(shape = CircleShape, tint = GlassTint.CONTROL),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "+", color = FlowCream, fontSize = 17.sp)
        }
    }
}

@Composable
private fun LibraryFooter(count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = count.toString() + " " + stringResource(R.string.photos_footer),
            color = FlowOutline,
            fontFamily = FlowMono,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .glass(
                shape = RoundedCornerShape(18.dp),
                tint = GlassTint.PANEL,
                elevation = 6.dp,
            )
            .padding(horizontal = 20.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.home_empty_title),
            color = FlowText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.home_empty_body),
            color = FlowTextDim,
            fontSize = 11.sp,
        )
        Spacer(Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .tactilePressScale(interaction, pressedScale = 0.96f)
                .glassControl(shape = RoundedCornerShape(999.dp), tint = GlassTint.ACTIVE)
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    onClick = onImport,
                )
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text(
                text = stringResource(R.string.home_new_photo),
                color = FlowCream,
                fontFamily = FlowMono,
                fontSize = 10.sp,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Long-press actions for a project: favorite, duplicate, manage album membership, or delete.
 */
@Composable
private fun PhotoActionDialog(
    project: Project,
    albums: List<Album>,
    currentAlbum: Album?,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDuplicate: () -> Unit,
    onAddToAlbum: (Album) -> Unit,
    onRemoveFromAlbum: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glass(
                    shape = RoundedCornerShape(22.dp),
                    tint = GlassTint.PANEL,
                    elevation = 18.dp,
                    rimAlpha = 0.28f,
                )
                .padding(18.dp),
        ) {
            // quick actions
            DialogActionRow(
                icon = if (project.favorite) "♥" else "♡",
                iconTint = if (project.favorite) Color(0xFFFF6B8A) else FlowCream,
                label = stringResource(
                    if (project.favorite) R.string.lib_action_unfavorite else R.string.lib_action_favorite,
                ),
                onClick = onToggleFavorite,
            )
            Spacer(Modifier.height(6.dp))
            DialogActionRow(
                icon = "⧉",
                iconTint = FlowCream,
                label = stringResource(R.string.lib_action_duplicate),
                onClick = onDuplicate,
            )

            if (currentAlbum != null && onRemoveFromAlbum != null) {
                Spacer(Modifier.height(6.dp))
                DialogActionRow(
                    icon = "−",
                    iconTint = FlowTextDim,
                    label = stringResource(R.string.lib_action_remove_album),
                    onClick = onRemoveFromAlbum,
                )
            }

            val availableAlbums = albums.filter { it.id != currentAlbum?.id }
            if (availableAlbums.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.add_to_album),
                    color = FlowTextDim,
                    fontFamily = FlowMono,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(6.dp))
                availableAlbums.forEach { album ->
                    DialogActionRow(
                        icon = "▤",
                        iconTint = FlowCream.copy(alpha = 0.85f),
                        label = album.name,
                        onClick = { onAddToAlbum(album) },
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.delete_photo_q),
                color = FlowText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.delete_photo_body),
                color = FlowTextDim,
                fontSize = 10.sp,
            )
            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton(
                    label = stringResource(R.string.cancel),
                    textColor = FlowTextDim,
                    danger = false,
                    active = false,
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss,
                )
                DialogButton(
                    label = stringResource(R.string.delete),
                    textColor = FlowDanger,
                    danger = true,
                    active = false,
                    modifier = Modifier.weight(1f),
                    onClick = onDelete,
                )
            }
        }
    }
}

@Composable
private fun DialogActionRow(
    icon: String,
    iconTint: Color,
    label: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactilePressScale(interaction, pressedScale = 0.975f)
            .glassControl(
                shape = RoundedCornerShape(12.dp),
                tint = GlassTint.CONTROL,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = icon, color = iconTint, fontSize = 13.sp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = FlowText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DialogButton(
    label: String,
    textColor: Color,
    danger: Boolean,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .tactilePressScale(interaction, pressedScale = 0.96f)
            .then(
                if (danger) {
                    Modifier
                        .clip(shape)
                        .background(FlowDanger.copy(alpha = 0.16f))
                        .border(1.dp, FlowDanger.copy(alpha = 0.45f), shape)
                } else {
                    Modifier.glassControl(
                        shape = shape,
                        tint = if (active) GlassTint.ACTIVE else GlassTint.PANEL,
                    )
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = if (danger || active) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glass(
                    shape = RoundedCornerShape(22.dp),
                    tint = GlassTint.PANEL,
                    elevation = 18.dp,
                    rimAlpha = 0.28f,
                )
                .padding(18.dp),
        ) {
            Text(
                text = title,
                color = FlowText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = body,
                color = FlowTextDim,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton(
                    label = stringResource(R.string.cancel),
                    textColor = FlowTextDim,
                    danger = false,
                    active = false,
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss,
                )
                DialogButton(
                    label = confirmLabel,
                    textColor = FlowDanger,
                    danger = true,
                    active = false,
                    modifier = Modifier.weight(1f),
                    onClick = onConfirm,
                )
            }
        }
    }
}

@Composable
private fun AlbumNameDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glass(
                    shape = RoundedCornerShape(22.dp),
                    tint = GlassTint.PANEL,
                    elevation = 18.dp,
                    rimAlpha = 0.28f,
                )
                .padding(18.dp),
        ) {
            Text(
                text = stringResource(R.string.album_name),
                color = FlowText,
                fontFamily = FlowMono,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = FlowText, fontSize = 13.sp),
                colors = TextFieldDefaults.colors(
                    focusedTextColor = FlowText,
                    unfocusedTextColor = FlowText,
                    focusedContainerColor = FlowElevated,
                    unfocusedContainerColor = FlowElevated,
                    focusedIndicatorColor = FlowCream,
                    unfocusedIndicatorColor = FlowLine,
                    cursorColor = FlowCream,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton(
                    label = stringResource(R.string.cancel),
                    textColor = FlowTextDim,
                    danger = false,
                    active = false,
                    modifier = Modifier.weight(1f),
                    onClick = onDismiss,
                )
                DialogButton(
                    label = stringResource(R.string.album_create_do),
                    textColor = FlowCream,
                    danger = false,
                    active = true,
                    modifier = Modifier.weight(1f),
                    onClick = { onCreate(name) },
                )
            }
        }
    }
}
