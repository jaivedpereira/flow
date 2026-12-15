/**
 * Flow — the library, rebuilt to the new shell.
 *
 * Two tabs: Início is a landing page with a hero card and the most recent edits;
 * Minhas fotos is the library itself, with filters, sorting, selection and albums.
 *
 * The header and bottom bar are drawn once here rather than duplicated per page.
 */

package com.zyon.flow.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.R
import com.zyon.flow.edit.Album
import com.zyon.flow.edit.AlbumStore
import com.zyon.flow.edit.FontStore
import com.zyon.flow.edit.ImageOps
import com.zyon.flow.edit.LutPack
import com.zyon.flow.edit.MaskStore
import com.zyon.flow.edit.PhotoStore
import com.zyon.flow.edit.Project
import com.zyon.flow.edit.ProjectStore
import com.zyon.flow.edit.RecipeStore
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.glassControl
import kotlinx.coroutines.Dispatchers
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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf(LibraryTab.HOME) }
    var projects by remember { mutableStateOf<List<Project>>(emptyList()) }
    var thumbs by remember { mutableStateOf<Map<Long, Bitmap>>(emptyMap()) }
    val thumbStampCache = remember { mutableMapOf<Long, Pair<Long, Bitmap>>() }
    var albums by remember { mutableStateOf<List<Album>>(emptyList()) }
    var recipesCount by remember { mutableIntStateOf(0) }
    var localRefresh by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2000)
            toast = null
        }
    }

    LaunchedEffect(refreshKey, localRefresh) {
        val loaded = withContext(Dispatchers.IO) { ProjectStore.load(context) }
        projects = loaded
        Project.rememberFavorites(loaded)
        albums = withContext(Dispatchers.IO) { AlbumStore.load(context) }
        recipesCount = withContext(Dispatchers.IO) { RecipeStore.load(context).size }

        // Prune thumbnails for deleted projects and reuse unchanged ones immediately.
        val validIds = loaded.map { it.id }.toSet()
        thumbStampCache.keys.retainAll(validIds)
        val initialMap = mutableMapOf<Long, Bitmap>()
        loaded.forEach { p ->
            val cached = thumbStampCache[p.id]
            if (cached != null && cached.first == p.updatedAt) {
                initialMap[p.id] = cached.second
            }
        }
        thumbs = initialMap.toMap()

        // Progressively render missing or updated thumbnails without blocking the UI.
        val toRender = loaded.filter { p ->
            val cached = thumbStampCache[p.id]
            cached == null || cached.first != p.updatedAt
        }
        val working = initialMap.toMutableMap()
        var dirty = false
        toRender.forEachIndexed { idx, p ->
            val rendered = withContext(Dispatchers.IO) {
                val lut = p.lutKey?.let { runCatching { LutPack.load(context, it) }.getOrNull() }
                val mask = if (p.useMask) MaskStore.load(context, p.id) else null
                val bmp = runCatching { ImageOps.load(context, p.uri(), 320) }.getOrNull()
                if (bmp != null) {
                    val out = runCatching {
                        ImageOps.render(
                            src = bmp,
                            state = p.toState(),
                            lut = lut,
                            mask = mask,
                            customTypeface = { name, bold -> FontStore.typeface(context, name, bold) },
                            lutResolver = { key -> runCatching { LutPack.load(context, key) }.getOrNull() },
                        )
                    }.getOrNull()
                    if (out == null || out !== bmp) bmp.recycle()
                    out
                } else {
                    null
                }
            }
            if (rendered != null) {
                thumbStampCache[p.id] = p.updatedAt to rendered
                working[p.id] = rendered
                dirty = true
                if (idx < 6 || idx % 4 == 3) {
                    thumbs = working.toMap()
                    dirty = false
                }
            }
        }
        if (dirty) {
            thumbs = working.toMap()
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val local = PhotoStore.import(context, uri)
                onOpenPhoto(local, null)
            }
        }
    }

    fun importPhoto() {
        picker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
        )
    }

    fun duplicateProject(p: Project) {
        scope.launch {
            val next = ProjectStore.duplicate(context, p)
            if (next != null) {
                projects = next
                localRefresh++
                toast = context.getString(R.string.lib_duplicated_toast)
            }
        }
    }

    fun deleteProjects(targets: List<Project>) {
        if (targets.isEmpty()) return
        targets.forEach { onDeleteProject(it) }
        localRefresh++
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowBlack)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            LibraryHeader(onAbout = onOpenAbout)

            Box(Modifier.weight(1f)) {
                if (tab == LibraryTab.HOME) {
                    HomeTab(
                        projects = projects,
                        thumbs = thumbs,
                        albums = albums,
                        recipesCount = recipesCount,
                        onImport = { importPhoto() },
                        onBatch = onOpenBatch,
                        onOpen = { p -> onOpenPhoto(p.uri(), p) },
                        onSeeAll = { tab = LibraryTab.PHOTOS },
                        onToggleFavorite = { p ->
                            projects = ProjectStore.toggleFavorite(context, p.id)
                        },
                        onDuplicate = ::duplicateProject,
                        onDelete = { p ->
                            onDeleteProject(p)
                            localRefresh++
                        },
                        onAlbumsChanged = { albums = it },
                    )
                } else {
                    PhotosTab(
                        projects = projects,
                        thumbs = thumbs,
                        albums = albums,
                        onImport = { importPhoto() },
                        onOpen = { p -> onOpenPhoto(p.uri(), p) },
                        onToggleFavorite = { p ->
                            projects = ProjectStore.toggleFavorite(context, p.id)
                        },
                        onDuplicate = ::duplicateProject,
                        onDelete = { p ->
                            onDeleteProject(p)
                            localRefresh++
                        },
                        onDeleteMany = ::deleteProjects,
                        onAlbumsChanged = { albums = it },
                    )
                }
            }

            BottomNav(
                selected = tab,
                onSelect = { tab = it },
                onBatch = onOpenBatch,
            )
        }

        toast?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 86.dp)
                    .glassControl(shape = RoundedCornerShape(20.dp), tint = GlassTint.ACTIVE, elevation = 10.dp)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(
                    text = msg,
                    color = FlowCream,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- chrome

@Composable
private fun LibraryHeader(onAbout: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 18.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "flow",
                color = FlowText,
                fontSize = 27.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
            Text(
                text = stringResource(R.string.library_tagline),
                color = FlowTextDim,
                fontSize = 8.sp,
                letterSpacing = 2.2.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Box(
            modifier = Modifier
                .size(38.dp)
                .glassControl(shape = CircleShape, tint = GlassTint.CONTROL)
                .clickable(onClick = onAbout),
            contentAlignment = Alignment.Center,
        ) {
            LibrarySlidersGlyph(FlowText)
        }
    }
}

@Composable
private fun BottomNav(
    selected: LibraryTab,
    onSelect: (LibraryTab) -> Unit,
    onBatch: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .glassControl(shape = RoundedCornerShape(20.dp), tint = GlassTint.PANEL),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavTab(
            label = stringResource(R.string.nav_home),
            icon = { HomeGlyph(it) },
            active = selected == LibraryTab.HOME,
            modifier = Modifier.weight(1f),
        ) { onSelect(LibraryTab.HOME) }
        NavTab(
            label = stringResource(R.string.nav_photos),
            icon = { PhotosGlyph(it) },
            active = selected == LibraryTab.PHOTOS,
            modifier = Modifier.weight(1f),
        ) { onSelect(LibraryTab.PHOTOS) }
        NavTab(
            label = stringResource(R.string.home_batch),
            icon = { BatchGlyph(it) },
            active = false,
            modifier = Modifier.weight(0.8f),
        ) { onBatch() }
    }
}

@Composable
private fun NavTab(
    label: String,
    icon: @Composable (Color) -> Unit,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(15.dp))
            .background(if (active) FlowElevated else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon(if (active) FlowCream else FlowTextDim)
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = if (active) FlowText else FlowTextDim,
            fontSize = 9.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            letterSpacing = 0.3.sp,
        )
    }
}

// ---------------------------------------------------------------- glyphs

@Composable
internal fun LibrarySlidersGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(15.dp)) {
        val w = size.minDimension * 0.09f
        for (i in 0 until 3) {
            val y = size.height * (0.22f + i * 0.28f)
            drawLine(
                tint,
                androidx.compose.ui.geometry.Offset(0f, y),
                androidx.compose.ui.geometry.Offset(size.width, y),
                strokeWidth = w,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            drawCircle(
                tint,
                radius = size.minDimension * 0.11f,
                center = androidx.compose.ui.geometry.Offset(size.width * (0.30f + i * 0.20f), y),
            )
        }
    }
}

@Composable
private fun HomeGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(17.dp)) {
        val w = size.minDimension * 0.10f
        val roof = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.10f, size.height * 0.48f)
            lineTo(size.width * 0.5f, size.height * 0.14f)
            lineTo(size.width * 0.90f, size.height * 0.48f)
        }
        drawPath(roof, tint, style = androidx.compose.ui.graphics.drawscope.Stroke(width = w))
        val box = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.22f, size.height * 0.46f)
            lineTo(size.width * 0.22f, size.height * 0.88f)
            lineTo(size.width * 0.78f, size.height * 0.88f)
            lineTo(size.width * 0.78f, size.height * 0.46f)
        }
        drawPath(box, tint, style = androidx.compose.ui.graphics.drawscope.Stroke(width = w))
    }
}

@Composable
private fun PhotosGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(17.dp)) {
        val w = size.minDimension * 0.10f
        drawRoundRect(
            tint,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.12f, size.height * 0.16f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.76f, size.height * 0.68f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.14f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
        )
        drawCircle(
            tint,
            radius = size.minDimension * 0.07f,
            center = androidx.compose.ui.geometry.Offset(size.width * 0.34f, size.height * 0.38f),
        )
    }
}

@Composable
internal fun BatchGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(17.dp)) {
        val w = size.minDimension * 0.10f
        for (i in 0 until 3) {
            val off = size.width * (0.08f + i * 0.09f)
            drawRoundRect(
                tint.copy(alpha = 0.35f + i * 0.32f),
                topLeft = androidx.compose.ui.geometry.Offset(off, off),
                size = androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.64f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.10f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
            )
        }
    }
}
