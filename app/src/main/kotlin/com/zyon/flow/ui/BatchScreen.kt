/**
 * Flow — batch screen: choose a look, choose photos (with live thumbnails),
 * optional caption, format & quality, and export all.
 */

package com.zyon.flow.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.R
import com.zyon.flow.edit.BatchProgress
import com.zyon.flow.edit.BatchRunner
import com.zyon.flow.edit.CropRatio
import com.zyon.flow.edit.EditState
import com.zyon.flow.edit.ExportFormat
import com.zyon.flow.edit.ExportProfile
import com.zyon.flow.edit.ExportProfileStore
import com.zyon.flow.edit.ExportSettings
import com.zyon.flow.edit.ImageOps
import com.zyon.flow.edit.Lut
import com.zyon.flow.edit.LutPack
import com.zyon.flow.edit.PhotoStore
import com.zyon.flow.edit.Project
import com.zyon.flow.edit.ProjectStore
import com.zyon.flow.edit.Recipe
import com.zyon.flow.edit.RecipeStore
import com.zyon.flow.ui.theme.DarkroomAmbientBackdrop
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCanvas
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowDanger
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowLiquidGlassDefaults
import com.zyon.flow.ui.theme.FlowMono
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.LiquidGlassIconButton
import com.zyon.flow.ui.theme.LiquidGlassPill
import com.zyon.flow.ui.theme.LiquidGlassScope
import com.zyon.flow.ui.theme.LiquidGlassSurface
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.glass
import com.zyon.flow.ui.theme.glassControl
import com.zyon.flow.ui.theme.rememberLiquidGlassGroup
import com.zyon.flow.ui.theme.rememberLiquidPressState
import com.zyon.flow.ui.theme.sizedFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun BatchScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val queueThumbs = remember { mutableStateMapOf<Uri, Bitmap>() }
    val projectThumbs = remember { mutableStateMapOf<Long, Bitmap>() }
    var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
    var recipes by remember { mutableStateOf<List<Recipe>>(emptyList()) }
    var profiles by remember { mutableStateOf<List<ExportProfile>>(ExportProfileStore.BUILT_IN) }
    var selectedProject by remember { mutableStateOf<Project?>(null) }
    var selectedRecipe by remember { mutableStateOf<Recipe?>(null) }
    var aspectOverride by remember { mutableStateOf<CropRatio?>(null) }
    var exportSettings by remember { mutableStateOf(ExportSettings()) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<BatchProgress?>(null) }
    var doneMsg by remember { mutableStateOf<String?>(null) }
    var caption by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        profiles = withContext(Dispatchers.IO) { ExportProfileStore.list(context) }
        recipes = withContext(Dispatchers.IO) { RecipeStore.load(context) }
        projects = withContext(Dispatchers.IO) { ProjectStore.load(context) }
        if (recipes.isNotEmpty()) {
            selectedRecipe = recipes.first()
        } else {
            selectedProject = projects.firstOrNull()
        }
        // Load crisp crop-aware thumbnails for saved project look cards
        projects.take(24).forEach { p ->
            val bmp = ImageOps.loadForCrop(context, p.uri(), minShortEdge = 240, maxLongEdge = 480)
            if (bmp != null) projectThumbs[p.id] = bmp
        }
    }

    // Load crisp crop-aware thumbnails for any newly queued photos
    LaunchedEffect(uris) {
        val currentSet = uris.toSet()
        queueThumbs.keys.retainAll(currentSet)
        uris.forEach { uri ->
            if (!queueThumbs.containsKey(uri)) {
                val bmp = ImageOps.loadForCrop(context, uri, minShortEdge = 280, maxLongEdge = 560)
                if (bmp != null) queueThumbs[uri] = bmp
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(30),
    ) { picked ->
        if (picked.isNotEmpty()) {
            scope.launch {
                val local = picked.map { PhotoStore.import(context, it) }
                uris = (uris + local).distinct()
            }
        }
    }

    val hasLook = selectedRecipe != null || selectedProject != null
    val ready = uris.isNotEmpty() && hasLook && !running
    val showStatusPill = (progress != null && (running || doneMsg != null)) || doneMsg != null

    fun startBatchExport() {
        if (!ready) return
        val lookState: EditState = selectedRecipe?.toState()
            ?: selectedProject?.toState()
            ?: return
        val targetUris = uris.toList()
        val activeSettings = exportSettings
        val activeAspect = aspectOverride
        val activeCaption = caption.takeIf { it.isNotBlank() }
        running = true
        doneMsg = null
        progress = BatchProgress(
            index = 0,
            total = targetUris.size,
            currentUri = targetUris.firstOrNull(),
            succeeded = 0,
            failed = 0,
        )
        scope.launch {
            val lut: Lut? = lookState.lutKey?.let {
                runCatching { LutPack.load(context, it) }.getOrNull()
            }
            val result = BatchRunner.run(
                context = context,
                uris = targetUris,
                state = lookState,
                lut = lut,
                caption = activeCaption,
                aspectOverride = activeAspect,
                exportSettings = activeSettings,
            ) { p -> progress = p }
            running = false
            doneMsg = if (result.failed == 0) {
                context.getString(R.string.batch_done, result.total)
            } else {
                context.getString(
                    R.string.batch_done_partial,
                    result.succeeded,
                    result.failed,
                )
            }
        }
    }

    LiquidGlassScope(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowCanvas),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            DarkroomAmbientBackdrop(intensity = 1.05f)

            // ---- Edge-to-edge scrolling content behind floating Liquid Glass top & bottom chrome
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                // Clearance for status bar + floating top bar
                Spacer(
                    modifier = Modifier
                        .statusBarsPadding()
                        .height(76.dp),
                )

                // ---- 1. look
                SectionTitle(stringResource(R.string.batch_step_look))
                if (recipes.isEmpty() && projects.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .glass(shape = RoundedCornerShape(14.dp), tint = GlassTint.PANEL)
                            .padding(14.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.batch_no_projects),
                            color = FlowTextDim,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                        )
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(recipes, key = { "r_${it.id}" }) { r ->
                            val selected = r.id == selectedRecipe?.id
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(80.dp)
                                    .clickable(enabled = !running) {
                                        selectedRecipe = r
                                        selectedProject = null
                                    },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .glass(
                                            shape = RoundedCornerShape(14.dp),
                                            tint = if (selected) GlassTint.ACTIVE else GlassTint.CONTROL,
                                        )
                                        .then(
                                            if (selected) {
                                                Modifier.border(
                                                    1.5.dp,
                                                    FlowCream.copy(alpha = 0.85f),
                                                    RoundedCornerShape(14.dp),
                                                )
                                            } else {
                                                Modifier
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = r.badgeText(),
                                            color = if (selected) FlowCream else FlowText,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = stringResource(R.string.lib_batch_recipes_tag),
                                            color = FlowTextDim,
                                            fontSize = 6.sp,
                                            letterSpacing = 0.8.sp,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = r.name,
                                    color = if (selected) FlowCream else FlowTextDim,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 8.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        items(projects, key = { "p_${it.id}" }) { p ->
                            val selected = selectedRecipe == null && p.id == selectedProject?.id
                            val lookLabel = p.lookTag() ?: stringResource(R.string.lib_custom_look)
                            val thumb = projectThumbs[p.id]
                            val thumbImage = remember(thumb) { thumb?.asImageBitmap() }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(80.dp)
                                    .clickable(enabled = !running) {
                                        selectedProject = p
                                        selectedRecipe = null
                                    },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(FlowElevated)
                                        .border(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) FlowCream else FlowLine.copy(alpha = 0.65f),
                                            RoundedCornerShape(14.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (thumbImage != null) {
                                        Image(
                                            bitmap = thumbImage,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            filterQuality = FilterQuality.Medium,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        0f to Color.Black.copy(alpha = 0.25f),
                                                        1f to Color.Black.copy(alpha = 0.72f),
                                                    ),
                                                ),
                                        )
                                    }
                                    Text(
                                        text = lookLabel.take(6),
                                        color = if (selected) FlowCream else FlowText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = lookLabel,
                                    color = if (selected) FlowCream else FlowTextDim,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 8.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // ---- 2. photos
                Spacer(Modifier.height(22.dp))
                SectionTitle(stringResource(R.string.batch_step_photos, uris.size))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BatchChip(
                        label = stringResource(R.string.batch_add_photos),
                        accent = true,
                        enabled = !running,
                    ) {
                        picker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    }
                    if (uris.isNotEmpty()) {
                        BatchChip(
                            label = stringResource(R.string.batch_clear),
                            accent = false,
                            enabled = !running,
                        ) { uris = emptyList() }
                    }
                }

                if (uris.isEmpty()) {
                    Text(
                        text = stringResource(R.string.batch_nothing_selected),
                        color = FlowTextDim,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                } else {
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        itemsIndexed(uris, key = { _, u -> u.toString() }) { index, uri ->
                            val thumb = queueThumbs[uri]
                            val thumbImage = remember(thumb) { thumb?.asImageBitmap() }
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(FlowElevated)
                                    .border(1.dp, FlowLine.copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
                            ) {
                                if (thumbImage != null) {
                                    Image(
                                        bitmap = thumbImage,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        filterQuality = FilterQuality.Medium,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                // index pill
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(FlowBlack.copy(alpha = 0.74f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        color = FlowCream,
                                        fontFamily = FlowMono,
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                // remove button
                                if (!running) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(4.dp)
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .background(FlowBlack.copy(alpha = 0.78f))
                                            .border(0.75.dp, FlowCream.copy(alpha = 0.28f), CircleShape)
                                            .clickable { uris = uris.filterNot { it == uri } },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "✕",
                                            color = FlowText,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- 3. optional aspect ratio / crop override
                Spacer(Modifier.height(22.dp))
                SectionTitle(stringResource(R.string.v19_batch_step_aspect))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "aspect_keep") {
                        BatchChip(
                            label = stringResource(R.string.v19_batch_aspect_keep),
                            accent = aspectOverride == null,
                            enabled = !running,
                        ) { aspectOverride = null }
                    }
                    items(
                        items = CropRatio.entries.filter { it != CropRatio.ORIGINAL },
                        key = { "aspect_${it.name}" },
                    ) { ratio ->
                        BatchChip(
                            label = ratio.label,
                            accent = aspectOverride == ratio,
                            enabled = !running,
                        ) { aspectOverride = ratio }
                    }
                }

                // ---- 4. export profiles
                Spacer(Modifier.height(22.dp))
                SectionTitle(stringResource(R.string.v19_batch_step_profile))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    items(profiles, key = { it.id }) { profile ->
                        val active = exportSettings == profile.settings &&
                            aspectOverride == profile.aspect
                        ExportProfileChip(
                            profile = profile,
                            active = active,
                            enabled = !running,
                        ) {
                            exportSettings = profile.settings
                            aspectOverride = profile.aspect
                        }
                    }
                }

                // ---- 5. caption
                Spacer(Modifier.height(22.dp))
                SectionTitle(stringResource(R.string.v19_batch_step_caption))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .glass(shape = RoundedCornerShape(16.dp), tint = GlassTint.PANEL, elevation = 6.dp)
                        .padding(12.dp),
                ) {
                    OutlinedTextField(
                        value = caption,
                        onValueChange = { if (!running) caption = it },
                        singleLine = true,
                        enabled = !running,
                        shape = RoundedCornerShape(12.dp),
                        placeholder = {
                            Text(
                                stringResource(R.string.batch_caption_placeholder),
                                fontSize = 11.sp,
                                color = FlowTextDim,
                            )
                        },
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = FlowText,
                            unfocusedTextColor = FlowText,
                            disabledTextColor = FlowTextDim,
                            focusedContainerColor = Color.Black.copy(alpha = 0.24f),
                            unfocusedContainerColor = Color.Black.copy(alpha = 0.18f),
                            disabledContainerColor = Color.Black.copy(alpha = 0.12f),
                            focusedIndicatorColor = FlowCream.copy(alpha = 0.75f),
                            unfocusedIndicatorColor = FlowLine.copy(alpha = 0.6f),
                            cursorColor = FlowCream,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.batch_caption_help),
                        color = FlowTextDim,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                    )
                }

                // ---- 6. format, quality & EXIF
                Spacer(Modifier.height(22.dp))
                SectionTitle(stringResource(R.string.v19_batch_step_format))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .glass(shape = RoundedCornerShape(16.dp), tint = GlassTint.PANEL, elevation = 8.dp)
                        .padding(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ExportFormat.entries.forEach { fmt ->
                            val active = exportSettings.format == fmt
                            val hint = when (fmt) {
                                ExportFormat.JPEG -> stringResource(R.string.lib_format_jpeg_hint)
                                ExportFormat.PNG -> stringResource(R.string.lib_format_png_hint)
                                ExportFormat.WEBP -> stringResource(R.string.lib_format_webp_hint)
                            }
                            FormatOptionTile(
                                label = fmt.label,
                                hint = hint,
                                active = active,
                                enabled = !running,
                                modifier = Modifier.weight(1f),
                            ) {
                                exportSettings = exportSettings.copy(format = fmt)
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = exportSettings.format.usesQuality,
                        enter = fadeIn(tween(LiquidMotion.FastFadeDurationMs)) + expandVertically(LiquidMotion.expandSpec()),
                        exit = fadeOut(tween(LiquidMotion.FastFadeDurationMs)) + shrinkVertically(LiquidMotion.collapseSpec()),
                    ) {
                        Column {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.export_quality),
                                    color = FlowTextDim,
                                    fontSize = 8.sp,
                                    letterSpacing = 1.4.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "${exportSettings.quality}%",
                                    color = FlowCream,
                                    fontFamily = FlowMono,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Slider(
                                value = exportSettings.quality.toFloat(),
                                onValueChange = {
                                    if (!running) {
                                        exportSettings = exportSettings.copy(quality = it.toInt().coerceIn(70, 100))
                                    }
                                },
                                enabled = !running,
                                valueRange = 70f..100f,
                                steps = 29,
                                colors = SliderDefaults.colors(
                                    thumbColor = FlowCream,
                                    activeTrackColor = FlowCream.copy(alpha = 0.78f),
                                    inactiveTrackColor = FlowLine,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = !exportSettings.format.usesQuality,
                        enter = fadeIn(tween(LiquidMotion.FastFadeDurationMs)) + expandVertically(LiquidMotion.expandSpec()),
                        exit = fadeOut(tween(LiquidMotion.FastFadeDurationMs)) + shrinkVertically(LiquidMotion.collapseSpec()),
                    ) {
                        Column {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.export_lossless_note),
                                color = FlowTextDim,
                                fontSize = 9.sp,
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassControl(
                                shape = RoundedCornerShape(12.dp),
                                tint = if (exportSettings.stripExif) GlassTint.ACTIVE else GlassTint.CONTROL,
                            )
                            .then(
                                if (exportSettings.stripExif) {
                                    Modifier.border(
                                        1.dp,
                                        FlowCream.copy(alpha = 0.55f),
                                        RoundedCornerShape(12.dp),
                                    )
                                } else {
                                    Modifier
                                },
                            )
                            .clickable(enabled = !running) {
                                exportSettings = exportSettings.copy(stripExif = !exportSettings.stripExif)
                            }
                            .alpha(if (!running) 1f else 0.5f)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = stringResource(R.string.v19_export_strip_exif),
                                color = if (exportSettings.stripExif) FlowCream else FlowText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(
                                    if (exportSettings.stripExif) {
                                        R.string.v19_export_strip_exif_hint
                                    } else {
                                        R.string.v19_export_keep_exif_hint
                                    },
                                ),
                                color = FlowTextDim,
                                fontSize = 9.sp,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (exportSettings.stripExif) {
                                        FlowCream.copy(alpha = 0.22f)
                                    } else {
                                        FlowLine.copy(alpha = 0.45f)
                                    },
                                )
                                .border(
                                    0.75.dp,
                                    if (exportSettings.stripExif) FlowCream.copy(alpha = 0.6f) else FlowLine,
                                    CircleShape,
                                )
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = if (exportSettings.stripExif) "ON" else "OFF",
                                color = if (exportSettings.stripExif) FlowCream else FlowTextDim,
                                fontFamily = FlowMono,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Clearance for floating bottom action dock + status pill + navigation bar
                Spacer(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .height(if (showStatusPill) 216.dp else 118.dp),
                )
            }

            // ---- Floating Liquid Glass top bar
            val topGroup = rememberLiquidGlassGroup(mergeRadius = 16.dp)
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LiquidGlassIconButton(
                    onClick = onBack,
                    enabled = !running,
                    size = 44.dp,
                    group = topGroup,
                    mergeRadius = 12.dp,
                ) {
                    Text("←", color = FlowText, fontSize = 17.sp)
                }

                LiquidGlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    cornerRadius = 22.dp,
                    tint = FlowLiquidGlassDefaults.DockTint,
                    group = topGroup,
                    appearance = FlowLiquidGlassDefaults.Appearance.sizedFor(44.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.batch_title),
                                color = FlowCream,
                                style = MaterialTheme.typography.titleSmall,
                                letterSpacing = 2.6.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(R.string.batch_subtitle),
                                color = FlowTextDim,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 9.sp,
                                letterSpacing = 0.6.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (uris.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(FlowCream.copy(alpha = 0.16f))
                                    .border(0.75.dp, FlowCream.copy(alpha = 0.35f), CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "${uris.size}",
                                    color = FlowCream,
                                    fontFamily = FlowMono,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // ---- Floating Liquid Glass bottom action dock + animated progress/result pill
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AnimatedVisibility(
                    visible = showStatusPill,
                    enter = fadeIn(tween(LiquidMotion.FastFadeDurationMs)) +
                        slideInVertically(animationSpec = LiquidMotion.NavigationSpring) { it / 2 } +
                        expandVertically(animationSpec = LiquidMotion.expandSpec()),
                    exit = fadeOut(tween(LiquidMotion.FastFadeDurationMs)) +
                        slideOutVertically(animationSpec = LiquidMotion.NavigationSpring) { it / 2 } +
                        shrinkVertically(animationSpec = LiquidMotion.collapseSpec()),
                ) {
                    LiquidGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp,
                        tint = FlowLiquidGlassDefaults.ToastTint,
                        appearance = FlowLiquidGlassDefaults.SubtleAppearance.sizedFor(68.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        progress?.let { p ->
                            if (running || doneMsg != null) {
                                val currentThumb = p.currentUri?.let { queueThumbs[it] }
                                val currentImage = remember(currentThumb) { currentThumb?.asImageBitmap() }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                                ) {
                                    if (currentImage != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(FlowElevated)
                                                .border(
                                                    1.dp,
                                                    FlowCream.copy(alpha = 0.35f),
                                                    RoundedCornerShape(10.dp),
                                                ),
                                        ) {
                                            Image(
                                                bitmap = currentImage,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                filterQuality = FilterQuality.Medium,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = doneMsg ?: stringResource(
                                                    R.string.v19_batch_processing,
                                                    p.index.coerceIn(1, p.total.coerceAtLeast(1)),
                                                    p.total,
                                                ),
                                                color = if (doneMsg != null) FlowCream else FlowText,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "${p.index}/${p.total}",
                                                color = FlowCream,
                                                fontFamily = FlowMono,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                        LinearProgressIndicator(
                                            progress = { if (p.total == 0) 0f else p.done.toFloat() / p.total },
                                            color = FlowCream,
                                            trackColor = FlowCream.copy(alpha = 0.18f),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(CircleShape),
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "✓ " + stringResource(
                                                    R.string.v19_batch_succeeded_count,
                                                    p.succeeded,
                                                ),
                                                color = FlowCream.copy(alpha = 0.90f),
                                                fontFamily = FlowMono,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            if (p.failed > 0) {
                                                Text(
                                                    text = "✕ " + stringResource(
                                                        R.string.lib_batch_failed_count,
                                                        p.failed,
                                                    ),
                                                    color = FlowDanger,
                                                    fontFamily = FlowMono,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                val ctaLabel = when {
                    running -> stringResource(R.string.batch_exporting)
                    ready -> stringResource(R.string.batch_apply, uris.size)
                    else -> stringResource(R.string.batch_select_first)
                }

                LiquidGlassPill(
                    onClick = ::startBatchExport,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = ready,
                    active = ready,
                    height = 56.dp,
                    cornerRadius = 28.dp,
                    tint = if (ready) FlowLiquidGlassDefaults.PrimaryActionTint else FlowLiquidGlassDefaults.DockTint,
                    pressScale = 1.045f,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                ) {
                    AnimatedContent(
                        targetState = ctaLabel,
                        transitionSpec = {
                            fadeIn(tween(LiquidMotion.FastFadeDurationMs)) togetherWith
                                fadeOut(tween(120))
                        },
                        label = "batchCtaLabel",
                    ) { text ->
                        Text(
                            text = text,
                            color = if (ready) FlowCream else FlowTextDim,
                            style = MaterialTheme.typography.labelLarge,
                            letterSpacing = 1.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportProfileChip(
    profile: ExportProfile,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 1.045f)
    Column(
        modifier = Modifier
            .graphicsLayer {
                val s = if (enabled) press.scale else 1f
                scaleX = s
                scaleY = s
            }
            .glassControl(
                shape = RoundedCornerShape(14.dp),
                tint = if (active) GlassTint.ACTIVE else GlassTint.CONTROL,
                elevation = 5.dp,
            )
            .then(
                if (active) {
                    Modifier.border(
                        1.dp,
                        FlowCream.copy(alpha = 0.72f),
                        RoundedCornerShape(14.dp),
                    )
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .alpha(if (enabled) 1f else 0.5f)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = profile.name,
            color = if (active) FlowCream else FlowText,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = profile.summary(),
            color = FlowTextDim,
            fontFamily = FlowMono,
            fontSize = 8.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = FlowTextDim,
        fontFamily = FlowMono,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 9.sp,
        letterSpacing = 2.sp,
        modifier = Modifier.padding(start = 20.dp, bottom = 9.dp),
    )
}

@Composable
private fun BatchChip(
    label: String,
    accent: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 1.06f)
    Box(
        modifier = Modifier
            .graphicsLayer {
                val s = if (enabled) press.scale else 1f
                scaleX = s
                scaleY = s
            }
            .glassControl(
                shape = RoundedCornerShape(999.dp),
                tint = if (accent) GlassTint.ACTIVE else GlassTint.CONTROL,
                elevation = 4.dp,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .alpha(if (enabled) 1f else 0.45f)
            .padding(horizontal = 15.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            color = if (!enabled) FlowTextDim else if (accent) FlowCream else FlowText,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = 0.8.sp,
        )
    }
}

@Composable
private fun FormatOptionTile(
    label: String,
    hint: String,
    active: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 1.05f)
    Column(
        modifier = modifier
            .graphicsLayer {
                val s = if (enabled) press.scale else 1f
                scaleX = s
                scaleY = s
            }
            .glassControl(
                shape = RoundedCornerShape(12.dp),
                tint = if (active) GlassTint.ACTIVE else GlassTint.CONTROL,
            )
            .then(
                if (active) {
                    Modifier.border(
                        1.dp,
                        FlowCream.copy(alpha = 0.65f),
                        RoundedCornerShape(12.dp),
                    )
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = if (active) FlowCream else FlowText,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
        Text(
            text = hint,
            color = FlowTextDim,
            fontSize = 7.sp,
        )
    }
}
