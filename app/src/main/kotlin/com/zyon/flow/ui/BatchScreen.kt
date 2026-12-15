/**
 * Flow — batch screen: choose a look, choose photos (with live thumbnails),
 * optional caption, format & quality, and export all.
 */

package com.zyon.flow.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import com.zyon.flow.edit.EditState
import com.zyon.flow.edit.ExportFormat
import com.zyon.flow.edit.ExportSettings
import com.zyon.flow.edit.FontStore
import com.zyon.flow.edit.ImageOps
import com.zyon.flow.edit.Lut
import com.zyon.flow.edit.LutPack
import com.zyon.flow.edit.PhotoStore
import com.zyon.flow.edit.Project
import com.zyon.flow.edit.ProjectStore
import com.zyon.flow.edit.Recipe
import com.zyon.flow.edit.RecipeStore
import com.zyon.flow.edit.TextLayer
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowSurface
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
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
    var selectedProject by remember { mutableStateOf<Project?>(null) }
    var selectedRecipe by remember { mutableStateOf<Recipe?>(null) }
    var exportSettings by remember { mutableStateOf(ExportSettings()) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<BatchProgress?>(null) }
    var doneMsg by remember { mutableStateOf<String?>(null) }
    var caption by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        recipes = withContext(Dispatchers.IO) { RecipeStore.load(context) }
        projects = withContext(Dispatchers.IO) { ProjectStore.load(context) }
        if (recipes.isNotEmpty()) {
            selectedRecipe = recipes.first()
        } else {
            selectedProject = projects.firstOrNull()
        }
        // Load small thumbnails for saved project look cards
        projects.take(24).forEach { p ->
            val bmp = ImageOps.load(context, p.uri(), 160)
            if (bmp != null) projectThumbs[p.id] = bmp
        }
    }

    // Load small thumbnails for any newly queued photos
    LaunchedEffect(uris) {
        val currentSet = uris.toSet()
        queueThumbs.keys.retainAll(currentSet)
        uris.forEach { uri ->
            if (!queueThumbs.containsKey(uri)) {
                val bmp = ImageOps.load(context, uri, 200)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        // ---- header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(FlowElevated)
                    .border(1.dp, FlowLine, CircleShape)
                    .clickable(enabled = !running) { onBack() },
                contentAlignment = Alignment.Center,
            ) {
                Text("←", color = FlowText, fontSize = 15.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.batch_title),
                    color = FlowText,
                    style = MaterialTheme.typography.titleLarge,
                    letterSpacing = 3.5.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.batch_subtitle),
                    color = FlowTextDim,
                    style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 0.8.sp,
                )
            }
        }

        // ---- 1. look
        SectionTitle(stringResource(R.string.batch_step_look))
        if (recipes.isEmpty() && projects.isEmpty()) {
            Text(
                text = stringResource(R.string.batch_no_projects),
                color = FlowTextDim,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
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
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) FlowCream.copy(alpha = 0.14f) else FlowElevated,
                                )
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) FlowCream else FlowLine,
                                    RoundedCornerShape(12.dp),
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
                            color = if (selected) FlowText else FlowTextDim,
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
                                .clip(RoundedCornerShape(12.dp))
                                .background(FlowElevated)
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) FlowCream else FlowLine,
                                    RoundedCornerShape(12.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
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
                            color = if (selected) FlowText else FlowTextDim,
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
        Spacer(Modifier.height(18.dp))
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
            Spacer(Modifier.height(10.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(uris, key = { _, u -> u.toString() }) { index, uri ->
                    val thumb = queueThumbs[uri]
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(FlowElevated)
                            .border(1.dp, FlowLine, RoundedCornerShape(12.dp)),
                    ) {
                        if (thumb != null) {
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        // index pill
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(FlowBlack.copy(alpha = 0.72f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = "${index + 1}",
                                color = FlowCream,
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
                                    .background(FlowBlack.copy(alpha = 0.75f))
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

        // ---- 3. caption
        Spacer(Modifier.height(18.dp))
        SectionTitle(stringResource(R.string.batch_step_caption))
        OutlinedTextField(
            value = caption,
            onValueChange = { if (!running) caption = it },
            singleLine = true,
            enabled = !running,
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
                focusedContainerColor = FlowElevated,
                unfocusedContainerColor = FlowElevated,
                disabledContainerColor = FlowSurface,
                focusedIndicatorColor = FlowCream,
                unfocusedIndicatorColor = FlowLine,
                cursorColor = FlowCream,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        )
        Text(
            text = stringResource(R.string.batch_caption_help),
            color = FlowTextDim,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )

        // ---- 4. format & quality
        Spacer(Modifier.height(16.dp))
        SectionTitle(stringResource(R.string.lib_batch_step_format))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(FlowSurface)
                .border(1.dp, FlowLine, RoundedCornerShape(14.dp))
                .padding(12.dp),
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
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) FlowCream.copy(alpha = 0.16f) else FlowElevated)
                            .border(
                                width = if (active) 1.5.dp else 1.dp,
                                color = if (active) FlowCream.copy(alpha = 0.85f) else FlowLine,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable(enabled = !running) {
                                exportSettings = exportSettings.copy(format = fmt)
                            }
                            .padding(vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = fmt.label,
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
            }

            if (exportSettings.format.usesQuality) {
                Spacer(Modifier.height(10.dp))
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
            } else {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.export_lossless_note),
                    color = FlowTextDim,
                    fontSize = 9.sp,
                )
            }
        }

        // ---- 5. export
        Spacer(Modifier.height(18.dp))
        SectionTitle(stringResource(R.string.lib_batch_step_export))

        val hasLook = selectedRecipe != null || selectedProject != null
        val ready = uris.isNotEmpty() && hasLook && !running

        Box(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(13.dp))
                .background(if (ready) FlowCream else FlowElevated)
                .border(1.dp, if (ready) FlowCream else FlowLine, RoundedCornerShape(13.dp))
                .clickable(enabled = ready) {
                    val lookState: EditState = selectedRecipe?.toState()
                        ?: selectedProject?.toState()
                        ?: return@clickable
                    val targetUris = uris.toList()
                    val activeSettings = exportSettings
                    val activeCaption = caption.takeIf { it.isNotBlank() }
                    running = true
                    doneMsg = null
                    progress = BatchProgress(0, targetUris.size, "", 0)
                    scope.launch {
                        val lut: Lut? = lookState.lutKey?.let {
                            runCatching { LutPack.load(context, it) }.getOrNull()
                        }
                        val result = if (activeSettings == ExportSettings()) {
                            BatchRunner.run(
                                context = context,
                                uris = targetUris,
                                state = lookState,
                                lut = lut,
                                caption = activeCaption,
                            ) { p -> progress = p }
                        } else {
                            runBatchWithSettings(
                                context = context,
                                uris = targetUris,
                                state = lookState,
                                lut = lut,
                                caption = activeCaption,
                                settings = activeSettings,
                            ) { p -> progress = p }
                        }
                        running = false
                        doneMsg = if (result.failed == 0) {
                            context.getString(R.string.batch_done, result.total)
                        } else {
                            context.getString(
                                R.string.batch_done_partial,
                                result.total - result.failed,
                                result.failed,
                            )
                        }
                    }
                }
                .padding(vertical = 15.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = when {
                    running -> stringResource(R.string.batch_exporting)
                    ready -> stringResource(R.string.batch_apply, uris.size)
                    else -> stringResource(R.string.batch_select_first)
                },
                color = if (ready) FlowBlack else FlowTextDim,
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 1.5.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
        }

        progress?.let { p ->
            if (running || doneMsg != null) {
                Spacer(Modifier.height(12.dp))
                Column(Modifier.padding(horizontal = 20.dp)) {
                    LinearProgressIndicator(
                        progress = { if (p.total == 0) 0f else p.done.toFloat() / p.total },
                        color = FlowCream,
                        trackColor = FlowLine,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    val failedSuffix = if (p.failed > 0) {
                        "  ·  " + stringResource(R.string.lib_batch_failed_count, p.failed)
                    } else {
                        ""
                    }
                    Text(
                        text = "${p.done}/${p.total}$failedSuffix",
                        color = FlowTextDim,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                    )
                }
            }
        }

        doneMsg?.let { m ->
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(FlowElevated)
                    .border(1.dp, FlowCream.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                    .padding(12.dp),
            ) {
                Text(
                    text = m,
                    color = FlowCream,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                )
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

/**
 * Runs batch export with custom [ExportSettings] (format/quality) while keeping
 * [BatchRunner.run] untouched and backward-compatible.
 */
private suspend fun runBatchWithSettings(
    context: Context,
    uris: List<Uri>,
    state: EditState,
    lut: Lut?,
    caption: String?,
    settings: ExportSettings,
    onProgress: (BatchProgress) -> Unit,
): BatchProgress = withContext(Dispatchers.Default) {
    var done = 0
    var failed = 0
    for ((index, uri) in uris.withIndex()) {
        val name = uri.lastPathSegment?.takeLast(24) ?: "photo"
        try {
            val src = ImageOps.load(context, uri, 2400)
            if (src == null) {
                failed++
            } else {
                val perPhoto = if (caption.isNullOrBlank()) {
                    state
                } else {
                    val resolved = caption
                        .replace("{n}", (index + 1).toString())
                        .replace("{total}", uris.size.toString())
                        .replace("{name}", name)
                    val template = state.overlays.texts.firstOrNull()
                        ?: TextLayer(id = 0L, text = "")
                    state.copy(
                        overlays = state.overlays.copy(
                            texts = listOf(template.copy(id = 0L, text = resolved, visible = true)),
                        ),
                    )
                }
                val out = ImageOps.render(
                    src = src,
                    state = perPhoto,
                    lut = lut,
                    mask = null,
                    customTypeface = { fontName, bold -> FontStore.typeface(context, fontName, bold) },
                    lutResolver = { key -> runCatching { LutPack.load(context, key) }.getOrNull() },
                )
                val ok = ImageOps.export(context, out, settings)
                if (!ok) failed++
                if (out !== src) out.recycle()
                src.recycle()
            }
        } catch (t: Throwable) {
            failed++
        }
        done++
        withContext(Dispatchers.Main) {
            onProgress(BatchProgress(done, uris.size, name, failed))
        }
    }
    BatchProgress(done, uris.size, "", failed)
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = FlowTextDim,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 9.sp,
        letterSpacing = 2.sp,
        modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun BatchChip(
    label: String,
    accent: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (accent) FlowCream.copy(alpha = 0.16f) else FlowElevated)
            .border(
                1.dp,
                if (accent) FlowCream.copy(alpha = 0.45f) else FlowLine,
                RoundedCornerShape(10.dp),
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            color = if (!enabled) FlowTextDim else if (accent) FlowCream else FlowText,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal,
            letterSpacing = 0.8.sp,
        )
    }
}
