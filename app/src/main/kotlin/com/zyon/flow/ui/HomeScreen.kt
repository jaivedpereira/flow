/**
 * Flow — the library shell.
 *
 * Full-bleed edge-to-edge darkroom canvas with floating Liquid Glass top chrome,
 * fluid spring tab transitions between Início and Minhas fotos, and a lush,
 * full-width Apple-style floating Liquid Glass bottom navigation dock.
 */

package com.zyon.flow.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.R
import com.zyon.flow.edit.Album
import com.zyon.flow.edit.AlbumStore
import com.zyon.flow.edit.FontStore
import com.zyon.flow.edit.FrameStyle
import com.zyon.flow.edit.ImageOps
import com.zyon.flow.edit.LatestPhoto
import com.zyon.flow.edit.LutPack
import com.zyon.flow.edit.MaskData
import com.zyon.flow.edit.MaskStore
import com.zyon.flow.edit.PhotoStore
import com.zyon.flow.edit.Project
import com.zyon.flow.edit.ProjectStore
import com.zyon.flow.edit.Recipe
import com.zyon.flow.edit.RecipeStore
import com.zyon.flow.edit.ThumbDiskCache
import com.zyon.flow.ui.theme.DarkroomAmbientBackdrop
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowHeadline
import com.zyon.flow.ui.theme.FlowLiquidGlassDefaults
import com.zyon.flow.ui.theme.FlowMono
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.LiquidGlassIconButton
import com.zyon.flow.ui.theme.LiquidGlassScope
import com.zyon.flow.ui.theme.LiquidGlassSegmentedBar
import com.zyon.flow.ui.theme.LiquidGlassSurface
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.sizedFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LibraryTab { HOME, PHOTOS }

@Composable
fun HomeScreen(
    onOpenPhoto: (Uri, Project?) -> Unit,
    onOpenBatch: () -> Unit,
    onDeleteProject: (Project) -> Unit,
    onOpenAbout: () -> Unit,
    refreshKey: Int,
    externalToast: String? = null,
    externalToastSeq: Int = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf(LibraryTab.HOME) }
    var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
    var thumbs by remember { mutableStateOf<Map<Long, Bitmap>>(emptyMap()) }
    // Byte-bounded LRU cache (~32 MB) so higher-res thumbnails never exhaust heap.
    val thumbStampCache = remember {
        object : LruCache<Long, Pair<Long, Bitmap>>(32 * 1024) {
            override fun sizeOf(key: Long, value: Pair<Long, Bitmap>): Int =
                (value.second.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }
    val inFlightThumbKeys = remember { mutableSetOf<Pair<Long, Long>>() }
    val failedThumbKeys = remember { mutableSetOf<Pair<Long, Long>>() }
    val onDemandThumbRequests = remember { Channel<Project>(Channel.UNLIMITED) }
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var recipes by remember { mutableStateOf<List<Recipe>>(emptyList()) }
    var pendingRecipe by remember { mutableStateOf<Recipe?>(null) }
    var localRefresh by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }

    val baseTilePx = remember(context) {
        (context.resources.displayMetrics.widthPixels / 2).coerceIn(480, 720)
    }

    suspend fun renderProjectThumb(p: Project): Pair<Bitmap, Boolean>? = withContext(Dispatchers.IO) {
        // L2 persistent disk cache sits directly below the 32 MB RAM LRU cache.
        ThumbDiskCache.get(context, p.id, p.updatedAt)?.let { cached ->
            return@withContext cached to true
        }
        val photoUri = p.uri()
        val state = p.toState()
        val lut = p.lutKey?.let { runCatching { LutPack.load(context, it) }.getOrNull() }
        val mask = if (p.useMask) MaskStore.load(context, p.id) else null
        val layerMasks: Map<Long, MaskData> = buildMap {
            for (layer in state.layers) {
                val mid = layer.maskId ?: continue
                val loaded = MaskStore.loadById(context, mid)
                if (loaded != null && loaded.hasContent()) put(layer.id, loaded)
            }
        }
        val needsExifFrame = state.border.frameStyle == FrameStyle.EXIF_LIGHT ||
            state.border.frameStyle == FrameStyle.EXIF_DARK ||
            state.border.frameStyle == FrameStyle.FILM_STRIP
        val exifInfo = if (needsExifFrame) ImageOps.readExif(context, photoUri) else null
        val hasGeometryCrop = p.aspect != null ||
            p.straighten != 0f ||
            p.perspectiveH != 0f ||
            p.perspectiveV != 0f
        val targetShortEdge = if (hasGeometryCrop) {
            (baseTilePx * 1.35f).toInt().coerceAtMost(960)
        } else {
            baseTilePx
        }
        val bmp = runCatching {
            ImageOps.loadForCrop(context, photoUri, targetShortEdge, maxLongEdge = 1280)
        }.getOrNull()
        if (bmp != null) {
            val out = runCatching {
                ImageOps.render(
                    src = bmp,
                    state = state,
                    lut = lut,
                    mask = mask,
                    customTypeface = { name, bold -> FontStore.typeface(context, name, bold) },
                    lutResolver = { key -> runCatching { LutPack.load(context, key) }.getOrNull() },
                    exifInfo = exifInfo,
                    layerMasks = layerMasks,
                )
            }.getOrNull()
            if (out == null || out !== bmp) bmp.recycle()
            out?.let { it to false }
        } else {
            null
        }
    }

    LaunchedEffect(externalToastSeq) {
        if (externalToastSeq > 0 && !externalToast.isNullOrBlank()) {
            toast = externalToast
        }
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2000)
            toast = null
        }
    }

    // Serves on-demand thumbnails for scrolled-to tiles if earlier items were evicted by the LRU cap.
    LaunchedEffect(Unit) {
        for (p in onDemandThumbRequests) {
            val stampKey = p.id to p.updatedAt
            val isCurrent = projects.any { it.id == p.id && it.updatedAt == p.updatedAt }
            val cached = thumbStampCache.get(p.id)
            if (!isCurrent || (cached != null && cached.first == p.updatedAt)) {
                inFlightThumbKeys.remove(stampKey)
                continue
            }
            val result = try {
                renderProjectThumb(p)
            } finally {
                inFlightThumbKeys.remove(stampKey)
            }
            val stillCurrent = projects.any { it.id == p.id && it.updatedAt == p.updatedAt }
            if (!stillCurrent) {
                result?.first?.recycle()
                continue
            }
            if (result != null) {
                val (rendered, fromDisk) = result
                thumbStampCache.put(p.id, p.updatedAt to rendered)
                thumbs = thumbStampCache.snapshot().mapValues { it.value.second }
                if (!fromDisk) {
                    scope.launch(Dispatchers.IO) {
                        ThumbDiskCache.put(context, p.id, p.updatedAt, rendered)
                    }
                }
            } else {
                failedThumbKeys.add(stampKey)
            }
        }
    }

    LaunchedEffect(refreshKey, localRefresh) {
        val loaded = withContext(Dispatchers.IO) { ProjectStore.load(context) }
        projects = loaded
        Project.rememberFavorites(loaded)
        albums = withContext(Dispatchers.IO) { AlbumStore.load(context) }
        recipes = withContext(Dispatchers.IO) { RecipeStore.load(context) }

        // Prune thumbnails for deleted or edited projects and reuse unchanged ones immediately.
        val latestStamps = loaded.associate { it.id to it.updatedAt }
        thumbStampCache.snapshot().forEach { (id, entry) ->
            if (latestStamps[id] != entry.first) thumbStampCache.remove(id)
        }
        failedThumbKeys.retainAll { latestStamps[it.first] == it.second }
        thumbs = thumbStampCache.snapshot().mapValues { it.value.second }
        launch(Dispatchers.IO) { ThumbDiskCache.prune(context, latestStamps) }

        // Progressively render missing or updated thumbnails without blocking the UI
        // or evicting the top visible items when the library exceeds the 32 MB LRU cap.
        val toRender = loaded.filter { p ->
            val cached = thumbStampCache.get(p.id)
            cached == null || cached.first != p.updatedAt
        }
        val prefetchBudgetKb = (thumbStampCache.maxSize() * 0.85f).toInt()
        var dirty = false
        for (idx in toRender.indices) {
            if (idx >= 6 && thumbStampCache.size() >= prefetchBudgetKb) break
            val p = toRender[idx]
            val stampKey = p.id to p.updatedAt
            if (!inFlightThumbKeys.add(stampKey)) continue
            val result = try {
                renderProjectThumb(p)
            } finally {
                inFlightThumbKeys.remove(stampKey)
            }
            if (projects.none { it.id == p.id && it.updatedAt == p.updatedAt }) {
                result?.first?.recycle()
                continue
            }
            if (result != null) {
                val (rendered, fromDisk) = result
                thumbStampCache.put(p.id, p.updatedAt to rendered)
                if (!fromDisk) {
                    scope.launch(Dispatchers.IO) {
                        ThumbDiskCache.put(context, p.id, p.updatedAt, rendered)
                    }
                }
                dirty = true
                if (idx < 6 || idx % 4 == 3) {
                    thumbs = thumbStampCache.snapshot().mapValues { it.value.second }
                    dirty = false
                }
            } else {
                failedThumbKeys.add(stampKey)
            }
        }
        if (dirty) {
            thumbs = thumbStampCache.snapshot().mapValues { it.value.second }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            val recipeToApply = pendingRecipe
            pendingRecipe = null
            scope.launch {
                val local = PhotoStore.import(context, uri)
                val seed = recipeToApply?.let { Project.from(local, it.toState()) }
                onOpenPhoto(local, seed)
            }
        } else {
            pendingRecipe = null
        }
    }

    val latestProjects by rememberUpdatedState(projects)
    val latestOnOpenPhoto by rememberUpdatedState(onOpenPhoto)
    val latestOnDeleteProject by rememberUpdatedState(onDeleteProject)

    val openLatestNow = remember(context, scope) {
        {
            scope.launch {
                val uri = withContext(Dispatchers.IO) { LatestPhoto.findLatestUri(context) }
                if (uri != null) {
                    val local = PhotoStore.import(context, uri)
                    latestOnOpenPhoto(local, null)
                } else {
                    toast = context.getString(R.string.v19_edit_latest_empty)
                }
            }
            Unit
        }
    }
    val latestPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted || LatestPhoto.hasPermission(context)) {
            openLatestNow()
        } else {
            toast = context.getString(R.string.v19_edit_latest_perm_denied)
        }
    }
    val onEditLatest = remember(context, latestPermissionLauncher, openLatestNow) {
        {
            if (LatestPhoto.hasPermission(context)) {
                openLatestNow()
            } else {
                latestPermissionLauncher.launch(LatestPhoto.requiredPermission())
            }
        }
    }

    val importPhoto = remember(picker) {
        { applyRecipe: Recipe? ->
            pendingRecipe = applyRecipe
            picker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        }
    }
    val onImportDefault = remember(importPhoto) { { importPhoto(null) } }
    val onImportCube = remember(importPhoto) {
        {
            val latest = latestProjects.firstOrNull()
            if (latest != null) latestOnOpenPhoto(latest.uri(), latest) else importPhoto(null)
        }
    }
    val onApplyRecipe = remember(importPhoto) {
        { recipe: Recipe ->
            val latest = latestProjects.firstOrNull()
            if (latest != null) {
                val applied = Project.from(latest.uri(), recipe.applyTo(latest.toState()), latest.id)
                latestOnOpenPhoto(latest.uri(), applied)
            } else {
                importPhoto(recipe)
            }
        }
    }
    val onOpenProject = remember {
        { p: Project -> latestOnOpenPhoto(p.uri(), p) }
    }
    val onToggleFavorite = remember(context) {
        { p: Project ->
            projects = ProjectStore.toggleFavorite(context, p.id)
        }
    }
    val onDuplicateProject = remember(context, scope) {
        { p: Project ->
            scope.launch {
                val next = ProjectStore.duplicate(context, p)
                if (next != null) {
                    projects = next
                    localRefresh++
                    toast = context.getString(R.string.lib_duplicated_toast)
                }
            }
            Unit
        }
    }
    val onDeleteSingle: (Project) -> Unit = remember {
        { p: Project ->
            latestOnDeleteProject(p)
            localRefresh++
            Unit
        }
    }
    val onDeleteMany = remember {
        { targets: List<Project> ->
            if (targets.isNotEmpty()) {
                targets.forEach { latestOnDeleteProject(it) }
                localRefresh++
            }
        }
    }
    val onAlbumsChanged = remember { { next: List<Album> -> albums = next } }
    val onSelectTab = remember { { next: LibraryTab -> tab = next } }
    val onSeeAllPhotos = remember { { tab = LibraryTab.PHOTOS } }
    val onRequestThumb = remember {
        { p: Project ->
            val stampKey = p.id to p.updatedAt
            val cached = thumbStampCache.get(p.id)
            if ((cached == null || cached.first != p.updatedAt) &&
                stampKey !in failedThumbKeys &&
                inFlightThumbKeys.add(stampKey)
            ) {
                onDemandThumbRequests.trySend(p)
            }
            Unit
        }
    }

    LiquidGlassScope(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowBlack),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Subtle darkroom atmospheric luminance depth so Liquid Glass refracts cleanly
            // even when the library is sparse or empty.
            DarkroomAmbientBackdrop(modifier = Modifier.fillMaxSize())

            // Full-bleed edge-to-edge scrolling pages flowing smoothly behind both
            // the floating Liquid Glass top header and bottom navigation dock.
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val forward = targetState.ordinal > initialState.ordinal
                    val enter = slideInHorizontally(
                        animationSpec = LiquidMotion.NavigationSpring,
                        initialOffsetX = { if (forward) it / 8 else -it / 8 },
                    ) + fadeIn(tween(LiquidMotion.FastFadeDurationMs))
                    val exit = slideOutHorizontally(
                        animationSpec = LiquidMotion.NavigationSpring,
                        targetOffsetX = { if (forward) -it / 10 else it / 10 },
                    ) + fadeOut(tween(LiquidMotion.FastFadeDurationMs))
                    (enter togetherWith exit).using(SizeTransform(clip = false))
                },
                modifier = Modifier.fillMaxSize(),
                label = "libraryTabTransition",
            ) { currentTab ->
                if (currentTab == LibraryTab.HOME) {
                    HomeTab(
                        projects = projects,
                        thumbs = thumbs,
                        albums = albums,
                        recipes = recipes,
                        onImport = onImportDefault,
                        onEditLatest = onEditLatest,
                        onImportCube = onImportCube,
                        onBatch = onOpenBatch,
                        onApplyRecipe = onApplyRecipe,
                        onOpen = onOpenProject,
                        onSeeAll = onSeeAllPhotos,
                        onToggleFavorite = onToggleFavorite,
                        onDuplicate = onDuplicateProject,
                        onDelete = onDeleteSingle,
                        onAlbumsChanged = onAlbumsChanged,
                        onRequestThumb = onRequestThumb,
                    )
                } else {
                    PhotosTab(
                        projects = projects,
                        thumbs = thumbs,
                        albums = albums,
                        onImport = onImportDefault,
                        onOpen = onOpenProject,
                        onToggleFavorite = onToggleFavorite,
                        onDuplicate = onDuplicateProject,
                        onDelete = onDeleteSingle,
                        onDeleteMany = onDeleteMany,
                        onAlbumsChanged = onAlbumsChanged,
                        onRequestThumb = onRequestThumb,
                    )
                }
            }

            // Floating Liquid Glass top chrome (ungrouped shapes so each captures only its tight bounds)
            LibraryHeader(
                onAbout = onOpenAbout,
                modifier = Modifier.align(Alignment.TopCenter),
            )

            // Full-width lush floating Liquid Glass navigation dock
            BottomNav(
                selected = tab,
                onSelect = onSelectTab,
                onBatch = onOpenBatch,
                modifier = Modifier.align(Alignment.BottomCenter),
            )

            // Animated Liquid Glass toast floating cleanly above the dock
            LibraryToast(
                toast = toast,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

// ---------------------------------------------------------------- chrome

@Composable
private fun LiquidGlassScope.LibraryHeader(
    onAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillAppearance = remember { FlowLiquidGlassDefaults.Appearance.sizedFor(50.dp) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        LiquidGlassSurface(
            modifier = Modifier.weight(1f, fill = false),
            cornerRadius = 26.dp,
            tint = FlowLiquidGlassDefaults.DockTint,
            appearance = pillAppearance,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "flow",
                    color = FlowText,
                    fontFamily = FlowHeadline,
                    fontSize = 22.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                )
                Text(
                    text = stringResource(R.string.library_tagline),
                    color = FlowCream.copy(alpha = 0.80f),
                    fontFamily = FlowMono,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        LiquidGlassIconButton(
            onClick = onAbout,
            size = 46.dp,
            tint = FlowLiquidGlassDefaults.ControlTint,
            pressScale = 1.10f,
        ) {
            LibrarySlidersGlyph(FlowText)
        }
    }
}

@Composable
private fun LiquidGlassScope.BottomNav(
    selected: LibraryTab,
    onSelect: (LibraryTab) -> Unit,
    onBatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedIndex = if (selected == LibraryTab.HOME) 0 else 1
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnBatch by rememberUpdatedState(onBatch)
    val handleSelect = remember {
        { idx: Int ->
            when (idx) {
                0 -> latestOnSelect(LibraryTab.HOME)
                1 -> latestOnSelect(LibraryTab.PHOTOS)
                else -> latestOnBatch()
            }
        }
    }

    LiquidGlassSegmentedBar(
        itemCount = 3,
        selectedIndex = selectedIndex,
        onSelect = handleSelect,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        height = 70.dp,
        cornerRadius = 35.dp,
        tint = FlowLiquidGlassDefaults.DockTint,
        lensTint = FlowLiquidGlassDefaults.LensTint,
        innerPadding = 5.dp,
    ) { index, isSelected ->
        val contentTint by animateColorAsState(
            targetValue = if (isSelected) FlowCream else FlowTextDim,
            animationSpec = LiquidMotion.expandSpec(),
            label = "dockTabTint",
        )
        val label = when (index) {
            0 -> stringResource(R.string.nav_home)
            1 -> stringResource(R.string.nav_photos)
            else -> stringResource(R.string.home_batch)
        }
        val mono = index == 2
        Column(
            modifier = Modifier.padding(horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            when (index) {
                0 -> HomeGlyph(contentTint, glyphSize = 21.dp)
                1 -> PhotosGlyph(contentTint, glyphSize = 21.dp)
                else -> BatchGlyph(contentTint, glyphSize = 21.dp)
            }
            Text(
                text = label,
                color = contentTint,
                fontFamily = if (mono) FlowMono else null,
                fontSize = if (mono) 11.5.sp else 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = if (mono) 0.5.sp else 0.15.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LiquidGlassScope.LibraryToast(
    toast: String?,
    modifier: Modifier = Modifier,
) {
    var lastToast by remember { mutableStateOf("") }
    if (toast != null) {
        lastToast = toast
    }
    val toastAppearance = remember { FlowLiquidGlassDefaults.Appearance.sizedFor(36.dp) }

    AnimatedVisibility(
        visible = toast != null,
        enter = slideInVertically(
            animationSpec = LiquidMotion.expandSpec(),
            initialOffsetY = { it / 2 },
        ) + fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
        exit = slideOutVertically(
            animationSpec = LiquidMotion.collapseSpec(),
            targetOffsetY = { it / 2 },
        ) + fadeOut(tween(LiquidMotion.FastFadeDurationMs)),
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 96.dp),
    ) {
        LiquidGlassSurface(
            cornerRadius = 20.dp,
            tint = FlowLiquidGlassDefaults.ToastTint,
            appearance = toastAppearance,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        ) {
            Text(
                text = lastToast,
                color = FlowCream,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

// ---------------------------------------------------------------- glyphs

@Composable
internal fun LibrarySlidersGlyph(tint: Color) {
    Box(
        Modifier
            .size(16.dp)
            .drawWithCache {
                val w = size.minDimension * 0.09f
                val r = size.minDimension * 0.11f
                onDrawBehind {
                    for (i in 0 until 3) {
                        val y = size.height * (0.22f + i * 0.28f)
                        drawLine(
                            tint,
                            Offset(0f, y),
                            Offset(size.width, y),
                            strokeWidth = w,
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            tint,
                            radius = r,
                            center = Offset(size.width * (0.30f + i * 0.20f), y),
                        )
                    }
                }
            },
    )
}

@Composable
internal fun PlusGlyph(tint: Color, glyphSize: Dp = 18.dp) {
    Box(
        Modifier
            .size(glyphSize)
            .drawWithCache {
                val s = size.minDimension
                val w = s * 0.11f
                val vStart = Offset(s * 0.5f, s * 0.18f)
                val vEnd = Offset(s * 0.5f, s * 0.82f)
                val hStart = Offset(s * 0.18f, s * 0.5f)
                val hEnd = Offset(s * 0.82f, s * 0.5f)
                onDrawBehind {
                    drawLine(tint, vStart, vEnd, strokeWidth = w, cap = StrokeCap.Round)
                    drawLine(tint, hStart, hEnd, strokeWidth = w, cap = StrokeCap.Round)
                }
            },
    )
}

@Composable
private fun HomeGlyph(tint: Color, glyphSize: Dp = 21.dp) {
    Box(
        Modifier
            .size(glyphSize)
            .drawWithCache {
                val w = size.minDimension * 0.095f
                val stroke = Stroke(width = w, cap = StrokeCap.Round)
                val roof = Path().apply {
                    moveTo(size.width * 0.10f, size.height * 0.48f)
                    lineTo(size.width * 0.50f, size.height * 0.14f)
                    lineTo(size.width * 0.90f, size.height * 0.48f)
                }
                val box = Path().apply {
                    moveTo(size.width * 0.22f, size.height * 0.46f)
                    lineTo(size.width * 0.22f, size.height * 0.88f)
                    lineTo(size.width * 0.78f, size.height * 0.88f)
                    lineTo(size.width * 0.78f, size.height * 0.46f)
                }
                onDrawBehind {
                    drawPath(roof, tint, style = stroke)
                    drawPath(box, tint, style = stroke)
                }
            },
    )
}

@Composable
private fun PhotosGlyph(tint: Color, glyphSize: Dp = 21.dp) {
    Box(
        Modifier
            .size(glyphSize)
            .drawWithCache {
                val w = size.minDimension * 0.095f
                val stroke = Stroke(width = w)
                val topLeft = Offset(size.width * 0.12f, size.height * 0.16f)
                val rectSize = Size(size.width * 0.76f, size.height * 0.68f)
                val corner = CornerRadius(size.minDimension * 0.14f)
                val dotRadius = size.minDimension * 0.07f
                val dotCenter = Offset(size.width * 0.34f, size.height * 0.38f)
                onDrawBehind {
                    drawRoundRect(
                        tint,
                        topLeft = topLeft,
                        size = rectSize,
                        cornerRadius = corner,
                        style = stroke,
                    )
                    drawCircle(tint, radius = dotRadius, center = dotCenter)
                }
            },
    )
}

@Composable
internal fun BatchGlyph(tint: Color, glyphSize: Dp = 17.dp) {
    Box(
        Modifier
            .size(glyphSize)
            .drawWithCache {
                val w = size.minDimension * 0.095f
                val stroke = Stroke(width = w)
                val rectSize = Size(size.width * 0.64f, size.height * 0.64f)
                val corner = CornerRadius(size.minDimension * 0.10f)
                val offsets = FloatArray(3) { i -> size.width * (0.08f + i * 0.09f) }
                onDrawBehind {
                    for (i in 0 until 3) {
                        val off = offsets[i]
                        drawRoundRect(
                            tint.copy(alpha = 0.35f + i * 0.32f),
                            topLeft = Offset(off, off),
                            size = rectSize,
                            cornerRadius = corner,
                            style = stroke,
                        )
                    }
                }
            },
    )
}
