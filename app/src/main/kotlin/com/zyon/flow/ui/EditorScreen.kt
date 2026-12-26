/**
 * Flow — editor: preset carousel with live photo thumbnails.
 */

package com.zyon.flow.ui

import com.zyon.flow.R

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.edit.Adjustments
import com.zyon.flow.edit.CubeCatalog
import com.zyon.flow.edit.CubeTag
import com.zyon.flow.edit.EditState
import com.zyon.flow.edit.Effect
import com.zyon.flow.edit.Effects
import com.zyon.flow.edit.ExifInfo
import com.zyon.flow.edit.GpuPreviewParams
import com.zyon.flow.edit.GpuPreviewShader
import com.zyon.flow.edit.ImageOps
import com.zyon.flow.edit.LayerContent
import com.zyon.flow.edit.Layers
import com.zyon.flow.edit.Lut
import com.zyon.flow.edit.LutEntry
import com.zyon.flow.edit.LutPack
import com.zyon.flow.edit.MaskStore
import com.zyon.flow.edit.CubeIO
import com.zyon.flow.edit.MaskData
import com.zyon.flow.edit.MaskShape
import com.zyon.flow.edit.MaskShapes
import com.zyon.flow.edit.Overlays
import com.zyon.flow.edit.PhotoLayer
import com.zyon.flow.edit.Prefs
import com.zyon.flow.edit.ProjectSnapshot
import com.zyon.flow.edit.RecipeShare
import com.zyon.flow.edit.SnapshotStore
import com.zyon.flow.edit.TextLayer
import com.zyon.flow.edit.Transform
import com.zyon.flow.edit.PhotoStore
import com.zyon.flow.edit.hasAnyChange
import com.zyon.flow.edit.maskOverlayBitmap
import com.zyon.flow.edit.Project
import com.zyon.flow.edit.ProjectStore
import com.zyon.flow.edit.Recipe
import com.zyon.flow.edit.RecipeStore
import com.zyon.flow.ui.theme.DarkroomAmbientBackdrop
import com.zyon.flow.ui.theme.FlowLiquidGlassDefaults
import com.zyon.flow.ui.theme.LiquidGlassBar
import com.zyon.flow.ui.theme.LiquidGlassCorners
import com.zyon.flow.ui.theme.LiquidGlassGroup
import com.zyon.flow.ui.theme.LiquidGlassIconButton
import com.zyon.flow.ui.theme.LiquidGlassPill
import com.zyon.flow.ui.theme.LiquidGlassScope
import com.zyon.flow.ui.theme.LiquidGlassSheet
import com.zyon.flow.ui.theme.LiquidGlassSurface
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.glassControl
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowGlassRimBottom
import com.zyon.flow.ui.theme.FlowGlassRimTop
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowMono
import com.zyon.flow.ui.theme.FlowOnPrimary
import com.zyon.flow.ui.theme.FlowOutline
import com.zyon.flow.ui.theme.FlowPrimaryTrack
import com.zyon.flow.ui.theme.FlowRaised
import com.zyon.flow.ui.theme.FlowSurface
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.rememberLiquidGlassGroup
import com.zyon.flow.ui.theme.rememberLiquidPressState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREVIEW_MIN_MAX_DIM = 1600
private const val PREVIEW_CEILING_MAX_DIM = 2048
private const val FAST_PREVIEW_MAX = 800
private const val EXPORT_MAX = 3000

/**
 * Computes a screen-adaptive editor preview long-edge target in pixels.
 * Keeps 1080p phones at 1600px (4:3 = 1.92 MP, staying under ImageOps' 2 MP detail
 * cap while exceeding 1080px display width) and scales up to 2048px on 1.5K/QHD+ displays.
 */
internal fun editorPreviewMaxDim(screenWidthPx: Int, screenHeightPx: Int): Int {
    val shortEdge = minOf(screenWidthPx, screenHeightPx)
    val scaled = kotlin.math.round(shortEdge * 1.45f).toInt()
    return scaled.coerceIn(PREVIEW_MIN_MAX_DIM, PREVIEW_CEILING_MAX_DIM)
}

/** Target dimensions for the interactive drag preview without upscaling small photos. */
internal fun fastPreviewSize(
    width: Int,
    height: Int,
    maxDim: Int = FAST_PREVIEW_MAX,
): Pair<Int, Int> {
    if (width <= 0 || height <= 0) return width.coerceAtLeast(1) to height.coerceAtLeast(1)
    val longEdge = maxOf(width, height)
    if (longEdge <= maxDim) return width to height
    val scale = maxDim.toFloat() / longEdge.toFloat()
    return (width * scale).toInt().coerceAtLeast(1) to (height * scale).toInt().coerceAtLeast(1)
}

private suspend fun buildFastPreview(src: Bitmap): Bitmap {
    val (tw, th) = fastPreviewSize(src.width, src.height)
    if (tw == src.width && th == src.height) return src
    return withContext(Dispatchers.Default) {
        Bitmap.createScaledBitmap(src, tw, th, true)
    }
}

private data class FastRenderRequest(
    val gen: Long,
    val state: EditState,
)

private data class CroppedPreviewCache(
    val transform: Transform,
    val full: Bitmap,
    val fast: Bitmap,
)

/**
 * Return only non-empty per-layer masks whose layer in [editState] currently carries
 * a non-blank `maskId`, keeping Undo/Redo and Snapshot restores consistent with disk state.
 */
private fun activeLayerMasksFor(
    editState: EditState,
    masks: Map<Long, MaskData>,
): Map<Long, MaskData> {
    if (masks.isEmpty() || editState.layers.isEmpty()) return emptyMap()
    val out = HashMap<Long, MaskData>(masks.size)
    editState.layers.forEach { layer ->
        if (!layer.maskId.isNullOrBlank()) {
            masks[layer.id]?.takeIf { !it.isEmpty }?.let { out[layer.id] = it }
        }
    }
    return out
}

/**
 * Coordinates interactive low-res [fastStage] updates against settled full-res [lookStage]
 * renders so a late fast render can never overwrite a settled full-resolution frame, while
 * still allowing smooth live updates during continuous slider drags.
 */
internal class PreviewRenderGate {
    private var latestGen: Long = 0L
    private var settledGen: Long = 0L
    private var appliedFastGen: Long = 0L

    @Synchronized
    fun nextGeneration(): Long {
        latestGen += 1L
        return latestGen
    }

    @Synchronized
    fun isFastEligible(gen: Long): Boolean = gen > settledGen && gen >= appliedFastGen

    @Synchronized
    fun shouldApplyFast(gen: Long): Boolean {
        if (gen <= settledGen || gen < appliedFastGen) return false
        appliedFastGen = gen
        return true
    }

    @Synchronized
    fun markFullSettled(gen: Long): Boolean {
        if (gen != latestGen) return false
        settledGen = gen
        return true
    }

    @Synchronized
    fun reset() {
        latestGen += 1L
        settledGen = latestGen
        appliedFastGen = latestGen
    }
}

@Composable
fun EditorScreen(
    photoUri: Uri?,
    initial: Project?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val previewMax = remember(context) {
        context.resources.displayMetrics.let { dm ->
            editorPreviewMaxDim(dm.widthPixels, dm.heightPixels)
        }
    }
    val renderGate = remember { PreviewRenderGate() }

    var previewSrc by remember { mutableStateOf<Bitmap?>(null) }
    /** Half-size copy of previewSrc. Used for in-between frames during a drag. */
    var fastSrc by remember { mutableStateOf<Bitmap?>(null) }
    /** The low-res frame produced during a drag, replaced by the full one when it settles. */
    var fastStage by remember { mutableStateOf<Bitmap?>(null) }
    var exportSrc by remember { mutableStateOf<Bitmap?>(null) }
    var currentUri by remember { mutableStateOf<Uri?>(photoUri) }
    var savedProjectId by remember(initial?.id, currentUri) { mutableStateOf(initial?.id) }
    var showColorWheels by remember { mutableStateOf(false) }
    var rendered by remember { mutableStateOf<Bitmap?>(null) }
    /** Fully processed frame at 100% strength; the intensity slider blends toward it. */
    var lookStage by remember { mutableStateOf<Bitmap?>(null) }
    var state by remember { mutableStateOf(initial?.toState() ?: EditState()) }
    var activeLut by remember { mutableStateOf<Lut?>(null) }
    var exifInfo by remember { mutableStateOf<ExifInfo?>(null) }
    var croppedPreview by remember { mutableStateOf<CroppedPreviewCache?>(null) }
    var layerMasks by remember { mutableStateOf<Map<Long, MaskData>>(emptyMap()) }
    var brushErase by remember { mutableStateOf(false) }
    var loupeTouchPos by remember { mutableStateOf<Offset?>(null) }
    var shapeApplyVersion by remember { mutableIntStateOf(0) }
    var snapshots by remember { mutableStateOf<List<ProjectSnapshot>>(emptyList()) }
    var showSnapshotsSheet by remember { mutableStateOf(false) }
    var showLutCompare by remember { mutableStateOf(false) }
    var showImportRecipeDialog by remember { mutableStateOf(false) }
    var shareRecipeTarget by remember { mutableStateOf<Recipe?>(null) }
    var qrRecipeTarget by remember { mutableStateOf<Recipe?>(null) }
    var pendingExportRecipe by remember { mutableStateOf<Recipe?>(null) }
    var lookStageAdj by remember { mutableStateOf(state.adjustments) }
    var fastStageAdj by remember { mutableStateOf(state.adjustments) }
    var renderedAdj by remember { mutableStateOf(state.adjustments) }
    var mode by remember { mutableIntStateOf(0) }
    var trayExpanded by remember { mutableStateOf(true) }
    var holdingOriginal by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    /** Which stage the export overlay is reporting, and how far along. */
    var renderStage by remember { mutableStateOf(RenderStage.PREPARING) }
    var renderProgress by remember { mutableStateOf<Float?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var mask by remember { mutableStateOf(MaskData()) }
    var brushing by remember { mutableStateOf(false) }
    var brushRadius by remember { mutableFloatStateOf(0.10f) }
    var maskVersion by remember { mutableIntStateOf(0) }
    var canvasSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var splitMode by remember { mutableStateOf(false) }
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    /** Range-mask controls: luminance band, or hue band. */
    var rangeMin by remember { mutableFloatStateOf(0f) }
    var rangeMax by remember { mutableFloatStateOf(0.45f) }
    var rangeHue by remember { mutableFloatStateOf(30f) }
    var rangeTolerance by remember { mutableFloatStateOf(40f) }
    /** Canvas zoom: 1 = fit, up to 6x. Kept as raw MutableFloatState so pinch/pan
     *  reads happen in draw/graphicsLayer phases with zero EditorScreen recomposition. */
    val zoomState = remember { mutableFloatStateOf(1f) }
    val panXState = remember { mutableFloatStateOf(0f) }
    val panYState = remember { mutableFloatStateOf(0f) }
    var selectedTextId by remember { mutableStateOf<Long?>(null) }
    var curvePresets by remember { mutableStateOf<List<com.zyon.flow.edit.CurvePreset>>(emptyList()) }
    var fonts by remember { mutableStateOf<List<com.zyon.flow.edit.FontEntry>>(emptyList()) }
    var recipes by remember { mutableStateOf<List<Recipe>>(emptyList()) }
    var rgbHist by remember { mutableStateOf<RgbHistogram?>(null) }
    /** Thumbnails for the layer cards, keyed by layer id. */
    var layerThumbs by remember { mutableStateOf<Map<Long, Bitmap>>(emptyMap()) }
    /** Small preview of the photo for the base row. */
    var baseThumb by remember { mutableStateOf<Bitmap?>(null) }
    /** The layer whose content is being chosen in the picker dialog. */
    var pickerLayer by remember { mutableStateOf<com.zyon.flow.edit.PhotoLayer?>(null) }
    /** Undo stack over the whole edit state. */
    val history = remember { com.zyon.flow.edit.EditHistory() }
    /** Set while replaying history, so the recorder does not record itself. */
    var replayingHistory by remember { mutableStateOf(false) }
    /** Mirrors of the history flags. Kept as state so the buttons definitely
     *  repaint; reading a plain object inside composition does not subscribe. */
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    /** Fixed before/after view, as opposed to the long-press peek. */
    var compareMode by remember { mutableStateOf(false) }
    /** Export options chosen by the user, remembered for the session. */
    var exportSettings by remember { mutableStateOf(com.zyon.flow.edit.ExportSettings()) }
    var showExport by remember { mutableStateOf(false) }
    /** True while taps on the canvas place a repair patch instead of drawing. */
    var spotMode by remember { mutableStateOf(false) }
    var spotRadius by remember { mutableFloatStateOf(0.045f) }
    /** Cubes referenced by CUBE layers, so the renderer can resolve them. */
    var layerLuts by remember { mutableStateOf<Map<String, com.zyon.flow.edit.Lut>>(emptyMap()) }

    var allEntries by remember { mutableStateOf<List<LutEntry>>(emptyList()) }
    var activeTag by remember { mutableStateOf(CubeTag.ALL) }
    var cubeQuery by remember { mutableStateOf("") }
    var favoriteCubes by remember { mutableStateOf(Prefs.favoriteCubes(context)) }
    val visibleCubes = remember(allEntries, activeTag, cubeQuery, favoriteCubes) {
        CubeCatalog.filter(allEntries, activeTag, cubeQuery, favoriteCubes)
    }
    fun toggleFavoriteCube(key: String) {
        val wasFav = key in favoriteCubes
        favoriteCubes = Prefs.toggleFavoriteCube(context, key)
        toast = context.getString(
            if (wasFav) R.string.cubes_unfavorited else R.string.cubes_favorited,
        )
    }
    var showRecipeDialog by remember { mutableStateOf(false) }
    var recipeNameInput by remember { mutableStateOf("") }
    val thumbs = remember { mutableStateMapOf<String, Bitmap>() }
    val effectThumbs = remember { mutableStateMapOf<String, Bitmap>() }

    fun ensureProjectId(): Long =
        savedProjectId ?: System.currentTimeMillis().also { savedProjectId = it }

    fun ensureLayerMask(layerId: Long): Pair<String, MaskData>? {
        val layer = state.layers.firstOrNull { it.id == layerId } ?: return null
        val maskId = layer.maskId?.takeIf { it.isNotBlank() } ?: "l_${ensureProjectId()}_${layer.id}"
        if (layer.maskId != maskId) {
            state = Layers.update(state, layer.id) { it.copy(maskId = maskId) }
        }
        val existing = layerMasks[layer.id]
        val maskData = existing ?: MaskData().also { fresh ->
            layerMasks = layerMasks + (layer.id to fresh)
        }
        return maskId to maskData
    }

    fun persistLayerMask(maskId: String, maskData: MaskData) {
        val snap = maskData.snapshot()
        scope.launch(Dispatchers.IO) {
            MaskStore.saveById(context, maskId, snap)
        }
    }

    fun clearLayerMask(layerId: Long, showToast: Boolean = false) {
        val layer = state.layers.firstOrNull { it.id == layerId }
        val existingMaskId = layer?.maskId
        layerMasks[layerId]?.clear()
        if (layerId in layerMasks) {
            layerMasks = layerMasks - layerId
        }
        if (layer != null && layer.maskId != null) {
            state = Layers.update(state, layerId) { it.copy(maskId = null) }
        }
        maskVersion++
        existingMaskId?.takeIf { it.isNotBlank() }?.let { mid ->
            scope.launch(Dispatchers.IO) { MaskStore.deleteById(context, mid) }
        }
        if (showToast) {
            toast = context.getString(R.string.v19_layer_mask_cleared)
        }
    }

    fun removeLayerWithMask(layerId: Long) {
        val removed = state.layers.firstOrNull { it.id == layerId }
        state = Layers.remove(state, layerId)
        if (layerId in layerMasks) {
            layerMasks[layerId]?.clear()
            layerMasks = layerMasks - layerId
            maskVersion++
        }
        removed?.maskId?.takeIf { it.isNotBlank() }?.let { mid ->
            scope.launch(Dispatchers.IO) { MaskStore.deleteById(context, mid) }
        }
    }

    fun importDecodedRecipe(rawText: String): Boolean {
        val decoded = RecipeShare.decodeFile(rawText)
        if (decoded == null) {
            toast = context.getString(R.string.v19_recipe_import_failed)
            return false
        }
        val fresh = decoded.copy(id = System.currentTimeMillis())
        val updated = recipes + fresh
        recipes = updated
        RecipeStore.save(context, updated)
        toast = context.getString(R.string.v19_recipe_imported, fresh.name)
        return true
    }

    fun copyRecipeCode(recipe: Recipe) {
        val code = RecipeShare.encodeCompactCode(recipe)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("Flow Recipe", code))
        toast = context.getString(R.string.v19_recipe_code_copied)
    }

    val recipeFileImporter = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (raw != null && importDecodedRecipe(raw)) {
                showImportRecipeDialog = false
            } else if (raw == null) {
                toast = context.getString(R.string.v19_recipe_import_failed)
            }
        }
    }

    val recipeFileExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        val target = pendingExportRecipe
        pendingExportRecipe = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = RecipeShare.encodeFile(target)
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        os.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("no stream")
                }.isSuccess
            }
            toast = if (ok) {
                context.getString(R.string.v19_recipe_exported, target.name)
            } else {
                context.getString(R.string.v19_recipe_export_failed)
            }
        }
    }

    fun launchRecipeFileExport(recipe: Recipe) {
        pendingExportRecipe = recipe
        val safeName = recipe.name
            .trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "flow_recipe" }
        recipeFileExporter.launch("$safeName.flowrecipe")
    }

    val cubePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val res = withContext(Dispatchers.IO) { CubeIO.importFrom(context, uri) }
            res.onSuccess { lut ->
                state = state.copy(
                    customLut = lut,
                    customLutName = CubeIO.displayName(uri),
                    lutKey = null,
                    lutIntensity = 1f,
                    selectedLayerId = null,
                )
                activeLut = lut
                toast = context.getString(R.string.cubes_loaded)
            }.onFailure {
                toast = context.getString(R.string.cubes_import_failed)
            }
        }
    }

    val cubeExporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val snapshot = state
        val baseLut = snapshot.customLut ?: activeLut
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val baked = CubeIO.bakeFullLook(
                        state = snapshot,
                        baseLut = baseLut,
                        lutResolver = { key -> layerLuts[key] ?: LutPack.load(context, key) },
                        size = 17,
                    )
                    val title = snapshot.customLutName
                        ?: snapshot.lutKey
                        ?: "Flow Look"
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        CubeIO.export(baked, java.io.OutputStreamWriter(os), title)
                    } ?: error("no stream")
                }.isSuccess
            }
            toast = context.getString(
                if (ok) R.string.cubes_look_exported else R.string.cubes_export_failed,
            )
        }
    }

    val fontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val name = withContext(Dispatchers.IO) {
                com.zyon.flow.edit.FontStore.import(context, uri)
            }
            if (name != null) {
                fonts = withContext(Dispatchers.IO) { com.zyon.flow.edit.FontStore.list(context) }
                val activeLayer = Layers.selected(state)
                if (activeLayer?.content == LayerContent.TEXT) {
                    state = Layers.update(state, activeLayer.id) { layer ->
                        val t = layer.text ?: TextLayer(id = layer.id, text = "FLOW")
                        layer.copy(text = t.copy(fontFile = name))
                    }
                } else {
                    val sel = selectedTextId
                    state = state.copy(
                        overlays = state.overlays.copy(
                            texts = state.overlays.texts.map {
                                if (sel == null || it.id == sel) it.copy(fontFile = name) else it
                            },
                        ),
                    )
                }
                toast = context.getString(R.string.text_font_added)
            } else {
                toast = context.getString(R.string.text_font_failed)
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val local = PhotoStore.import(context, uri)
                currentUri = local
                val freshState = EditState()
                replayingHistory = true
                state = freshState
                history.reset(freshState)
                canUndo = false
                canRedo = false
                mask.clear()
                layerMasks = emptyMap()
                maskVersion++
                selectedTextId = null
                splitMode = false
                compareMode = false
                brushing = false
                brushErase = false
                spotMode = false
                loupeTouchPos = null
                exifInfo = null
                snapshots = emptyList()
                // Drop cached crop references without manual .recycle() so in-flight
                // render passes and Compose RenderThread never hit a recycled bitmap.
                croppedPreview = null
                rgbHist = null
                renderGate.reset()
                fastStage = null
                fastSrc = null
                lookStageAdj = Adjustments()
                fastStageAdj = Adjustments()
                renderedAdj = Adjustments()
                zoomState.floatValue = 1f
                panXState.floatValue = 0f
                panYState.floatValue = 0f
                thumbs.clear()
                effectThumbs.clear()
                val loadedPreview = ImageOps.load(context, local, previewMax)
                val loadedFast = loadedPreview?.let { buildFastPreview(it) }
                previewSrc = loadedPreview
                fastSrc = loadedFast
                exportSrc = ImageOps.load(context, local, EXPORT_MAX)
            }
        }
    }

    LaunchedEffect(photoUri) {
        renderGate.reset()
        fastStage = null
        fastSrc = null
        zoomState.floatValue = 1f
        panXState.floatValue = 0f
        panYState.floatValue = 0f
        recipes = RecipeStore.load(context)
        fonts = withContext(Dispatchers.IO) { com.zyon.flow.edit.FontStore.list(context) }
        curvePresets = withContext(Dispatchers.IO) {
            com.zyon.flow.edit.CurveLibrary.BuiltIn + com.zyon.flow.edit.CurveLibrary.load(context)
        }
        allEntries = withContext(Dispatchers.IO) { LutPack.entries(context) }
        if (initial != null) {
            val savedMask = withContext(Dispatchers.IO) { MaskStore.load(context, initial.id) }
            if (savedMask != null) {
                mask = savedMask
                maskVersion++
            }
            val loadedLayerMasks = withContext(Dispatchers.IO) {
                val map = HashMap<Long, MaskData>()
                state.layers.forEach { layer ->
                    val mid = layer.maskId?.takeIf { it.isNotBlank() } ?: return@forEach
                    MaskStore.loadById(context, mid)?.let { loaded ->
                        if (!loaded.isEmpty) map[layer.id] = loaded
                    }
                }
                map
            }
            if (loadedLayerMasks.isNotEmpty()) {
                layerMasks = loadedLayerMasks
                maskVersion++
            }
        }
        val uri = photoUri ?: return@LaunchedEffect
        val loadedPreview = ImageOps.load(context, uri, previewMax)
        val loadedFast = loadedPreview?.let { buildFastPreview(it) }
        previewSrc = loadedPreview
        fastSrc = loadedFast
        exportSrc = ImageOps.load(context, uri, EXPORT_MAX)
    }

    // Load EXIF metadata once per photo URI on Dispatchers.IO.
    LaunchedEffect(currentUri) {
        val uri = currentUri
        exifInfo = if (uri == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                ImageOps.readExif(context, uri)
            }
        }
    }

    // Load saved snapshots for the current project id.
    LaunchedEffect(savedProjectId) {
        val pid = savedProjectId
        snapshots = if (pid == null) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                SnapshotStore.list(context, pid.toString())
            }
        }
    }

    // Full-res crop / straighten preview: crops from exportSrc on Dispatchers.Default
    // so cropped previews stay razor-sharp at full previewMax resolution.
    // References are dropped for GC (never manually recycled) to avoid races with
    // fastRequests, in-flight ImageOps.applyLook, and Compose RenderThread.
    LaunchedEffect(exportSrc, previewSrc, state.transform, previewMax) {
        val basePreview = previewSrc
        val full = exportSrc
        if (basePreview == null || full == null || state.transform.isIdentity) {
            croppedPreview = null
            return@LaunchedEffect
        }
        val transformSnapshot = state.transform
        val nextFull = withContext(Dispatchers.Default) {
            ImageOps.cropPreview(full, basePreview, transformSnapshot, previewMax)
        }
        val nextFast = buildFastPreview(nextFull)
        croppedPreview = CroppedPreviewCache(transformSnapshot, nextFull, nextFast)
    }

    // Keep per-layer masks synchronized if Undo/Redo restores a layer carrying a maskId.
    LaunchedEffect(state.layers) {
        val missing = state.layers.filter { !it.maskId.isNullOrBlank() && it.id !in layerMasks }
        if (missing.isEmpty()) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            val map = HashMap<Long, MaskData>(missing.size)
            missing.forEach { layer ->
                val mid = layer.maskId ?: return@forEach
                MaskStore.loadById(context, mid)?.takeIf { !it.isEmpty }?.let { map[layer.id] = it }
            }
            map
        }
        if (loaded.isNotEmpty()) {
            layerMasks = layerMasks + loaded
            maskVersion++
        }
    }

    LaunchedEffect(state.lutKey, state.customLut) {
        val custom = state.customLut
        if (custom != null) {
            activeLut = custom
            return@LaunchedEffect
        }
        val key = state.lutKey
        activeLut = if (key == null) null else withContext(Dispatchers.IO) {
            runCatching { LutPack.load(context, key) }.getOrNull()
        }
    }

    // Build carousel previews from the user's own photo for the visible tag/search results.
    LaunchedEffect(previewSrc, visibleCubes) {
        val base = previewSrc ?: return@LaunchedEffect
        withContext(Dispatchers.Default) {
            if (!thumbs.containsKey("__original")) {
                runCatching { ImageOps.filterThumb(base, null) }.getOrNull()?.let {
                    thumbs["__original"] = it
                }
            }
            visibleCubes.forEach { entry ->
                if (thumbs.containsKey(entry.key)) return@forEach
                val lut = runCatching { LutPack.load(context, entry.key) }.getOrNull()
                runCatching { ImageOps.filterThumb(base, lut) }.getOrNull()?.let {
                    thumbs[entry.key] = it
                }
            }
        }
    }

    val fastRequests = remember { Channel<FastRenderRequest>(Channel.CONFLATED) }
    LaunchedEffect(previewSrc, activeLut, layerLuts) {
        val resolver: (String?, Boolean) -> android.graphics.Typeface? = { name, bold ->
            com.zyon.flow.edit.FontStore.typeface(context, name, bold)
        }
        for (req in fastRequests) {
            if (!renderGate.isFastEligible(req.gen)) continue
            val requested = req.state
            val activeCrop = croppedPreview?.takeIf { !requested.transform.isIdentity && it.transform == requested.transform }
            val fast = activeCrop?.fast ?: fastSrc ?: continue
            val lut = requested.customLut ?: activeLut
            val m = mask
            val lm = activeLayerMasksFor(requested, layerMasks)
            val skipGeo = activeCrop != null
            val out = withContext(Dispatchers.Default) {
                runCatching {
                    ImageOps.applyLook(
                        src = fast,
                        state = requested,
                        lut = lut,
                        mask = m,
                        customTypeface = resolver,
                        lutResolver = { key -> layerLuts[key] },
                        layerMasks = lm,
                        skipGeometry = skipGeo,
                    )
                }.getOrNull()
            }
            if (out != null && renderGate.shouldApplyFast(req.gen)) {
                fastStage = out
                fastStageAdj = requested.adjustments
            }
        }
    }

    // Layers up to and including the highest active adjustment layer run in the
    // expensive pass (so content layers under an effect/cube get graded too).
    // Content layers strictly above all adjustments stay in the cheap finish tail.
    val lastAdjIdx = state.layers.indexOfLast { it.content.isAdjustment && it.isRenderable }
    val expensiveLayers = if (lastAdjIdx >= 0) state.layers.take(lastAdjIdx + 1) else emptyList()

    // Expensive pass: runs with the exact cube and effect intensities so combining a
    // cube with an effect (or adjustments / crop / stacked cubes) always matches the
    // final export pixel-for-pixel. While dragging, fastRequests updates at lower res
    // in real time and the full-resolution frame lands as soon as the finger stops.
    LaunchedEffect(
        previewSrc,
        croppedPreview,
        activeLut,
        layerLuts,
        layerMasks,
        state.lutKey,
        state.lutIntensity,
        state.customLut,
        state.effectId,
        state.effectIntensity,
        state.effectParam,
        state.presetId,
        // Vignette, analog grain and border run in applyFinish so dragging them stays instant.
        state.adjustments.copy(
            vignette = 0f,
            grain = 0f,
            grainSize = 0.5f,
            grainRoughness = 0.5f,
            grainColor = 0f,
            grainShadows = 0.5f,
        ),
        state.transform,
        state.splitShadow,
        state.splitHighlight,
        state.colorGrading,
        state.curves,
        state.useMask,
        state.maskTarget,
        maskVersion,
        state.spots,
        expensiveLayers,
        state.hsl,
    ) {
        val basePreview = previewSrc ?: return@LaunchedEffect
        val snapshot = state
        val activeCrop = croppedPreview?.takeIf { !snapshot.transform.isIdentity && it.transform == snapshot.transform }
        val src = activeCrop?.full ?: basePreview
        val skipGeo = activeCrop != null
        val lut = snapshot.customLut ?: activeLut
        val m = mask
        val lm = activeLayerMasksFor(snapshot, layerMasks)
        val resolver: (String?, Boolean) -> android.graphics.Typeface? = { name, bold ->
            com.zyon.flow.edit.FontStore.typeface(context, name, bold)
        }
        val gen = renderGate.nextGeneration()

        if (snapshot.isPristine) {
            val full = withContext(Dispatchers.Default) {
                ImageOps.applyLook(
                    src = src,
                    state = snapshot,
                    lut = lut,
                    mask = m,
                    customTypeface = resolver,
                    lutResolver = { key -> layerLuts[key] },
                    layerMasks = lm,
                    skipGeometry = skipGeo,
                )
            }
            if (renderGate.markFullSettled(gen)) {
                lookStage = full
                lookStageAdj = snapshot.adjustments
                fastStage = null
            }
            return@LaunchedEffect
        }

        fastRequests.trySend(FastRenderRequest(gen, snapshot))

        delay(200)
        val full = withContext(Dispatchers.Default) {
            ImageOps.applyLook(
                src = src,
                state = snapshot,
                lut = lut,
                mask = m,
                customTypeface = resolver,
                lutResolver = { key -> layerLuts[key] },
                layerMasks = lm,
                skipGeometry = skipGeo,
            )
        }
        if (renderGate.markFullSettled(gen)) {
            lookStage = full
            lookStageAdj = snapshot.adjustments
            fastStage = null
        }
    }

    // Cheap tail (vignette, grain, overlays, border/EXIF frame), driven by a conflated channel
    // so dragging those controls never cancels in-flight renders.
    val finishRequests = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(Unit) {
        val resolver: (String?, Boolean) -> android.graphics.Typeface? = { name, bold ->
            com.zyon.flow.edit.FontStore.typeface(context, name, bold)
        }
        for (tick in finishRequests) {
            val usedFast = fastStage != null
            val look = fastStage ?: lookStage ?: continue
            val baseLookAdj = if (usedFast) fastStageAdj else lookStageAdj
            val snapshot = state
            val currentExif = exifInfo
            val currentLayerMasks = activeLayerMasksFor(snapshot, layerMasks)
            val result = withContext(Dispatchers.Default) {
                ImageOps.applyFinish(
                    src = look,
                    state = snapshot,
                    customTypeface = resolver,
                    exifInfo = currentExif,
                    layerMasks = currentLayerMasks,
                )
            }
            rendered = result
            renderedAdj = baseLookAdj.copy(
                vignette = snapshot.adjustments.vignette,
                grain = snapshot.adjustments.grain,
                grainSize = snapshot.adjustments.grainSize,
                grainRoughness = snapshot.adjustments.grainRoughness,
                grainColor = snapshot.adjustments.grainColor,
                grainShadows = snapshot.adjustments.grainShadows,
            )
        }
    }

    LaunchedEffect(
        lookStage,
        fastStage,
        state.adjustments.vignette,
        state.adjustments.grain,
        state.adjustments.grainSize,
        state.adjustments.grainRoughness,
        state.adjustments.grainColor,
        state.adjustments.grainShadows,
        state.overlays,
        state.layers,
        state.border,
        exifInfo,
        layerMasks,
        maskVersion,
    ) {
        finishRequests.trySend(Unit)
    }

    // Layer thumbnails. One small bitmap per card, rebuilt when the stack or the
    // content inside it changes.
    LaunchedEffect(state.layers, previewSrc) {
        val photo = previewSrc
        val snapshot = state.layers
        val built = withContext(Dispatchers.Default) {
            val map = HashMap<Long, Bitmap>()
            snapshot.forEach { layer ->
                runCatching {
                    com.zyon.flow.edit.LayerThumbs.render(layer, photo, 192)
                }.getOrNull()?.let { map[layer.id] = it }
            }
            map
        }
        val base = withContext(Dispatchers.Default) {
            runCatching { com.zyon.flow.edit.LayerThumbs.photo(photo, 192) }.getOrNull()
        }
        // Deliberately not recycled: Compose may still be drawing the previous
        // set for a frame, and recycling it crashes the canvas.
        layerThumbs = built
        if (base != null) baseThumb = base


    }

    // Cubes used by layer entries, loaded once per key.
    LaunchedEffect(state.layers) {
        val keys = state.layers.mapNotNull { it.lutKey }.toSet() - layerLuts.keys
        if (keys.isEmpty()) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            keys.mapNotNull { key ->
                val l = runCatching { LutPack.load(context, key) }.getOrNull()
                if (l == null) null else key to l
            }.toMap()
        }
        if (loaded.isNotEmpty()) layerLuts = layerLuts + loaded
    }

    // Rebuild the active mask (selected layer mask or base mask) whenever a
    // gradient/range shape control is explicitly adjusted.
    LaunchedEffect(shapeApplyVersion, previewSrc) {
        if (shapeApplyVersion == 0) return@LaunchedEffect
        if (state.maskShape == MaskShape.BRUSH) return@LaunchedEffect
        val src = previewSrc ?: return@LaunchedEffect
        val selId = state.selectedLayerId
        val targetEntry = if (selId != null) ensureLayerMask(selId) else null
        val targetMask = targetEntry?.second ?: mask
        val shape = state.maskShape
        val geom = state.maskGeometry
        val add = state.maskAdditive
        val lo = rangeMin
        val hi = rangeMax
        val hue = rangeHue
        val tol = rangeTolerance
        withContext(Dispatchers.Default) {
            when (shape) {
                MaskShape.LINEAR -> MaskShapes.fillLinear(targetMask, geom, add)
                MaskShape.RADIAL -> MaskShapes.fillRadial(targetMask, geom, add)
                MaskShape.LUMA -> MaskShapes.fillLumaRange(targetMask, src, lo, hi)
                MaskShape.COLOUR -> MaskShapes.fillColourRange(targetMask, src, hue, tol)
                else -> {}
            }
        }
        if (targetEntry != null) {
            persistLayerMask(targetEntry.first, targetEntry.second)
        }
        maskVersion++
    }

    // Effect tiles: each one is the user's photo with that effect at full strength.
    LaunchedEffect(previewSrc) {
        val base = previewSrc ?: return@LaunchedEffect
        withContext(Dispatchers.Default) {
            val small = ImageOps.filterThumb(base, null)
            Effects.All.forEach { e ->
                if (effectThumbs.containsKey(e.id)) return@forEach
                val bmp = if (e.id == "none") small else runCatching {
                    Effects.preview(small, e, e.paramDefault)
                }.getOrDefault(small)
                effectThumbs[e.id] = bmp
            }
        }
    }

    LaunchedEffect(rendered) {
        val src = rendered ?: return@LaunchedEffect
        rgbHist = withContext(Dispatchers.Default) {
            runCatching {
                val small = ImageOps.sampleForHistogram(src, 220)
                val px = IntArray(small.width * small.height)
                small.getPixels(px, 0, small.width, 0, 0, small.width, small.height)
                if (small !== src) small.recycle()
                rgbHistogramOf(px)
            }.getOrNull()
        }
    }

    // Keep selectedTextId synced when entering Text mode without mutating state during composition.
    LaunchedEffect(mode, state.overlays.texts) {
        if (mode == 5) {
            val current = selectedTextId
            if (current == null || state.overlays.texts.none { it.id == current }) {
                selectedTextId = state.overlays.texts.firstOrNull()?.id
            }
        }
    }

    // Seed history once the editor opens.
    LaunchedEffect(Unit) {
        history.reset(state)
        canUndo = history.canUndo
        canRedo = history.canRedo
    }

    // Record each distinct state. Coalescing inside EditHistory turns a slider
    // drag into a single undo step, which is what people expect.
    LaunchedEffect(state) {
        if (replayingHistory) {
            replayingHistory = false
            return@LaunchedEffect
        }
        history.push(state)
        canUndo = history.canUndo
        canRedo = history.canRedo
    }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(1900)
            toast = null
        }
    }


    // Content picker. A layer is created empty on purpose, so this is where the
    // user says what it should hold. Without it, adding a layer did nothing.
    pickerLayer?.let { target ->
        LayerContentPicker(
            layer = target,
            onPick = { content ->
                state = com.zyon.flow.edit.Layers.applyContent(state, target.id, content)
                pickerLayer = null
                if (content == com.zyon.flow.edit.LayerContent.TEXT) {
                    selectedTextId = target.id
                }
                mode = when (content) {
                    com.zyon.flow.edit.LayerContent.CUBE -> 0
                    com.zyon.flow.edit.LayerContent.EFFECT -> 1
                    com.zyon.flow.edit.LayerContent.COLOUR -> 2
                    com.zyon.flow.edit.LayerContent.TEXT -> 5
                    com.zyon.flow.edit.LayerContent.STICKER -> 6
                    com.zyon.flow.edit.LayerContent.EMPTY -> 7
                }
            },
            onDismiss = { pickerLayer = null },
            backdrop = rendered,
        )
    }


    fun exportAndSave(share: Boolean, label: String) {
        val src = exportSrc ?: return
        saving = true
        renderStage = RenderStage.PREPARING
        renderProgress = 0.12f
        val snapshot = state
        val baseLut = snapshot.customLut ?: activeLut
        val maskCopy = if (snapshot.useMask && mask.hasContent()) mask.snapshot() else null
        val layerMasksCopy = activeLayerMasksFor(snapshot, layerMasks).mapValues { it.value.snapshot() }
        val currentExif = exifInfo
        val sourceUri = currentUri
        scope.launch {
            renderStage = RenderStage.RENDERING
            renderProgress = 0.45f
            val out = withContext(Dispatchers.Default) {
                ImageOps.render(
                    src, snapshot, baseLut, maskCopy,
                    customTypeface = { name, bold ->
                        com.zyon.flow.edit.FontStore.typeface(context, name, bold)
                    },
                    lutResolver = { key ->
                        layerLuts[key] ?: runCatching { LutPack.load(context, key) }.getOrNull()
                    },
                    exifInfo = currentExif,
                    layerMasks = layerMasksCopy,
                )
            }
            renderStage = RenderStage.WRITING
            renderProgress = 0.82f
            val savedUri = try {
                ImageOps.exportUri(
                    context = context,
                    bitmap = out,
                    settings = exportSettings,
                    sourceUri = sourceUri,
                    stripExif = exportSettings.stripExif,
                )
            } finally {
                if (out !== src) out.recycle()
            }
            renderProgress = 1f
            sourceUri?.let { uri ->
                val id = savedProjectId ?: System.currentTimeMillis().also { savedProjectId = it }
                ProjectStore.upsert(context, Project.from(uri, snapshot, id))
                MaskStore.save(context, id, mask)
                withContext(Dispatchers.IO) {
                    snapshot.layers.forEach { layer ->
                        val mid = layer.maskId?.takeIf { it.isNotBlank() } ?: return@forEach
                        val lm = layerMasksCopy[layer.id] ?: return@forEach
                        MaskStore.saveById(context, mid, lm)
                    }
                }
            }
            saving = false
            renderProgress = null
            onSaved()
            if (share) {
                if (savedUri != null) {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = exportSettings.format.mime
                        putExtra(android.content.Intent.EXTRA_STREAM, savedUri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching {
                        context.startActivity(android.content.Intent.createChooser(send, null))
                    }
                } else {
                    toast = context.getString(R.string.toast_save_failed)
                }
            } else {
                toast = if (savedUri != null) label else context.getString(R.string.toast_save_failed)
            }
        }
    }

    fun commit(label: String) = exportAndSave(share = false, label = label)

    /** Render, save, then hand the file to the system share sheet. */
    fun commitShare() = exportAndSave(share = true, label = "")

    if (showRecipeDialog) {
        SaveRecipeDialog(
            name = recipeNameInput,
            onNameChange = { recipeNameInput = it },
            onSave = {
                val finalName = recipeNameInput.trim().ifBlank {
                    Recipe.defaultName(state, recipes.size)
                }
                val updated = recipes + Recipe.from(finalName, state)
                recipes = updated
                RecipeStore.save(context, updated)
                showRecipeDialog = false
                toast = context.getString(R.string.recipe_saved_toast, finalName)
            },
            onDismiss = { showRecipeDialog = false },
            backdrop = rendered,
        )
    }

    if (showExport) {
        ExportSheet(
            settings = exportSettings,
            sourceWidth = exportSrc?.width ?: 0,
            sourceHeight = exportSrc?.height ?: 0,
            preview = rendered,
            onChange = { exportSettings = it },
            onExport = {
                showExport = false
                commit(context.getString(R.string.toast_saved))
            },
            onDismiss = { showExport = false },
            backdrop = rendered,
        )
    }

    if (showSnapshotsSheet) {
        SnapshotsSheetDialog(
            snapshots = snapshots,
            defaultName = stringResource(R.string.v19_snapshot_default_name, snapshots.size + 1),
            onSave = { name ->
                val pid = ensureProjectId().toString()
                val snapshotState = state
                scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                        SnapshotStore.save(context, pid, name, snapshotState)
                    }
                    snapshots = withContext(Dispatchers.IO) {
                        SnapshotStore.list(context, pid)
                    }
                    toast = context.getString(R.string.v19_snapshot_saved, saved.name)
                }
            },
            onRestore = { snap ->
                // Restore through normal state assignment so EditHistory records it (undoable).
                state = snap.state
                showSnapshotsSheet = false
                toast = context.getString(R.string.v19_snapshot_restored, snap.name)
                val restoredMaskIds = snap.state.layers
                    .mapNotNull { layer -> layer.maskId?.takeIf { it.isNotBlank() }?.let { layer.id to it } }
                    .toMap()
                // Prune any stale layer masks not referenced by the restored snapshot.
                layerMasks = layerMasks.filterKeys { it in restoredMaskIds }
                maskVersion++
                if (restoredMaskIds.isNotEmpty()) {
                    scope.launch {
                        val loaded = withContext(Dispatchers.IO) {
                            val map = HashMap<Long, MaskData>(restoredMaskIds.size)
                            restoredMaskIds.forEach { (layerId, mid) ->
                                MaskStore.loadById(context, mid)?.takeIf { !it.isEmpty }?.let { map[layerId] = it }
                            }
                            map
                        }
                        layerMasks = loaded
                        maskVersion++
                    }
                }
            },
            onRename = { snap, newName ->
                val pid = savedProjectId?.toString() ?: return@SnapshotsSheetDialog
                scope.launch {
                    val updated = withContext(Dispatchers.IO) {
                        SnapshotStore.rename(context, pid, snap.id, newName)
                    }
                    snapshots = updated
                    toast = context.getString(R.string.v19_snapshot_renamed, newName.trim())
                }
            },
            onDelete = { snap ->
                val pid = savedProjectId?.toString() ?: return@SnapshotsSheetDialog
                scope.launch {
                    val updated = withContext(Dispatchers.IO) {
                        SnapshotStore.delete(context, pid, snap.id)
                    }
                    snapshots = updated
                    toast = context.getString(R.string.v19_snapshot_deleted)
                }
            },
            onDismiss = { showSnapshotsSheet = false },
            backdrop = rendered,
        )
    }

    if (showLutCompare && previewSrc != null && allEntries.isNotEmpty()) {
        val editingCubeLayer = Layers.selected(state)?.takeIf { it.content == LayerContent.CUBE }
        val activeCompareKey = if (editingCubeLayer != null) editingCubeLayer.lutKey else state.lutKey
        val comparePool = if (visibleCubes.size >= 4) visibleCubes else allEntries
        LutCompareSheet(
            basePreview = previewSrc!!,
            cubes = comparePool,
            activeCubeKey = activeCompareKey,
            favouriteKeys = favoriteCubes,
            onSelect = { entry ->
                val label = CubeCatalog.fullLabel(entry)
                if (editingCubeLayer != null) {
                    state = Layers.update(state, editingCubeLayer.id) {
                        it.copy(lutKey = entry.key, lutName = label)
                    }
                } else {
                    state = state.copy(
                        lutKey = entry.key,
                        presetId = "original",
                        customLut = null,
                        customLutName = null,
                    )
                }
                showLutCompare = false
                toast = label
            },
            onDismiss = { showLutCompare = false },
        )
    }

    if (showImportRecipeDialog) {
        ImportRecipeDialog(
            onPickFile = {
                recipeFileImporter.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onImportCode = { raw ->
                if (importDecodedRecipe(raw)) {
                    showImportRecipeDialog = false
                }
            },
            onDismiss = { showImportRecipeDialog = false },
            backdrop = rendered,
        )
    }

    shareRecipeTarget?.let { recipe ->
        ShareRecipeDialog(
            recipe = recipe,
            onExportFile = {
                shareRecipeTarget = null
                launchRecipeFileExport(recipe)
            },
            onCopyCode = {
                shareRecipeTarget = null
                copyRecipeCode(recipe)
            },
            onShowQr = {
                shareRecipeTarget = null
                qrRecipeTarget = recipe
            },
            onDismiss = { shareRecipeTarget = null },
            backdrop = rendered,
        )
    }

    qrRecipeTarget?.let { recipe ->
        RecipeQrDialog(
            recipe = recipe,
            onExportFile = {
                qrRecipeTarget = null
                launchRecipeFileExport(recipe)
            },
            onCopyCode = {
                copyRecipeCode(recipe)
            },
            onDismiss = { qrRecipeTarget = null },
            backdrop = rendered,
        )
    }

    var lastToast by remember { mutableStateOf("") }
    LaunchedEffect(toast) {
        if (toast != null) lastToast = toast!!
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LiquidGlassScope(
            modifier = Modifier.fillMaxSize(),
            appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                DarkroomAmbientBackdrop(intensity = 0.85f)

                val topLeftGlassGroup = rememberLiquidGlassGroup(mergeRadius = 10.dp)
                val topRightGlassGroup = rememberLiquidGlassGroup(mergeRadius = 10.dp)
                val bottomGlassGroup = rememberLiquidGlassGroup(mergeRadius = 14.dp)

                Column(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // ---- full-bleed photo canvas (extends behind floating top glass chrome,
                    //      and full-bleed behind floating bottom dock when tool tray collapses) ----
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val shown = if (holdingOriginal || compareMode) previewSrc else rendered
                        if (shown == null) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                                    .navigationBarsPadding(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.no_photo),
                                    color = FlowTextDim,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.height(18.dp))
                                LiquidGlassPill(
                                    onClick = {
                                        picker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    },
                                    active = true,
                                    height = 46.dp,
                                    tint = FlowLiquidGlassDefaults.PrimaryActionTint,
                                    appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
                                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.home_import),
                                        color = FlowCream,
                                        style = MaterialTheme.typography.labelMedium,
                                        letterSpacing = 1.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { canvasSize = it },
                ) {
                    // Base layer: the edited frame, zoomable by pinch.
                    // Lambda graphicsLayer + cached ImageBitmap: zero recompositions during pinch/pan.
                    // On Android 13+, AGSL GPU RenderEffect applies instant live adjustment deltas
                    // at 60-120fps until the settled CPU render lands and resets delta to zero.
                    val shownBitmap = remember(shown) { shown.asImageBitmap() }
                    val gpuDelta = if (GpuPreviewShader.isSupported &&
                        !holdingOriginal &&
                        !compareMode &&
                        state.selectedLayerId == null &&
                        !(state.useMask && state.maskTarget != com.zyon.flow.edit.MaskTarget.EFFECT && mask.hasContent())
                    ) {
                        GpuPreviewParams.delta(state.adjustments, renderedAdj)
                    } else {
                        null
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = shownBitmap,
                            contentDescription = "Edited photo",
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val z = zoomState.floatValue
                                    scaleX = z
                                    scaleY = z
                                    translationX = panXState.floatValue
                                    translationY = panYState.floatValue
                                    renderEffect = if (gpuDelta != null && gpuDelta.hasDelta && size.width > 1f && size.height > 1f) {
                                        GpuPreviewShader.createRenderEffect(gpuDelta, size.width, size.height)
                                    } else {
                                        null
                                    }
                                },
                        )
                    }

                    // Split compare: the original clipped to the left of the handle.
                    if (splitMode && previewSrc != null) {
                        val splitBitmap = remember(previewSrc) { previewSrc!!.asImageBitmap() }
                        Image(
                            bitmap = splitBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    clipRect(right = size.width * splitFraction) {
                                        this@drawWithContent.drawContent()
                                    }
                                },
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithContent {
                                    val x = size.width * splitFraction
                                    drawLine(
                                        color = FlowCream,
                                        start = Offset(x, 0f),
                                        end = Offset(x, size.height),
                                        strokeWidth = 2.5f,
                                    )
                                    drawCircle(
                                        color = FlowCream,
                                        radius = 15f,
                                        center = Offset(x, size.height / 2f),
                                    )
                                },
                        )
                    }

                    // Brush overlay (shows selected layer's mask when editing a layer mask, else base mask).
                    val activeBrushMask = state.selectedLayerId?.let { selId ->
                        activeLayerMasksFor(state, layerMasks)[selId]
                    } ?: if (state.selectedLayerId == null) mask else null
                    if (brushing && activeBrushMask != null && activeBrushMask.hasContent()) {
                        val ovBitmap = remember(maskVersion, state.selectedLayerId) {
                            maskOverlayBitmap(activeBrushMask).asImageBitmap()
                        }
                        Image(
                            bitmap = ovBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.Medium,
                            alpha = 0.55f,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    // Movable overlay markers, only while editing text or stickers.
                    val activeFrame = rendered ?: previewSrc
                    if ((mode == 5 || mode == 6) && activeFrame != null) {
                        OverlayHandles(
                            overlays = state.overlays,
                            layers = state.layers,
                            selectedTextId = selectedTextId,
                            selectedLayerId = state.selectedLayerId,
                            canvasSize = canvasSize,
                            bitmap = activeFrame,
                            zoomState = zoomState,
                            panXState = panXState,
                            panYState = panYState,
                        )
                    }

                    val latestState by rememberUpdatedState(state)
                    val latestFrame by rememberUpdatedState(activeFrame)
                    val latestBrushRadius by rememberUpdatedState(brushRadius)
                    val latestBrushErase by rememberUpdatedState(brushErase)
                    val latestSpotRadius by rememberUpdatedState(spotRadius)
                    var draggingCanvasTool by remember { mutableStateOf(false) }

                    // Touch layer. On a single node, Compose delivers the Main pass
                    // innermost-first (last pointerInput first), so detectTransformGestures
                    // sits BEFORE the tool pointerInput: tool handlers consume first, and
                    // unconsumed gestures fall through to pinch/pan.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            // Release hold-to-compare as soon as every finger lifts,
                            // without consuming events so pinch-to-zoom stays untouched.
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val ev = awaitPointerEvent(PointerEventPass.Final)
                                        if (holdingOriginal && ev.changes.none { it.pressed }) {
                                            holdingOriginal = false
                                        }
                                    }
                                }
                            }
                            // Pinch and pan (outer to the tool handler below so tool
                            // drags receive and consume the Main pass first).
                            .pointerInput(Unit) {
                                detectTransformGestures(
                                    onGesture = { _, pan, gestureZoom, _ ->
                                        if (splitMode || brushing || draggingCanvasTool) return@detectTransformGestures
                                        val next = (zoomState.floatValue * gestureZoom).coerceIn(1f, 6f)
                                        if (next <= 1.02f) {
                                            zoomState.floatValue = 1f
                                            panXState.floatValue = 0f
                                            panYState.floatValue = 0f
                                        } else {
                                            zoomState.floatValue = next
                                            panXState.floatValue += pan.x
                                            panYState.floatValue += pan.y
                                        }
                                    },
                                )
                            }
                            .pointerInput(brushing, spotMode, canvasSize, splitMode, mode) {
                                when {
                                    splitMode -> {
                                        // Dragging anywhere moves the divider immediately on touch.
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            down.consume()
                                            draggingCanvasTool = true
                                            try {
                                                if (canvasSize.width > 0) {
                                                    splitFraction = (down.position.x / canvasSize.width).coerceIn(0f, 1f)
                                                }
                                                drag(down.id) { change ->
                                                    change.consume()
                                                    if (canvasSize.width > 0) {
                                                        splitFraction =
                                                            (change.position.x / canvasSize.width).coerceIn(0f, 1f)
                                                    }
                                                }
                                            } finally {
                                                draggingCanvasTool = false
                                            }
                                        }
                                    }

                                    brushing -> {
                                        var last: Offset? = null
                                        var activeLayerTarget: Pair<String, MaskData>? = null
                                        try {
                                            detectDragGestures(
                                                onDragStart = { off ->
                                                    draggingCanvasTool = true
                                                    loupeTouchPos = off
                                                    val selId = latestState.selectedLayerId
                                                    activeLayerTarget = if (selId != null) ensureLayerMask(selId) else null
                                                    val targetMask = activeLayerTarget?.second ?: mask
                                                    val n = deviceToImage(off, canvasSize, latestFrame, zoomState.floatValue, panXState.floatValue, panYState.floatValue)
                                                    if (n != null) {
                                                        targetMask.paint(n.x, n.y, latestBrushRadius, erase = latestBrushErase)
                                                        maskVersion++
                                                        last = off
                                                    }
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    loupeTouchPos = change.position
                                                    val targetMask = activeLayerTarget?.second ?: mask
                                                    val n = deviceToImage(change.position, canvasSize, latestFrame, zoomState.floatValue, panXState.floatValue, panYState.floatValue)
                                                    val prev = last?.let { deviceToImage(it, canvasSize, latestFrame, zoomState.floatValue, panXState.floatValue, panYState.floatValue) }
                                                    if (n != null) {
                                                        if (prev != null) {
                                                            targetMask.stroke(prev.x, prev.y, n.x, n.y, latestBrushRadius, erase = latestBrushErase)
                                                        } else {
                                                            targetMask.paint(n.x, n.y, latestBrushRadius, erase = latestBrushErase)
                                                        }
                                                        maskVersion++
                                                        last = change.position
                                                    }
                                                },
                                                onDragEnd = {
                                                    activeLayerTarget?.let { (mid, mData) ->
                                                        persistLayerMask(mid, mData)
                                                    }
                                                    activeLayerTarget = null
                                                    last = null
                                                    loupeTouchPos = null
                                                    draggingCanvasTool = false
                                                },
                                                onDragCancel = {
                                                    activeLayerTarget?.let { (mid, mData) ->
                                                        persistLayerMask(mid, mData)
                                                    }
                                                    activeLayerTarget = null
                                                    last = null
                                                    loupeTouchPos = null
                                                    draggingCanvasTool = false
                                                },
                                            )
                                        } finally {
                                            loupeTouchPos = null
                                            draggingCanvasTool = false
                                        }
                                    }

                                    mode == 5 || mode == 6 -> {
                                        // Drag text / stickers (both base overlays AND TEXT/STICKER layers) directly on the frame.
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val n = deviceToImage(down.position, canvasSize, latestFrame, zoomState.floatValue, panXState.floatValue, panYState.floatValue)
                                                ?: return@awaitEachGesture
                                            val st = latestState
                                            val hit = hitTestAllOverlays(st.overlays, st.layers, st.selectedLayerId, n.x, n.y)
                                                ?: return@awaitEachGesture
                                            down.consume()
                                            draggingCanvasTool = true
                                            try {
                                                when (hit) {
                                                    is OverlayDragTarget.BaseText -> {
                                                        selectedTextId = hit.id
                                                        if (st.selectedLayerId != null) {
                                                            state = st.copy(selectedLayerId = null)
                                                        }
                                                    }
                                                    is OverlayDragTarget.BaseSticker -> {
                                                        if (st.selectedLayerId != null) {
                                                            state = st.copy(selectedLayerId = null)
                                                        }
                                                    }
                                                    is OverlayDragTarget.LayerText -> {
                                                        if (st.selectedLayerId != hit.layerId) {
                                                            state = st.copy(selectedLayerId = hit.layerId)
                                                        }
                                                    }
                                                    is OverlayDragTarget.LayerSticker -> {
                                                        if (st.selectedLayerId != hit.layerId) {
                                                            state = st.copy(selectedLayerId = hit.layerId)
                                                        }
                                                    }
                                                }
                                                drag(down.id) { change ->
                                                    change.consume()
                                                    val pos = deviceToImage(change.position, canvasSize, latestFrame, zoomState.floatValue, panXState.floatValue, panYState.floatValue)
                                                        ?: return@drag
                                                    val cur = latestState
                                                    when (hit) {
                                                        is OverlayDragTarget.BaseText -> {
                                                            state = cur.copy(
                                                                overlays = cur.overlays.copy(
                                                                    texts = cur.overlays.texts.map {
                                                                        if (it.id == hit.id) it.copy(x = pos.x, y = pos.y) else it
                                                                    },
                                                                ),
                                                            )
                                                        }
                                                        is OverlayDragTarget.BaseSticker -> {
                                                            state = cur.copy(
                                                                overlays = cur.overlays.copy(
                                                                    stickers = cur.overlays.stickers.map {
                                                                        if (it.id == hit.id) it.copy(x = pos.x, y = pos.y) else it
                                                                    },
                                                                ),
                                                            )
                                                        }
                                                        is OverlayDragTarget.LayerText -> {
                                                            state = Layers.update(cur, hit.layerId) { layer ->
                                                                val t = layer.text ?: return@update layer
                                                                layer.copy(text = t.copy(x = pos.x, y = pos.y))
                                                            }
                                                        }
                                                        is OverlayDragTarget.LayerSticker -> {
                                                            state = Layers.update(cur, hit.layerId) { layer ->
                                                                val s = layer.sticker ?: return@update layer
                                                                layer.copy(sticker = s.copy(x = pos.x, y = pos.y))
                                                            }
                                                        }
                                                    }
                                                }
                                            } finally {
                                                draggingCanvasTool = false
                                            }
                                        }
                                    }

                                    spotMode -> {
                                        // Press/drag to aim with the magnifying loupe; lifting the finger
                                        // places the repair patch accurately through ContentScale.Fit.
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            down.consume()
                                            draggingCanvasTool = true
                                            var lastPos = down.position
                                            loupeTouchPos = lastPos
                                            var completed = false
                                            try {
                                                completed = drag(down.id) { change ->
                                                    change.consume()
                                                    lastPos = change.position
                                                    loupeTouchPos = change.position
                                                }
                                            } finally {
                                                loupeTouchPos = null
                                                draggingCanvasTool = false
                                            }
                                            if (completed) {
                                                val n = deviceToImage(lastPos, canvasSize, latestFrame, zoomState.floatValue, panXState.floatValue, panYState.floatValue)
                                                    ?: return@awaitEachGesture
                                                val st = latestState
                                                state = st.copy(
                                                    spots = st.spots + com.zyon.flow.edit.SpotRemoval.newSpot(
                                                        x = n.x,
                                                        y = n.y,
                                                        radius = latestSpotRadius,
                                                    ),
                                                )
                                            }
                                        }
                                    }

                                    else -> {
                                        // Long press compares with the original.
                                        // It is a long press rather than a plain
                                        // press so it does not fight the double
                                        // tap that drives zoom.
                                        // Long press shows the original. No onPress
                                        // here: awaitRelease() held the first
                                        // pointer, which is what stopped pinch from
                                        // ever seeing two fingers.
                                        detectTapGestures(
                                            onLongPress = {
                                                holdingOriginal = true
                                            },
                                            onDoubleTap = {
                                                if (zoomState.floatValue > 1.05f) {
                                                    zoomState.floatValue = 1f
                                                    panXState.floatValue = 0f
                                                    panYState.floatValue = 0f
                                                } else {
                                                    zoomState.floatValue = 2.5f
                                                }
                                            },
                                            onTap = {
                                                holdingOriginal = false
                                            },
                                        )
                                    }
                                }
                            },
                    )

                    // Magnifying loupe overlay while painting a mask or aiming spot removal.
                    val loupePos = loupeTouchPos
                    if ((brushing || spotMode) && loupePos != null && activeFrame != null) {
                        val loupeImage = remember(activeFrame) { activeFrame.asImageBitmap() }
                        val imageRect = computeImageRect(
                            canvasSize = canvasSize,
                            bitmap = activeFrame,
                            zoom = zoomState.floatValue,
                            panX = panXState.floatValue,
                            panY = panYState.floatValue,
                        )
                        val radiusPx = (if (brushing) brushRadius else spotRadius) *
                            minOf(imageRect.width, imageRect.height)
                        PaintLoupe(
                            bitmap = loupeImage,
                            touchPos = loupePos,
                            canvasSize = canvasSize,
                            imageRect = imageRect,
                            brushRadiusPx = radiusPx,
                            isErase = brushing && brushErase,
                            visible = true,
                            modifier = Modifier
                                .statusBarsPadding()
                                .padding(top = 46.dp),
                        )
                    }
                }
            }
                        // Floating canvas badges (positioned cleanly below the floating top Liquid Glass bar)
                        val bottomBadgeClearance by animateDpAsState(
                            targetValue = if (trayExpanded) 12.dp else 82.dp,
                            animationSpec = LiquidMotion.indicatorSpec(),
                            label = "canvasBottomBadgePad",
                        )

                        // Revert-all pill (appears smoothly only when edits exist)
                        androidx.compose.animation.AnimatedVisibility(
                            visible = previewSrc != null && !state.isPristine,
                            enter = fadeIn(tween(LiquidMotion.FastFadeDurationMs)) +
                                scaleIn(LiquidMotion.expandSpec(), initialScale = 0.85f),
                            exit = fadeOut(tween(LiquidMotion.FastFadeDurationMs)) +
                                scaleOut(LiquidMotion.collapseSpec(), targetScale = 0.85f),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .statusBarsPadding()
                                .padding(top = 60.dp, start = 14.dp),
                        ) {
                            LiquidGlassIconButton(
                                onClick = {
                                    state.layers.forEach { layer ->
                                        layer.maskId?.takeIf { it.isNotBlank() }?.let { mid ->
                                            scope.launch(Dispatchers.IO) { MaskStore.deleteById(context, mid) }
                                        }
                                    }
                                    state = EditState()
                                    mask.clear()
                                    layerMasks = emptyMap()
                                    maskVersion++
                                    selectedTextId = null
                                    splitMode = false
                                    compareMode = false
                                    brushing = false
                                    brushErase = false
                                    spotMode = false
                                    loupeTouchPos = null
                                    toast = null
                                },
                                size = 34.dp,
                                tint = FlowLiquidGlassDefaults.ControlTint,
                                appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
                            ) {
                                Text(
                                    text = "↺",
                                    color = FlowText,
                                    fontSize = 15.sp,
                                )
                            }
                        }

                        // Concise floating pill banner while painting a per-layer mask
                        val activeMaskLayer = Layers.selected(state)
                        androidx.compose.animation.AnimatedVisibility(
                            visible = previewSrc != null && brushing && activeMaskLayer != null && !holdingOriginal,
                            enter = fadeIn(tween(LiquidMotion.FastFadeDurationMs)) +
                                scaleIn(LiquidMotion.expandSpec(), initialScale = 0.88f),
                            exit = fadeOut(tween(LiquidMotion.FastFadeDurationMs)) +
                                scaleOut(LiquidMotion.collapseSpec(), targetScale = 0.88f),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = 60.dp),
                        ) {
                            if (activeMaskLayer != null) {
                                LiquidGlassPill(
                                    onClick = { brushing = false },
                                    active = true,
                                    height = 32.dp,
                                    tint = FlowLiquidGlassDefaults.ActiveControlTint,
                                    appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.v19_layer_mask_banner, activeMaskLayer.displayName),
                                        color = FlowCream,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 9.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.v19_layer_mask_done),
                                        color = FlowText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        // Zoom Liquid Glass control pill isolated in its own scope so pinch-to-zoom
                        // never recomposes the rest of EditorScreen.
                        if (previewSrc != null) {
                            ZoomGlassPill(
                                zoomState = zoomState,
                                onCycleZoom = {
                                    val z = zoomState.floatValue
                                    val next = when {
                                        z < 1.4f -> 2.5f
                                        z < 2.9f -> 4f
                                        else -> 1f
                                    }
                                    zoomState.floatValue = next
                                    if (next <= 1.02f) {
                                        panXState.floatValue = 0f
                                        panYState.floatValue = 0f
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .statusBarsPadding()
                                    .padding(top = 60.dp, end = 14.dp),
                            )
                        }

                        // Fixed before/after badge
                        androidx.compose.animation.AnimatedVisibility(
                            visible = compareMode && previewSrc != null,
                            enter = fadeIn(tween(LiquidMotion.FastFadeDurationMs)) +
                                scaleIn(LiquidMotion.expandSpec(), initialScale = 0.88f),
                            exit = fadeOut(tween(LiquidMotion.FastFadeDurationMs)) +
                                scaleOut(LiquidMotion.collapseSpec(), targetScale = 0.88f),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .then(if (!trayExpanded) Modifier.navigationBarsPadding() else Modifier)
                                .padding(bottom = bottomBadgeClearance),
                        ) {
                            LiquidGlassPill(
                                onClick = { compareMode = false },
                                active = true,
                                height = 34.dp,
                                tint = FlowLiquidGlassDefaults.ActiveControlTint,
                                appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.compare_original),
                                    color = FlowCream,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 9.sp,
                                    letterSpacing = 1.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        // Hold-to-compare badge
                        androidx.compose.animation.AnimatedVisibility(
                            visible = holdingOriginal && previewSrc != null,
                            enter = fadeIn(tween(140)) + scaleIn(LiquidMotion.expandSpec(), initialScale = 0.90f),
                            exit = fadeOut(tween(140)) + scaleOut(LiquidMotion.collapseSpec(), targetScale = 0.90f),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = 60.dp),
                        ) {
                            LiquidGlassSurface(
                                cornerRadius = 999.dp,
                                tint = FlowLiquidGlassDefaults.ToastTint,
                                appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "ORIGINAL",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 9.sp,
                                    letterSpacing = 1.4.sp,
                                    color = FlowCream,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        // Floating Liquid Glass toast notification
                        androidx.compose.animation.AnimatedVisibility(
                            visible = toast != null,
                            enter = fadeIn(tween(LiquidMotion.FastFadeDurationMs)) +
                                scaleIn(LiquidMotion.expandSpec(), initialScale = 0.88f),
                            exit = fadeOut(tween(LiquidMotion.FastFadeDurationMs)) +
                                scaleOut(LiquidMotion.collapseSpec(), targetScale = 0.88f),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .then(if (!trayExpanded) Modifier.navigationBarsPadding() else Modifier)
                                .padding(bottom = if (compareMode) bottomBadgeClearance + 42.dp else bottomBadgeClearance),
                        ) {
                            LiquidGlassSurface(
                                cornerRadius = 999.dp,
                                tint = FlowLiquidGlassDefaults.ToastTint,
                                appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = toast ?: lastToast,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.8.sp,
                                    color = FlowCream,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }

                    // ---- collapsible smoked glass tool tray ----
                    // Dense sliders, histograms, curves, and color wheels live inside a
                    // non-refractive smoked darkroom glass sheet with a luminous top specular
                    // hairline so colour-grading accuracy is never distorted.
                    AnimatedVisibility(
                        visible = previewSrc != null && trayExpanded,
                        enter = expandVertically(
                            animationSpec = LiquidMotion.expandSpec(),
                            expandFrom = Alignment.Bottom,
                        ) + fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
                        exit = shrinkVertically(
                            animationSpec = LiquidMotion.collapseSpec(),
                            shrinkTowards = Alignment.Bottom,
                        ) + fadeOut(tween(140)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(bottom = 72.dp),
                        ) {
                            LiquidGlassSheet(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp),
                                corners = LiquidGlassCorners(24.dp),
                                refractive = false,
                                padding = PaddingValues(bottom = 4.dp),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    // Sleek collapse handle at top of smoked glass tray
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) { trayExpanded = false }
                                            .padding(top = 8.dp, bottom = 4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(34.dp)
                                                .height(3.5.dp)
                                                .clip(CircleShape)
                                                .background(FlowGlassRimTop.copy(alpha = 0.24f)),
                                        )
                                    }

                                    // A layer is the edit target when one is selected and not empty.
                                    val selLayer = Layers.selected(state)
                                    val editLayer = selLayer?.takeIf { it.content != LayerContent.EMPTY }
                                    val copiedMsg = stringResource(R.string.look_copied)
                                    val pastedMsg = stringResource(R.string.look_pasted)

                                    AnimatedVisibility(
                                        visible = editLayer != null && mode != 0 && mode != 7,
                                        enter = expandVertically(LiquidMotion.expandSpec()) +
                                            fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
                                        exit = shrinkVertically(LiquidMotion.collapseSpec()) +
                                            fadeOut(tween(130)),
                                    ) {
                                        if (editLayer != null) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 14.dp, vertical = 3.dp)
                                                    .glassControl(
                                                        shape = RoundedCornerShape(10.dp),
                                                        tint = GlassTint.ACTIVE,
                                                    )
                                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.layer_editing_banner, editLayer.displayName),
                                                    color = FlowCream,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 9.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Text(
                                                    text = stringResource(R.string.layer_back_to_base),
                                                    color = FlowTextDim,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .clickable { state = state.copy(selectedLayerId = null) }
                                                        .padding(horizontal = 8.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }

                                    AnimatedContent(
                                        targetState = mode,
                                        transitionSpec = {
                                            val dir = if (targetState > initialState) 1 else -1
                                            (fadeIn(tween(LiquidMotion.FastFadeDurationMs)) +
                                                slideInHorizontally(LiquidMotion.NavigationSpring) { (it / 10) * dir })
                                                .togetherWith(
                                                    fadeOut(tween(130)) +
                                                        slideOutHorizontally(LiquidMotion.NavigationSpring) { -(it / 10) * dir },
                                                )
                                        },
                                        label = "editorToolTrayContent",
                                    ) { currentMode ->
                                        when (currentMode) {
                                            0 -> Column {
                                                val cubeLayers = state.layers.filter { it.content == LayerContent.CUBE }
                                                val editingCubeLayer = editLayer?.takeIf { it.content == LayerContent.CUBE }
                                                val activeCubeKey = if (editingCubeLayer != null) editingCubeLayer.lutKey else state.lutKey
                                                val activeCubeIntensity = if (editingCubeLayer != null) editingCubeLayer.lutIntensity else state.lutIntensity
                                                val hasActiveCube = if (editingCubeLayer != null) {
                                                    !editingCubeLayer.lutKey.isNullOrBlank()
                                                } else {
                                                    state.lutKey != null || state.customLut != null
                                                }
                                                val activeCubeCount = (if (state.lutKey != null || state.customLut != null) 1 else 0) +
                                                    cubeLayers.count { it.isRenderable }

                                                // Cube stack bar: mix multiple cubes together right from the Cubes tab.
                                                AnimatedVisibility(
                                                    visible = state.lutKey != null || state.customLut != null || cubeLayers.isNotEmpty(),
                                                    enter = expandVertically(LiquidMotion.expandSpec()) +
                                                        fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
                                                    exit = shrinkVertically(LiquidMotion.collapseSpec()) +
                                                        fadeOut(tween(130)),
                                                ) {
                                                    CubeStackBar(
                                                        baseKey = state.lutKey,
                                                        baseCustomName = state.customLutName,
                                                        baseIntensity = state.lutIntensity,
                                                        cubeLayers = cubeLayers,
                                                        selectedLayerId = editingCubeLayer?.id,
                                                        entries = allEntries,
                                                        activeCubeKey = activeCubeKey,
                                                        favoriteKeys = favoriteCubes,
                                                        onToggleFavorite = ::toggleFavoriteCube,
                                                        onSelectBase = { state = state.copy(selectedLayerId = null) },
                                                        onSelectLayer = { id -> state = state.copy(selectedLayerId = id) },
                                                        onAddCubeLayer = {
                                                            val fresh = Layers.newLayer().copy(
                                                                content = LayerContent.CUBE,
                                                                lutIntensity = 0.65f,
                                                            )
                                                            state = state.copy(
                                                                layers = state.layers + fresh,
                                                                selectedLayerId = fresh.id,
                                                            )
                                                            toast = context.getString(R.string.cubes_pick_to_stack)
                                                        },
                                                        onRemoveLayer = { id -> removeLayerWithMask(id) },
                                                    )
                                                }

                                                AnimatedVisibility(
                                                    visible = hasActiveCube,
                                                    enter = expandVertically(LiquidMotion.expandSpec()) +
                                                        fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
                                                    exit = shrinkVertically(LiquidMotion.collapseSpec()) +
                                                        fadeOut(tween(130)),
                                                ) {
                                                    IntensityRow(
                                                        value = activeCubeIntensity,
                                                        onChange = { v ->
                                                            if (editingCubeLayer != null) {
                                                                state = Layers.update(state, editingCubeLayer.id) {
                                                                    it.copy(lutIntensity = v)
                                                                }
                                                            } else {
                                                                state = state.copy(lutIntensity = v)
                                                            }
                                                        },
                                                    )
                                                }
                        CubeCarousel(
                            entries = visibleCubes,
                            totalCount = allEntries.size,
                            activeTag = activeTag,
                            onTagChange = { activeTag = it },
                            query = cubeQuery,
                            onQueryChange = { cubeQuery = it },
                            selectedKey = activeCubeKey,
                            thumbs = thumbs,
                            customName = if (editingCubeLayer == null) state.customLutName else null,
                            stackedCount = activeCubeCount,
                            favoriteKeys = favoriteCubes,
                            onToggleFavorite = ::toggleFavoriteCube,
                            onSelect = { key ->
                                if (editingCubeLayer != null) {
                                    if (key == null) {
                                        removeLayerWithMask(editingCubeLayer.id)
                                    } else {
                                        val entry = allEntries.firstOrNull { it.key == key }
                                        val label = entry?.let { CubeCatalog.fullLabel(it) } ?: key.uppercase()
                                        state = Layers.update(state, editingCubeLayer.id) {
                                            it.copy(lutKey = key, lutName = label)
                                        }
                                    }
                                } else {
                                    state = state.copy(
                                        lutKey = key,
                                        presetId = "original",
                                        customLut = null,
                                        customLutName = null,
                                    )
                                }
                            },
                            onImportCube = { cubePicker.launch(arrayOf("*/*")) },
                            onClearCube = {
                                state = state.copy(customLut = null, customLutName = null)
                            },
                            onExportCube = {
                                val baseLut = state.customLut ?: activeLut
                                if (CubeIO.hasBakeableLook(state, baseLut)) {
                                    val baseName = if (activeCubeCount > 1) {
                                        "flow_mix_${activeCubeCount}cubes"
                                    } else {
                                        state.customLutName ?: state.lutKey ?: "flow_look"
                                    }
                                    cubeExporter.launch("$baseName.cube")
                                } else {
                                    toast = context.getString(R.string.cubes_no_look_to_export)
                                }
                            },
                            onCompare = {
                                if (previewSrc != null && allEntries.isNotEmpty()) {
                                    showLutCompare = true
                                }
                            },
                        )
                    }
                    1 -> Column {
                        // Spot removal + active brush paint/erase toggle controls
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 3.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MiniChip(
                                label = stringResource(R.string.spot_tool),
                                enabled = true,
                                active = spotMode,
                            ) {
                                spotMode = !spotMode
                                if (spotMode) {
                                    brushing = false
                                    state = state.copy(useMask = false)
                                }
                            }
                            if (spotMode) {
                                MiniChip(
                                    label = stringResource(R.string.spot_undo),
                                    enabled = state.spots.isNotEmpty(),
                                ) {
                                    state = state.copy(spots = state.spots.dropLast(1))
                                }
                                MiniChip(
                                    label = stringResource(R.string.spot_clear),
                                    enabled = state.spots.isNotEmpty(),
                                ) {
                                    state = state.copy(spots = emptyList())
                                }
                            } else if (brushing) {
                                MiniChip(
                                    label = stringResource(R.string.v19_brush_paint),
                                    enabled = true,
                                    active = !brushErase,
                                ) {
                                    brushErase = false
                                }
                                MiniChip(
                                    label = stringResource(R.string.v19_brush_erase),
                                    enabled = true,
                                    active = brushErase,
                                ) {
                                    brushErase = true
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (spotMode) {
                                Text(
                                    text = "${state.spots.size}",
                                    color = FlowCream,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 9.sp,
                                )
                            }
                        }
                        MaskShapeRow(
                            shape = state.maskShape,
                            geometry = state.maskGeometry,
                            additive = state.maskAdditive,
                            rangeMin = rangeMin,
                            rangeMax = rangeMax,
                            rangeHue = rangeHue,
                            rangeTolerance = rangeTolerance,
                            onRange = { lo, hi ->
                                rangeMin = lo
                                rangeMax = hi
                                shapeApplyVersion++
                            },
                            onHue = {
                                rangeHue = it
                                shapeApplyVersion++
                            },
                            onTolerance = {
                                rangeTolerance = it
                                shapeApplyVersion++
                            },
                            onAdditive = {
                                state = state.copy(maskAdditive = it)
                                shapeApplyVersion++
                            },
                            onShape = { nextShape ->
                                val isLayerMask = state.selectedLayerId != null
                                state = state.copy(
                                    maskShape = nextShape,
                                    useMask = if (isLayerMask) state.useMask else true,
                                )
                                if (nextShape == MaskShape.BRUSH) {
                                    if (!isLayerMask) {
                                        mask.clear()
                                        maskVersion++
                                    }
                                } else {
                                    shapeApplyVersion++
                                }
                            },
                            onGeometry = {
                                val isLayerMask = state.selectedLayerId != null
                                state = state.copy(
                                    maskGeometry = it,
                                    useMask = if (isLayerMask) state.useMask else true,
                                )
                                shapeApplyVersion++
                            },
                        )
                        MaskControls(
                            useMask = if (state.selectedLayerId != null) {
                                activeLayerMasksFor(state, layerMasks)[state.selectedLayerId]?.hasContent() == true
                            } else {
                                state.useMask
                            },
                            brushing = brushing,
                            maskTarget = state.maskTarget,
                            onToggleMask = {
                                val selId = state.selectedLayerId
                                if (selId != null) {
                                    brushing = !brushing
                                    if (brushing) {
                                        spotMode = false
                                        splitMode = false
                                    }
                                } else {
                                    state = state.copy(useMask = !state.useMask)
                                }
                            },
                            onToggleBrush = {
                                brushing = !brushing
                                if (brushing) {
                                    spotMode = false
                                    if (state.selectedLayerId == null) {
                                        state = state.copy(useMask = true)
                                    }
                                    splitMode = false
                                }
                            },
                            onTargetChange = { state = state.copy(maskTarget = it, useMask = true) },
                            onClear = {
                                val selId = state.selectedLayerId
                                if (selId != null) {
                                    clearLayerMask(selId)
                                } else {
                                    mask.clear()
                                    maskVersion++
                                }
                            },
                            onInvert = {
                                val selId = state.selectedLayerId
                                if (selId != null) {
                                    ensureLayerMask(selId)?.let { (mid, mData) ->
                                        mData.invert()
                                        maskVersion++
                                        persistLayerMask(mid, mData)
                                    }
                                } else {
                                    mask.invert()
                                    maskVersion++
                                }
                            },
                        )
                        EffectsPanel(
                        selectedId = if (editLayer?.content == com.zyon.flow.edit.LayerContent.EFFECT) {
                            editLayer.effectId
                        } else {
                            state.effectId
                        },
                        thumbs = effectThumbs,
                        effectParam = if (editLayer?.content == com.zyon.flow.edit.LayerContent.EFFECT) {
                            editLayer.effectParam
                        } else {
                            state.effectParam
                        },
                        effectIntensity = if (editLayer?.content == com.zyon.flow.edit.LayerContent.EFFECT) {
                            editLayer.effectIntensity
                        } else {
                            state.effectIntensity
                        },
                        onSelect = { effect: Effect ->
                            if (editLayer?.content == com.zyon.flow.edit.LayerContent.EFFECT) {
                                state = com.zyon.flow.edit.Layers.update(state, editLayer.id) {
                                    it.copy(
                                        effectId = effect.id,
                                        effectParam = effect.paramDefault,
                                        effectIntensity = if (effect.id != "none" && it.effectIntensity <= 0.004f) 1f else it.effectIntensity,
                                    )
                                }
                            } else {
                                state = state.copy(
                                    effectId = effect.id,
                                    effectParam = effect.paramDefault,
                                )
                            }
                        },
                        onParamChange = { v ->
                            if (editLayer?.content == com.zyon.flow.edit.LayerContent.EFFECT) {
                                state = com.zyon.flow.edit.Layers.update(state, editLayer.id) {
                                    it.copy(effectParam = v)
                                }
                            } else {
                                state = state.copy(effectParam = v)
                            }
                        },
                        onIntensityChange = { v ->
                            if (editLayer?.content == com.zyon.flow.edit.LayerContent.EFFECT) {
                                state = com.zyon.flow.edit.Layers.update(state, editLayer.id) {
                                    it.copy(effectIntensity = v)
                                }
                            } else {
                                state = state.copy(effectIntensity = v)
                            }
                        },
                        )
                    }
                    2 -> AdjustPanel(
                        adjust = if (editLayer?.content == com.zyon.flow.edit.LayerContent.COLOUR) {
                            editLayer.adjustments
                        } else {
                            state.adjustments
                        },
                        colorGrading = if (editLayer?.content == com.zyon.flow.edit.LayerContent.COLOUR) {
                            null
                        } else {
                            state.colorGrading
                        },
                        showWheels = showColorWheels,
                        onToggleWheels = { showColorWheels = !showColorWheels },
                        onColorGradingChange = { state = state.copy(colorGrading = it) },
                        maskActive = state.useMask && state.maskTarget != com.zyon.flow.edit.MaskTarget.EFFECT,
                        hasMaskContent = mask.hasContent(),
                        onToggleAdjustMask = {
                            if (mask.hasContent()) {
                                val currentlyMaskingAdjust = state.useMask &&
                                    state.maskTarget != com.zyon.flow.edit.MaskTarget.EFFECT
                                state = if (currentlyMaskingAdjust) {
                                    if (state.maskTarget == com.zyon.flow.edit.MaskTarget.BOTH) {
                                        state.copy(maskTarget = com.zyon.flow.edit.MaskTarget.EFFECT)
                                    } else {
                                        state.copy(useMask = false)
                                    }
                                } else {
                                    val nextTarget = if (state.useMask && state.maskTarget == com.zyon.flow.edit.MaskTarget.EFFECT) {
                                        com.zyon.flow.edit.MaskTarget.BOTH
                                    } else {
                                        com.zyon.flow.edit.MaskTarget.ADJUSTMENTS
                                    }
                                    state.copy(useMask = true, maskTarget = nextTarget)
                                }
                            } else {
                                state = state.copy(useMask = true, maskTarget = com.zyon.flow.edit.MaskTarget.ADJUSTMENTS)
                                mode = 1
                            }
                        },
                        bins = rgbHist?.luma,
                        rgb = rgbHist,
                        clipping = rgbHist?.let { it.clipDark to it.clipBright } ?: (0f to 0f),
                        comparing = compareMode,
                        onAutoTone = {
                            val base = previewSrc
                            if (base == null) {
                                toast = context.getString(R.string.adjust_photo_not_ready)
                            } else {
                                scope.launch {
                                    val suggestion = withContext(Dispatchers.Default) {
                                        com.zyon.flow.edit.AutoTone.suggest(base)
                                    }
                                    state = if (editLayer?.content == com.zyon.flow.edit.LayerContent.COLOUR) {
                                        com.zyon.flow.edit.Layers.update(state, editLayer.id) {
                                            it.copy(
                                                adjustments = suggestion.copy(
                                                    // keep the detail sliders the user set
                                                    sharpen = it.adjustments.sharpen,
                                                    clarity = it.adjustments.clarity,
                                                    texture = it.adjustments.texture,
                                                    grain = it.adjustments.grain,
                                                    vignette = it.adjustments.vignette,
                                                    fade = it.adjustments.fade,
                                                ),
                                            )
                                        }
                                    } else {
                                        state.copy(
                                            adjustments = suggestion.copy(
                                                sharpen = state.adjustments.sharpen,
                                                clarity = state.adjustments.clarity,
                                                texture = state.adjustments.texture,
                                                grain = state.adjustments.grain,
                                                vignette = state.adjustments.vignette,
                                                fade = state.adjustments.fade,
                                            ),
                                        )
                                    }
                                    toast = context.getString(R.string.adjust_auto_applied)
                                }
                            }
                        },
                        onCompare = { compareMode = !compareMode },
                        onReset = {
                            if (editLayer?.content == com.zyon.flow.edit.LayerContent.COLOUR) {
                                state = com.zyon.flow.edit.Layers.update(state, editLayer.id) {
                                    it.copy(adjustments = Adjustments())
                                }
                            } else {
                                state = state.copy(
                                    adjustments = Adjustments(),
                                    colorGrading = com.zyon.flow.edit.ColorGrading(),
                                )
                            }
                        },
                        onChange = { newAdj ->
                            if (editLayer?.content == com.zyon.flow.edit.LayerContent.COLOUR) {
                                state = com.zyon.flow.edit.Layers.update(state, editLayer.id) {
                                    it.copy(adjustments = newAdj)
                                }
                            } else {
                                state = state.copy(adjustments = newAdj)
                            }
                        },
                        previewBitmap = rendered,
                    )
                    3 -> CurvesPanel(
                        curves = state.curves,
                        presets = curvePresets,
                        onChange = { state = state.copy(curves = it) },
                        onSavePreset = {
                            val existing = curvePresets.mapTo(HashSet()) { it.name }
                            var idx = 1
                            while ("Set $idx" in existing) idx++
                            val nm = "Set $idx"
                            curvePresets = com.zyon.flow.edit.CurveLibrary.BuiltIn +
                                com.zyon.flow.edit.CurveLibrary.add(context, nm, state.curves)
                            toast = context.getString(R.string.curves_saved)
                        },
                        onApplyPreset = { preset ->
                            state = state.copy(curves = preset.toCurves())
                            toast = preset.name
                        },
                        onDeletePreset = { preset ->
                            curvePresets = com.zyon.flow.edit.CurveLibrary.BuiltIn +
                                com.zyon.flow.edit.CurveLibrary.remove(context, preset.name)
                        },
                    )
                    4 -> HslPanel(
                        hsl = state.hsl,
                        onChange = { state = state.copy(hsl = it) },
                    )
                    5 -> if (editLayer?.content == com.zyon.flow.edit.LayerContent.TEXT) {
                        val t = editLayer.text
                            ?: com.zyon.flow.edit.TextLayer(id = editLayer.id, text = "FLOW")
                        TextPanel(
                            overlays = com.zyon.flow.edit.Overlays(texts = listOf(t)),
                            selectedId = t.id,
                            fonts = fonts,
                            singleLayerMode = true,
                            onSelect = {},
                            onChange = { ov ->
                                val next = ov.texts.firstOrNull()
                                if (next == null) {
                                    removeLayerWithMask(editLayer.id)
                                } else {
                                    state = com.zyon.flow.edit.Layers.update(state, editLayer.id) {
                                        it.copy(text = next)
                                    }
                                }
                            },
                            onImportFont = { fontPicker.launch(arrayOf("*/*")) },
                            onDeleteFont = { entry ->
                                entry.file?.let { file ->
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            com.zyon.flow.edit.FontStore.delete(context, file)
                                        }
                                        fonts = withContext(Dispatchers.IO) {
                                            com.zyon.flow.edit.FontStore.list(context)
                                        }
                                        state = state.copy(
                                            overlays = state.overlays.copy(
                                                texts = state.overlays.texts.map {
                                                    if (it.fontFile == file) it.copy(fontFile = null) else it
                                                },
                                            ),
                                            layers = state.layers.map { l ->
                                                if (l.content == LayerContent.TEXT && l.text?.fontFile == file) {
                                                    l.copy(text = l.text.copy(fontFile = null))
                                                } else {
                                                    l
                                                }
                                            },
                                        )
                                        toast = context.getString(R.string.text_font_removed)
                                    }
                                }
                            },
                        )
                    } else {
                        TextPanel(
                            overlays = state.overlays,
                            selectedId = selectedTextId,
                            fonts = fonts,
                            onSelect = { selectedTextId = it },
                            onChange = { state = state.copy(overlays = it) },
                            onImportFont = { fontPicker.launch(arrayOf("*/*")) },
                            onDeleteFont = { entry ->
                                entry.file?.let { file ->
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            com.zyon.flow.edit.FontStore.delete(context, file)
                                        }
                                        fonts = withContext(Dispatchers.IO) {
                                            com.zyon.flow.edit.FontStore.list(context)
                                        }
                                        state = state.copy(
                                            overlays = state.overlays.copy(
                                                texts = state.overlays.texts.map {
                                                    if (it.fontFile == file) it.copy(fontFile = null) else it
                                                },
                                            ),
                                            layers = state.layers.map { l ->
                                                if (l.content == LayerContent.TEXT && l.text?.fontFile == file) {
                                                    l.copy(text = l.text.copy(fontFile = null))
                                                } else {
                                                    l
                                                }
                                            },
                                        )
                                        toast = context.getString(R.string.text_font_removed)
                                    }
                                }
                            },
                        )
                    }
                    6 -> if (editLayer?.content == com.zyon.flow.edit.LayerContent.STICKER) {
                        val s = editLayer.sticker
                            ?: com.zyon.flow.edit.StickerLayer(id = editLayer.id, emoji = "✦")
                        StickerPanel(
                            overlays = com.zyon.flow.edit.Overlays(stickers = listOf(s)),
                            singleLayerMode = true,
                            onChange = { ov ->
                                val next = ov.stickers.lastOrNull()
                                if (next == null) {
                                    removeLayerWithMask(editLayer.id)
                                } else {
                                    state = com.zyon.flow.edit.Layers.update(state, editLayer.id) {
                                        it.copy(sticker = next)
                                    }
                                }
                            },
                        )
                    } else {
                        StickerPanel(
                            overlays = state.overlays,
                            onChange = { state = state.copy(overlays = it) },
                        )
                    }
                    7 -> LayersPanel(
                        state = state,
                        thumbs = layerThumbs,
                        baseThumb = baseThumb,
                        onAddLayer = {
                            state = com.zyon.flow.edit.Layers.add(state)
                            // open the picker straight away: a new layer is empty
                            state.layers.lastOrNull()?.let { pickerLayer = it }
                        },
                        onPickContent = { pickerLayer = it },
                        onSelect = { state = state.copy(selectedLayerId = it) },
                        onToggleVisible = { state = com.zyon.flow.edit.Layers.toggleVisible(state, it) },
                        onToggleLock = { state = com.zyon.flow.edit.Layers.toggleLock(state, it) },
                        onMove = { id, up -> state = com.zyon.flow.edit.Layers.move(state, id, up) },
                        onDelete = { id -> removeLayerWithMask(id) },
                        onOpacityChange = { id, opacity ->
                            state = com.zyon.flow.edit.Layers.update(state, id) {
                                it.copy(opacity = opacity)
                            }
                        },
                        onBlendModeChange = { id, blend ->
                            state = com.zyon.flow.edit.Layers.update(state, id) {
                                it.copy(blendMode = blend)
                            }
                        },
                        maskedLayerIds = activeLayerMasksFor(state, layerMasks).keys,
                        onEditLayerMask = { layerId ->
                            state = state.copy(
                                selectedLayerId = layerId,
                                maskShape = MaskShape.BRUSH,
                            )
                            mode = 1
                            trayExpanded = true
                            brushing = true
                            brushErase = false
                            spotMode = false
                            splitMode = false
                        },
                        onClearLayerMask = { layerId ->
                            clearLayerMask(layerId, showToast = true)
                        },
                    )
                    8 -> CropPanel(transform = state.transform, onChange = { state = state.copy(transform = it) })
                    9 -> {
                        val activeLutDisplayName = remember(
                            state.customLutName,
                            state.lutKey,
                            state.layers,
                            state.presetId,
                            allEntries,
                        ) {
                            state.customLutName?.trim()?.takeIf { it.isNotBlank() }
                                ?: state.lutKey?.let { key ->
                                    allEntries.firstOrNull { it.key == key }?.let { CubeCatalog.fullLabel(it) }
                                        ?: key.uppercase()
                                }
                                ?: state.layers.firstOrNull { it.content == LayerContent.CUBE && it.isRenderable }
                                    ?.let { layer ->
                                        layer.lutName?.takeIf { it.isNotBlank() } ?: layer.lutKey?.uppercase()
                                    }
                                ?: if (state.presetId != "original") state.preset.name else null
                        }
                        BorderPanel(
                            border = state.border,
                            onChange = { state = state.copy(border = it) },
                            exifInfo = exifInfo,
                            activeLutName = activeLutDisplayName,
                        )
                    }
                    else -> RecipePanel(
                        recipes = recipes,
                        clipboardHasContent = com.zyon.flow.edit.EditClipboard.hasContent,
                        canExportCube = CubeIO.hasBakeableLook(state, state.customLut ?: activeLut),
                        onCopyLook = {
                            com.zyon.flow.edit.EditClipboard.copy(state)
                            toast = copiedMsg
                        },
                        onPasteLook = {
                            state = com.zyon.flow.edit.EditClipboard.paste(state)
                            toast = pastedMsg
                        },
                        onExportCube = {
                            val baseLut = state.customLut ?: activeLut
                            if (CubeIO.hasBakeableLook(state, baseLut)) {
                                val baseName = state.customLutName ?: state.lutKey ?: "flow_look"
                                cubeExporter.launch("$baseName.cube")
                            } else {
                                toast = context.getString(R.string.cubes_no_look_to_export)
                            }
                        },
                        onApply = { recipe ->
                            state = recipe.applyTo(state)
                            toast = recipe.name
                        },
                        onSave = {
                            recipeNameInput = Recipe.defaultName(state, recipes.size)
                            showRecipeDialog = true
                        },
                        onDelete = { r ->
                            val updated = recipes.filterNot { it.id == r.id }
                            recipes = updated
                            RecipeStore.save(context, updated)
                            toast = context.getString(R.string.recipe_deleted_toast)
                        },
                        onImportRecipe = { showImportRecipeDialog = true },
                        onShareRecipe = { recipe -> shareRecipeTarget = recipe },
                    )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- floating Liquid Glass top bar ----
                // Isolated composable so slider drags and preview bitmap updates skip top-chrome recomposition.
                // Split into left (2 shapes) and right (2 shapes) groups to avoid blurring the empty middle spacer.
                EditorTopChrome(
                    canUndo = canUndo,
                    canRedo = canRedo,
                    hasPhoto = previewSrc != null,
                    compareMode = compareMode,
                    layersActive = mode == 7 && trayExpanded,
                    hasLayers = state.layers.isNotEmpty(),
                    hasSnapshots = snapshots.isNotEmpty(),
                    canExport = exportSrc != null && !saving,
                    leftGroup = topLeftGlassGroup,
                    rightGroup = topRightGlassGroup,
                    onBack = onBack,
                    onUndo = {
                        val prev = history.undo() ?: return@EditorTopChrome
                        replayingHistory = true
                        state = prev
                        canUndo = history.canUndo
                        canRedo = history.canRedo
                    },
                    onRedo = {
                        val next = history.redo() ?: return@EditorTopChrome
                        replayingHistory = true
                        state = next
                        canUndo = history.canUndo
                        canRedo = history.canRedo
                    },
                    onToggleCompare = { compareMode = !compareMode },
                    onToggleLayers = {
                        if (mode == 7 && trayExpanded) {
                            trayExpanded = false
                        } else {
                            mode = 7
                            trayExpanded = true
                            splitMode = false
                            brushing = false
                            spotMode = false
                        }
                    },
                    onOpenSnapshots = { showSnapshotsSheet = true },
                    onShare = { commitShare() },
                    onExport = { showExport = true },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )

                // ---- floating Liquid Glass bottom category dock ----
                if (previewSrc != null) {
                    val activeModes = remember(state) {
                        buildSet {
                            if (state.lutKey != null || state.customLut != null ||
                                state.layers.any { it.content == LayerContent.CUBE && it.isRenderable }
                            ) add(0)
                            if ((state.effectId != "none" && state.effectIntensity > 0.004f) ||
                                state.spots.isNotEmpty() || state.useMask ||
                                state.layers.any { it.content == LayerContent.EFFECT && it.isRenderable }
                            ) add(1)
                            if (state.adjustments.hasAnyChange() || state.splitShadow != 0f ||
                                state.splitHighlight != 0f || !state.colorGrading.isIdentity ||
                                state.layers.any { it.content == LayerContent.COLOUR && it.isRenderable }
                            ) add(2)
                            if (!state.curves.isIdentity) add(3)
                            if (!state.hsl.isIdentity) add(4)
                            if (state.overlays.texts.any { !it.isBlank() } ||
                                state.layers.any { it.content == LayerContent.TEXT && it.isRenderable }
                            ) add(5)
                            if (state.overlays.stickers.any { it.visible } ||
                                state.layers.any { it.content == LayerContent.STICKER && it.isRenderable }
                            ) add(6)
                            if (state.layers.isNotEmpty()) add(7)
                            if (state.transform != Transform()) add(8)
                            if (!state.border.isNone) add(9)
                        }
                    }

                    EditorBottomDock(
                        selected = mode,
                        trayExpanded = trayExpanded,
                        activeModes = activeModes,
                        splitActive = splitMode,
                        group = bottomGlassGroup,
                        onSelect = { newMode ->
                            if (newMode == mode && trayExpanded) {
                                trayExpanded = false
                            } else {
                                mode = newMode
                                trayExpanded = true
                            }
                            if (newMode in 5..8) splitMode = false
                            if (newMode != 1) {
                                brushing = false
                                spotMode = false
                            }
                        },
                        onToggleSplit = {
                            splitMode = !splitMode
                            brushing = false
                        },
                        onImport = {
                            picker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                        onToggleTray = { trayExpanded = !trayExpanded },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Blocking progress while the full-size render and the file write happen.
        RenderOverlay(
            visible = saving,
            stage = renderStage,
            progress = renderProgress,
            preview = rendered,
        )
    }
}

// ---------------------------------------------------------------- cubes UI

@Composable
private fun CubeStackBar(
    baseKey: String?,
    baseCustomName: String?,
    baseIntensity: Float,
    cubeLayers: List<PhotoLayer>,
    selectedLayerId: Long?,
    entries: List<LutEntry>,
    activeCubeKey: String?,
    favoriteKeys: Set<String>,
    onToggleFavorite: (String) -> Unit,
    onSelectBase: () -> Unit,
    onSelectLayer: (Long) -> Unit,
    onAddCubeLayer: () -> Unit,
    onRemoveLayer: (Long) -> Unit,
) {
    fun shortName(key: String?): String {
        if (key == null) return "ORIG"
        val e = entries.firstOrNull { it.key == key }
        return e?.let { CubeCatalog.codeOf(it) } ?: key.uppercase()
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (activeCubeKey != null) {
            item(key = "__fav_active") {
                val isFav = activeCubeKey in favoriteKeys
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isFav) FlowCream.copy(alpha = 0.15f) else FlowSurface)
                        .border(
                            1.dp,
                            if (isFav) FlowCream.copy(alpha = 0.5f) else FlowLine,
                            RoundedCornerShape(12.dp),
                        )
                        .clickable { onToggleFavorite(activeCubeKey) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isFav) "★" else "☆",
                        color = FlowCream,
                        fontSize = 14.sp,
                    )
                }
            }
        }

        item(key = "__base_cube") {
            val selected = selectedLayerId == null
            val baseLabel = baseCustomName?.take(10) ?: shortName(baseKey)
            val pct = if (baseKey != null || baseCustomName != null) " · ${(baseIntensity * 100).toInt()}%" else ""
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) FlowCream.copy(alpha = 0.15f) else FlowSurface)
                    .border(
                        1.dp,
                        if (selected) FlowCream.copy(alpha = 0.42f) else FlowLine,
                        RoundedCornerShape(12.dp),
                    )
                    .clickable(onClick = onSelectBase)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "$baseLabel$pct",
                    fontFamily = FlowMono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (selected) FlowCream else FlowTextDim,
                    maxLines = 1,
                )
            }
        }

        items(cubeLayers, key = { it.id }) { layer ->
            val selected = selectedLayerId == layer.id
            val lbl = if (layer.lutKey != null) {
                "+ ${shortName(layer.lutKey)} · ${(layer.lutIntensity * 100).toInt()}%"
            } else {
                "+ ${stringResource(R.string.cubes_pick_short)}"
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) FlowCream else FlowElevated)
                    .border(
                        1.dp,
                        if (selected) FlowCream else FlowCream.copy(alpha = 0.35f),
                        RoundedCornerShape(8.dp),
                    )
                    .clickable { onSelectLayer(layer.id) }
                    .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            ) {
                Text(
                    text = lbl,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) FlowBlack else FlowCream,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "✕",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color = if (selected) FlowBlack.copy(alpha = 0.7f) else FlowTextDim,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onRemoveLayer(layer.id) }
                        .padding(horizontal = 3.dp),
                )
            }
        }

        item(key = "__add_cube_mix") {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(FlowElevated)
                    .border(1.dp, FlowCream.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .clickable(onClick = onAddCubeLayer)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = stringResource(R.string.cubes_mix_add),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    letterSpacing = 0.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FlowCream,
                )
            }
        }
    }
}

@Composable
private fun CubeCarousel(
    entries: List<LutEntry>,
    totalCount: Int,
    activeTag: CubeTag,
    onTagChange: (CubeTag) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    selectedKey: String?,
    thumbs: Map<String, Bitmap>,
    customName: String? = null,
    stackedCount: Int = 0,
    favoriteKeys: Set<String> = emptySet(),
    onToggleFavorite: (String) -> Unit = {},
    onSelect: (String?) -> Unit,
    onImportCube: () -> Unit = {},
    onClearCube: () -> Unit = {},
    onExportCube: () -> Unit = {},
    onCompare: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 265.dp)
            .padding(top = 6.dp, bottom = 4.dp),
    ) {
        // Search bar + compact LUT Contact Sheet compare grid button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(FlowElevated)
                    .border(
                        1.dp,
                        if (query.isNotBlank()) FlowCream.copy(alpha = 0.45f) else FlowLine,
                        RoundedCornerShape(10.dp),
                    )
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "⌕",
                    color = FlowTextDim,
                    fontSize = 13.sp,
                )
                Spacer(Modifier.width(7.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.cubes_search_hint),
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = FlowTextDim.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = FlowText,
                            fontSize = 11.sp,
                        ),
                        cursorBrush = SolidColor(FlowCream),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (query.isNotEmpty()) {
                    Text(
                        text = "${entries.size}",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        color = FlowCream,
                        modifier = Modifier.padding(end = 6.dp),
                    )
                    Text(
                        text = "✕",
                        color = FlowTextDim,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onQueryChange("") }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                } else if (activeTag != CubeTag.ALL) {
                    Text(
                        text = "${entries.size}/$totalCount",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        color = FlowTextDim,
                    )
                }
            }

            if (totalCount >= 4) {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .glassControl(shape = RoundedCornerShape(10.dp), tint = GlassTint.CONTROL)
                        .clickable(onClick = onCompare)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    GridCompareGlyph(tint = FlowCream)
                    Text(
                        text = stringResource(R.string.v19_cubes_compare),
                        fontFamily = FlowMono,
                        fontSize = 9.sp,
                        letterSpacing = 0.6.sp,
                        color = FlowCream,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        Spacer(Modifier.height(7.dp))

        // Curated tag chips (rounded-full mono editorial pills)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.height(32.dp),
        ) {
            items(CubeTag.entries, key = { it.name }) { tag ->
                val selected = tag == activeTag
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) FlowCream else FlowSurface)
                        .border(
                            1.dp,
                            if (selected) FlowCream else FlowLine,
                            RoundedCornerShape(999.dp),
                        )
                        .clickable { onTagChange(tag) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    val tagLabel = if (tag == CubeTag.FAVORITES) {
                        "★ ${stringResource(tag.labelRes).uppercase()}"
                    } else {
                        stringResource(tag.labelRes).uppercase()
                    }
                    Text(
                        text = tagLabel,
                        fontFamily = FlowMono,
                        letterSpacing = 0.5.sp,
                        fontSize = 10.sp,
                        color = if (selected) FlowOnPrimary else FlowTextDim,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (entries.isEmpty() && query.isNotBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.cubes_no_results, query),
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowTextDim,
                    fontSize = 11.sp,
                )
            }
        } else if (entries.isEmpty() && activeTag == CubeTag.FAVORITES) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.cubes_no_favorites),
                    style = MaterialTheme.typography.bodySmall,
                    color = FlowTextDim,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "__import") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(66.dp)
                            .clickable {
                                if (customName != null) onClearCube() else onImportCube()
                            },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(FlowElevated)
                                .border(
                                    1.dp,
                                    if (customName != null) FlowCream else FlowLine,
                                    RoundedCornerShape(9.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (customName != null) "●" else "+",
                                color = if (customName != null) FlowCream else FlowTextDim,
                                fontSize = 20.sp,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = customName?.take(7) ?: ".CUBE",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 8.sp,
                            color = if (customName != null) FlowCream else FlowTextDim,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                item(key = "__export") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(66.dp)
                            .clickable { onExportCube() },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(FlowElevated)
                                .border(
                                    1.dp,
                                    if (stackedCount > 1) FlowCream.copy(alpha = 0.6f) else FlowLine,
                                    RoundedCornerShape(9.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "⤓",
                                color = FlowCream,
                                fontSize = 18.sp,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (stackedCount > 1) {
                                stringResource(R.string.cubes_merge_save, stackedCount)
                            } else {
                                stringResource(R.string.cubes_save)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 8.sp,
                            color = if (stackedCount > 1) FlowCream else FlowTextDim,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                item(key = "__original") {
                    Tile(
                        label = "ORIG",
                        subtitle = "",
                        bitmap = thumbs["__original"],
                        selected = selectedKey == null && customName == null,
                        onClick = { onSelect(null) },
                    )
                }
                items(entries, key = { it.key }) { entry ->
                    val isFav = entry.key in favoriteKeys
                    val isSelected = entry.key == selectedKey
                    Tile(
                        label = CubeCatalog.codeOf(entry),
                        subtitle = CubeCatalog.subtitleOf(entry),
                        bitmap = thumbs[entry.key],
                        selected = isSelected,
                        isFavorite = isFav,
                        onToggleFavorite = if (isSelected || isFav) {
                            { onToggleFavorite(entry.key) }
                        } else null,
                        onClick = { onSelect(entry.key) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Tile(
    label: String,
    subtitle: String = "",
    bitmap: Bitmap?,
    selected: Boolean,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(66.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(FlowElevated)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) FlowCream else FlowLine,
                    shape = RoundedCornerShape(9.dp),
                ),
        ) {
            if (bitmap != null) {
                val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                Image(
                    bitmap = imageBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(7.dp)),
                )
            }
            if (isFavorite || (selected && onToggleFavorite != null)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(17.dp)
                        .clip(CircleShape)
                        .background(FlowBlack.copy(alpha = 0.68f))
                        .then(
                            if (onToggleFavorite != null) {
                                Modifier.clickable(onClick = onToggleFavorite)
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isFavorite) "★" else "☆",
                        color = if (isFavorite) FlowCream else FlowTextDim,
                        fontSize = 9.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontFamily = FlowMono,
            fontSize = 10.sp,
            letterSpacing = 0.4.sp,
            color = if (selected) FlowCream else FlowTextDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Medium,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 7.sp,
                color = FlowTextDim.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun SaveRecipeDialog(
    name: String,
    onNameChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    backdrop: Bitmap? = null,
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.88f),
            contentAlignment = Alignment.Center,
        ) {
            com.zyon.flow.ui.theme.FrostedPanel(
                backdrop = backdrop,
                shape = RoundedCornerShape(20.dp),
                frost = com.zyon.flow.ui.theme.Frost.MEDIUM,
                padding = PaddingValues(18.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.recipe_save_title),
                        color = FlowText,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 12.sp,
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.recipe_save_hint),
                        color = FlowTextDim,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 10.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    androidx.compose.material3.OutlinedTextField(
                        value = name,
                        onValueChange = onNameChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.recipe_name_placeholder),
                                color = FlowTextDim,
                                fontSize = 12.sp,
                            )
                        },
                        colors = androidx.compose.material3.TextFieldDefaults.colors(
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            color = FlowTextDim,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(FlowCream)
                                .clickable(onClick = onSave)
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.save),
                                color = FlowBlack,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- v1.9 modals & glyphs

@Composable
private fun SnapshotsGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(16.dp)) {
        val s = size.minDimension
        val w = s * 0.095f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = w)
        drawRect(
            color = tint,
            topLeft = Offset(s * 0.14f, s * 0.24f),
            size = androidx.compose.ui.geometry.Size(s * 0.54f, s * 0.62f),
            style = stroke,
        )
        drawLine(
            color = tint.copy(alpha = 0.72f),
            start = Offset(s * 0.34f, s * 0.14f),
            end = Offset(s * 0.86f, s * 0.14f),
            strokeWidth = w,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = tint.copy(alpha = 0.72f),
            start = Offset(s * 0.86f, s * 0.14f),
            end = Offset(s * 0.86f, s * 0.72f),
            strokeWidth = w,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun GridCompareGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(12.dp)) {
        val s = size.minDimension
        val gap = s * 0.16f
        val cell = (s - gap) / 2f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = s * 0.11f)
        for (r in 0..1) {
            for (c in 0..1) {
                drawRect(
                    color = tint,
                    topLeft = Offset(c * (cell + gap), r * (cell + gap)),
                    size = androidx.compose.ui.geometry.Size(cell, cell),
                    style = stroke,
                )
            }
        }
    }
}

@Composable
private fun SnapshotsSheetDialog(
    snapshots: List<ProjectSnapshot>,
    defaultName: String,
    onSave: (String) -> Unit,
    onRestore: (ProjectSnapshot) -> Unit,
    onRename: (ProjectSnapshot, String) -> Unit,
    onDelete: (ProjectSnapshot) -> Unit,
    onDismiss: () -> Unit,
    backdrop: Bitmap? = null,
) {
    var nameInput by remember(defaultName) { mutableStateOf(defaultName) }
    var renamingId by remember { mutableStateOf<String?>(null) }
    var renameText by remember { mutableStateOf("") }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(0.90f),
            contentAlignment = Alignment.Center,
        ) {
            com.zyon.flow.ui.theme.FrostedPanel(
                backdrop = backdrop,
                shape = RoundedCornerShape(22.dp),
                frost = com.zyon.flow.ui.theme.Frost.MEDIUM,
                padding = PaddingValues(18.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.v19_snapshots_title),
                                color = FlowText,
                                style = MaterialTheme.typography.labelMedium,
                                fontSize = 12.sp,
                                letterSpacing = 1.2.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.v19_snapshots_subtitle),
                                color = FlowTextDim,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 10.sp,
                            )
                        }
                        Text(
                            text = "✕",
                            color = FlowTextDim,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    // Save new named snapshot row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        androidx.compose.material3.OutlinedTextField(
                            value = nameInput,
                            onValueChange = { nameInput = it },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.v19_snapshot_name_hint),
                                    color = FlowTextDim,
                                    fontSize = 12.sp,
                                )
                            },
                            colors = androidx.compose.material3.TextFieldDefaults.colors(
                                focusedTextColor = FlowText,
                                unfocusedTextColor = FlowText,
                                focusedContainerColor = FlowElevated,
                                unfocusedContainerColor = FlowElevated,
                                focusedIndicatorColor = FlowCream,
                                unfocusedIndicatorColor = FlowLine,
                                cursorColor = FlowCream,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(FlowCream)
                                .clickable {
                                    val finalName = nameInput.trim().ifBlank { defaultName }
                                    onSave(finalName)
                                }
                                .padding(horizontal = 14.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.v19_snapshot_save),
                                color = FlowBlack,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    if (snapshots.isEmpty()) {
                        Text(
                            text = stringResource(R.string.v19_snapshot_empty),
                            color = FlowTextDim,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            snapshots.forEach { snap ->
                                val isRenaming = renamingId == snap.id
                                val summary = remember(snap.id, snap.state) {
                                    buildList {
                                        snap.state.lutKey?.let { add(it.uppercase()) }
                                        if (snap.state.effectId != "none") add(snap.state.effectId.uppercase())
                                        if (snap.state.layers.isNotEmpty()) add("${snap.state.layers.size}L")
                                        if (!snap.state.border.isNone) add(snap.state.border.frameStyle.label.uppercase())
                                    }.joinToString(" · ").ifBlank { "BASE" }
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .glassControl(shape = RoundedCornerShape(12.dp), tint = GlassTint.CONTROL)
                                        .clickable(enabled = !isRenaming) { onRestore(snap) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                ) {
                                    if (isRenaming) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            BasicTextField(
                                                value = renameText,
                                                onValueChange = { renameText = it },
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.bodySmall.copy(
                                                    color = FlowText,
                                                    fontSize = 12.sp,
                                                ),
                                                cursorBrush = SolidColor(FlowCream),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(FlowElevated)
                                                    .border(1.dp, FlowCream.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                            )
                                            Text(
                                                text = stringResource(R.string.save),
                                                color = FlowCream,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable {
                                                        val trimmed = renameText.trim()
                                                        if (trimmed.isNotEmpty()) onRename(snap, trimmed)
                                                        renamingId = null
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                            Text(
                                                text = "✕",
                                                color = FlowTextDim,
                                                fontSize = 11.sp,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { renamingId = null }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                            )
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = snap.name,
                                                    color = FlowText,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = summary,
                                                    color = FlowTextDim,
                                                    fontFamily = FlowMono,
                                                    fontSize = 9.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Text(
                                                text = stringResource(R.string.v19_snapshot_rename),
                                                color = FlowTextDim,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 8.sp,
                                                letterSpacing = 0.5.sp,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable {
                                                        renamingId = snap.id
                                                        renameText = snap.name
                                                    }
                                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                            )
                                            Text(
                                                text = "✕",
                                                color = FlowTextDim,
                                                fontSize = 11.sp,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { onDelete(snap) }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportRecipeDialog(
    onPickFile: () -> Unit,
    onImportCode: (String) -> Unit,
    onDismiss: () -> Unit,
    backdrop: Bitmap? = null,
) {
    var codeInput by remember { mutableStateOf("") }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(0.90f),
            contentAlignment = Alignment.Center,
        ) {
            com.zyon.flow.ui.theme.FrostedPanel(
                backdrop = backdrop,
                shape = RoundedCornerShape(22.dp),
                frost = com.zyon.flow.ui.theme.Frost.MEDIUM,
                padding = PaddingValues(18.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.v19_recipe_import_title),
                        color = FlowText,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 12.sp,
                        letterSpacing = 1.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.v19_recipe_import_hint),
                        color = FlowTextDim,
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 10.sp,
                    )
                    Spacer(Modifier.height(12.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .glassControl(shape = RoundedCornerShape(12.dp), tint = GlassTint.ACTIVE)
                            .clickable(onClick = onPickFile)
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.v19_recipe_import_file),
                            color = FlowCream,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    androidx.compose.material3.OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it },
                        maxLines = 4,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.v19_recipe_code_placeholder),
                                color = FlowTextDim,
                                fontSize = 11.sp,
                            )
                        },
                        colors = androidx.compose.material3.TextFieldDefaults.colors(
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            color = FlowTextDim,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        val canImport = codeInput.isNotBlank()
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (canImport) FlowCream else FlowElevated)
                                .clickable(enabled = canImport) { onImportCode(codeInput) }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.v19_recipe_import_apply),
                                color = if (canImport) FlowBlack else FlowTextDim,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareRecipeDialog(
    recipe: Recipe,
    onExportFile: () -> Unit,
    onCopyCode: () -> Unit,
    onShowQr: () -> Unit,
    onDismiss: () -> Unit,
    backdrop: Bitmap? = null,
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(0.88f),
            contentAlignment = Alignment.Center,
        ) {
            com.zyon.flow.ui.theme.FrostedPanel(
                backdrop = backdrop,
                shape = RoundedCornerShape(22.dp),
                frost = com.zyon.flow.ui.theme.Frost.MEDIUM,
                padding = PaddingValues(18.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.v19_recipe_share_title),
                                color = FlowText,
                                style = MaterialTheme.typography.labelMedium,
                                fontSize = 12.sp,
                                letterSpacing = 1.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${recipe.name} · ${stringResource(R.string.v19_recipe_share_subtitle)}",
                                color = FlowTextDim,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = "✕",
                            color = FlowTextDim,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    ShareOptionRow(
                        title = stringResource(R.string.v19_recipe_export_file),
                        subtitle = stringResource(R.string.v19_recipe_export_file_hint),
                        badge = "FILE",
                        onClick = onExportFile,
                    )
                    Spacer(Modifier.height(8.dp))
                    ShareOptionRow(
                        title = stringResource(R.string.v19_recipe_copy_code),
                        subtitle = stringResource(R.string.v19_recipe_copy_code_hint),
                        badge = "FLOW1",
                        onClick = onCopyCode,
                    )
                    Spacer(Modifier.height(8.dp))
                    ShareOptionRow(
                        title = stringResource(R.string.v19_recipe_show_qr),
                        subtitle = stringResource(R.string.v19_recipe_show_qr_hint),
                        badge = "QR",
                        onClick = onShowQr,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareOptionRow(
    title: String,
    subtitle: String,
    badge: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glassControl(shape = RoundedCornerShape(14.dp), tint = GlassTint.CONTROL)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(FlowCream.copy(alpha = 0.14f))
                .border(1.dp, FlowCream.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
        ) {
            Text(
                text = badge,
                color = FlowCream,
                fontFamily = FlowMono,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = FlowText,
                style = MaterialTheme.typography.labelMedium,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = FlowTextDim,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun RecipeQrDialog(
    recipe: Recipe,
    onExportFile: () -> Unit,
    onCopyCode: () -> Unit,
    onDismiss: () -> Unit,
    backdrop: Bitmap? = null,
) {
    var qrState by remember(recipe.id) { mutableStateOf<Pair<Boolean, Bitmap?>>(false to null) }

    LaunchedEffect(recipe) {
        val bmp = withContext(Dispatchers.Default) {
            val code = RecipeShare.encodeCompactCode(recipe)
            val matrix = RecipeShare.generateQrMatrix(code)
            matrix?.let { RecipeShare.renderQrBitmap(it, 512) }
        }
        qrState = true to bmp
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(0.88f),
            contentAlignment = Alignment.Center,
        ) {
            com.zyon.flow.ui.theme.FrostedPanel(
                backdrop = backdrop,
                shape = RoundedCornerShape(22.dp),
                frost = com.zyon.flow.ui.theme.Frost.MEDIUM,
                padding = PaddingValues(18.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.v19_recipe_qr_title),
                        color = FlowText,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 12.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = recipe.name,
                        color = FlowCream,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(14.dp))

                    val (loaded, bmp) = qrState
                    if (!loaded) {
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(FlowElevated),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("···", color = FlowTextDim, fontSize = 16.sp)
                        }
                    } else if (bmp != null) {
                        val qrImg = remember(bmp) { bmp.asImageBitmap() }
                        // Crisp white quiet-zone card with nearest-neighbour FilterQuality.None
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.78f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .padding(14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = qrImg,
                                contentDescription = recipe.name,
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.v19_recipe_qr_hint),
                            color = FlowTextDim,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 10.sp,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .glassControl(shape = RoundedCornerShape(14.dp), tint = GlassTint.CONTROL)
                                .padding(16.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.v19_recipe_qr_too_large),
                                color = FlowTextDim,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MiniChip(
                                label = stringResource(R.string.v19_recipe_copy_code),
                                enabled = true,
                                active = true,
                                onClick = onCopyCode,
                            )
                            MiniChip(
                                label = stringResource(R.string.v19_recipe_export_file),
                                enabled = true,
                                onClick = onExportFile,
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        if (bmp != null) {
                            Text(
                                text = stringResource(R.string.v19_recipe_copy_code),
                                color = FlowCream,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onCopyCode)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(FlowCream)
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.v19_close),
                                color = FlowBlack,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IntensityRow(value: Float, onChange: (Float) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.effects_intensity),
            fontFamily = FlowMono,
            fontSize = 10.sp,
            letterSpacing = 1.sp,
            color = FlowOutline,
            modifier = Modifier.width(82.dp),
        )
        androidx.compose.material3.Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = FlowCream,
                activeTrackColor = FlowPrimaryTrack,
                inactiveTrackColor = FlowRaised,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${(value * 100).toInt()}",
            fontFamily = FlowMono,
            fontSize = 11.sp,
            color = FlowText,
            textAlign = TextAlign.End,
            modifier = Modifier.width(30.dp),
        )
    }
}

// ---------------------------------------------------------------- top bar & dock chrome

@Composable
private fun LiquidGlassScope.ZoomGlassPill(
    zoomState: FloatState,
    onCycleZoom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val zoomed by remember { derivedStateOf { zoomState.floatValue > 1.02f } }
    val zoomLabel by remember {
        derivedStateOf {
            val z = zoomState.floatValue
            when {
                z <= 1.02f -> "1x"
                kotlin.math.abs(z - kotlin.math.round(z)) < 0.05f -> "${kotlin.math.round(z).toInt()}x"
                else -> String.format(java.util.Locale.US, "%.1fx", z)
            }
        }
    }
    LiquidGlassPill(
        onClick = onCycleZoom,
        active = zoomed,
        height = 32.dp,
        tint = if (zoomed) {
            FlowLiquidGlassDefaults.ActiveControlTint
        } else {
            FlowLiquidGlassDefaults.ControlTint
        },
        appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 4.dp),
        modifier = modifier,
    ) {
        Text(
            text = zoomLabel,
            color = if (zoomed) FlowCream else FlowText,
            fontFamily = FlowMono,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun LiquidGlassScope.EditorTopChrome(
    canUndo: Boolean,
    canRedo: Boolean,
    hasPhoto: Boolean,
    compareMode: Boolean,
    layersActive: Boolean,
    hasLayers: Boolean,
    hasSnapshots: Boolean,
    canExport: Boolean,
    leftGroup: LiquidGlassGroup,
    rightGroup: LiquidGlassGroup,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleCompare: () -> Unit,
    onToggleLayers: () -> Unit,
    onOpenSnapshots: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LiquidGlassIconButton(
            onClick = onBack,
            size = 40.dp,
            tint = FlowLiquidGlassDefaults.ControlTint,
            group = leftGroup,
            appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
        ) {
            CloseGlyph(tint = FlowText)
        }

        LiquidGlassBar(
            height = 40.dp,
            cornerRadius = 20.dp,
            tint = FlowLiquidGlassDefaults.ControlTint,
            group = leftGroup,
            appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
            contentPadding = PaddingValues(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
        ) {
            TopBarUtilityAction(
                enabled = canUndo,
                active = false,
                onClick = onUndo,
            ) {
                Text(
                    text = "↶",
                    color = if (canUndo) FlowText else FlowOutline.copy(alpha = 0.42f),
                    fontSize = 15.sp,
                )
            }
            TopBarUtilityAction(
                enabled = canRedo,
                active = false,
                onClick = onRedo,
            ) {
                Text(
                    text = "↷",
                    color = if (canRedo) FlowText else FlowOutline.copy(alpha = 0.42f),
                    fontSize = 15.sp,
                )
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .width(1.dp)
                    .height(16.dp)
                    .background(FlowGlassRimTop.copy(alpha = 0.16f)),
            )

            TopBarUtilityAction(
                enabled = hasPhoto,
                active = compareMode,
                onClick = onToggleCompare,
            ) {
                CompareGlyph(
                    tint = when {
                        !hasPhoto -> FlowOutline.copy(alpha = 0.42f)
                        compareMode -> FlowCream
                        else -> FlowText
                    },
                )
            }

            TopBarUtilityAction(
                enabled = hasPhoto,
                active = layersActive,
                hasBadge = hasLayers,
                onClick = onToggleLayers,
            ) {
                LayersGlyph(
                    tint = when {
                        !hasPhoto -> FlowOutline.copy(alpha = 0.42f)
                        layersActive -> FlowCream
                        else -> FlowText
                    },
                )
            }

            TopBarUtilityAction(
                enabled = hasPhoto,
                active = false,
                hasBadge = hasSnapshots,
                onClick = onOpenSnapshots,
            ) {
                SnapshotsGlyph(
                    tint = if (hasPhoto) FlowText else FlowOutline.copy(alpha = 0.42f),
                )
            }
        }

        Spacer(Modifier.weight(1f))

        LiquidGlassIconButton(
            onClick = onShare,
            enabled = canExport,
            size = 40.dp,
            tint = FlowLiquidGlassDefaults.ControlTint,
            group = rightGroup,
            appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
        ) {
            ShareGlyph(
                tint = if (canExport) FlowText else FlowOutline.copy(alpha = 0.45f),
            )
        }

        LiquidGlassPill(
            onClick = onExport,
            enabled = canExport,
            active = canExport,
            height = 40.dp,
            tint = FlowLiquidGlassDefaults.PrimaryActionTint,
            group = rightGroup,
            appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
            contentPadding = PaddingValues(horizontal = 15.dp, vertical = 8.dp),
        ) {
            Text(
                text = stringResource(R.string.save),
                color = if (canExport) FlowCream else FlowOutline,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun LiquidGlassScope.EditorBottomDock(
    selected: Int,
    trayExpanded: Boolean,
    activeModes: Set<Int>,
    splitActive: Boolean,
    group: LiquidGlassGroup,
    onSelect: (Int) -> Unit,
    onToggleSplit: () -> Unit,
    onImport: () -> Unit,
    onToggleTray: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chevronRotation = animateFloatAsState(
        targetValue = if (trayExpanded) 0f else 180f,
        animationSpec = LiquidMotion.IndicatorSpring,
        label = "trayChevron",
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModeBar(
            selected = selected,
            trayExpanded = trayExpanded,
            activeModes = activeModes,
            splitActive = splitActive,
            group = group,
            onSelect = onSelect,
            onToggleSplit = onToggleSplit,
            onImport = onImport,
            modifier = Modifier.weight(1f),
        )

        LiquidGlassIconButton(
            onClick = onToggleTray,
            size = 50.dp,
            active = !trayExpanded,
            tint = if (!trayExpanded) {
                FlowLiquidGlassDefaults.ActiveControlTint
            } else {
                FlowLiquidGlassDefaults.DockTint
            },
            group = group,
            appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
        ) {
            ChevronGlyph(
                tint = if (!trayExpanded) FlowCream else FlowText,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation.value },
            )
        }
    }
}

private val TopBarActiveRimBrush = Brush.verticalGradient(
    listOf(
        FlowGlassRimTop.copy(alpha = 0.42f),
        FlowGlassRimBottom.copy(alpha = 0.14f),
    ),
)

private val ModePillShape = RoundedCornerShape(18.dp)

private val ModeExpandedRimBrush = Brush.verticalGradient(
    listOf(
        FlowGlassRimTop.copy(alpha = 0.44f),
        FlowGlassRimBottom.copy(alpha = 0.16f),
    ),
)

private val ModeCollapsedRimBrush = Brush.verticalGradient(
    listOf(
        FlowGlassRimTop.copy(alpha = 0.24f),
        FlowGlassRimBottom.copy(alpha = 0.08f),
    ),
)

@Composable
private fun TopBarUtilityAction(
    enabled: Boolean,
    active: Boolean,
    hasBadge: Boolean = false,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 0.90f, maxRimBoost = 0.25f)
    val activeBg by animateColorAsState(
        targetValue = if (active) Color.White.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = LiquidMotion.expandSpec(),
        label = "topBarUtilityBg",
    )
    Box(
        modifier = Modifier
            .size(32.dp)
            .graphicsLayer {
                scaleX = if (enabled) press.scale else 1f
                scaleY = if (enabled) press.scale else 1f
            }
            .clip(CircleShape)
            .background(activeBg)
            .then(
                if (active) {
                    Modifier.border(
                        width = 0.8.dp,
                        brush = TopBarActiveRimBrush,
                        shape = CircleShape,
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
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
        if (hasBadge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 5.dp)
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(FlowCream),
            )
        }
    }
}

// ---------------------------------------------------------------- mode bar

@Composable
private fun LiquidGlassScope.ModeBar(
    selected: Int,
    trayExpanded: Boolean,
    activeModes: Set<Int>,
    splitActive: Boolean,
    group: LiquidGlassGroup,
    onSelect: (Int) -> Unit,
    onToggleSplit: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassBar(
        modifier = modifier,
        height = 56.dp,
        cornerRadius = 28.dp,
        tint = FlowLiquidGlassDefaults.DockTint,
        group = group,
        appearance = FlowLiquidGlassDefaults.EditorChromeAppearance,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.Start,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Spacer(Modifier.width(4.dp))
            ModeItem(stringResource(R.string.mode_cubes), selected == 0, trayExpanded, 0 in activeModes, { CubeGlyph(if (selected == 0) FlowCream else FlowTextDim) }) { onSelect(0) }
            ModeItem(stringResource(R.string.mode_effects), selected == 1, trayExpanded, 1 in activeModes, { SparkGlyph(if (selected == 1) FlowCream else FlowTextDim) }) { onSelect(1) }
            ModeItem(stringResource(R.string.mode_adjust), selected == 2, trayExpanded, 2 in activeModes, { SlidersGlyph(if (selected == 2) FlowCream else FlowTextDim) }) { onSelect(2) }
            ModeItem(stringResource(R.string.mode_curves), selected == 3, trayExpanded, 3 in activeModes, { CurveGlyph(if (selected == 3) FlowCream else FlowTextDim) }) { onSelect(3) }
            ModeItem(stringResource(R.string.mode_hsl), selected == 4, trayExpanded, 4 in activeModes, { HslGlyph(if (selected == 4) FlowCream else FlowTextDim) }) { onSelect(4) }
            ModeItem(stringResource(R.string.mode_text), selected == 5, trayExpanded, 5 in activeModes, { TextGlyph(if (selected == 5) FlowCream else FlowTextDim) }) { onSelect(5) }
            ModeItem(stringResource(R.string.mode_sticker), selected == 6, trayExpanded, 6 in activeModes, { StickerGlyph(if (selected == 6) FlowCream else FlowTextDim) }) { onSelect(6) }
            ModeItem(stringResource(R.string.mode_layers), selected == 7, trayExpanded, 7 in activeModes, { LayersGlyph(if (selected == 7) FlowCream else FlowTextDim) }) { onSelect(7) }
            ModeItem(stringResource(R.string.mode_crop), selected == 8, trayExpanded, 8 in activeModes, { CropGlyph(if (selected == 8) FlowCream else FlowTextDim) }) { onSelect(8) }
            ModeItem(stringResource(R.string.mode_border), selected == 9, trayExpanded, 9 in activeModes, { BorderGlyph(if (selected == 9) FlowCream else FlowTextDim) }) { onSelect(9) }
            ModeItem(stringResource(R.string.mode_recipe), selected == 10, trayExpanded, false, { StarGlyph(if (selected == 10) FlowCream else FlowTextDim) }) { onSelect(10) }
            ModeItem(stringResource(R.string.mode_split), splitActive, true, splitActive, { SplitGlyph(if (splitActive) FlowCream else FlowTextDim) }) { onToggleSplit() }
            ModeItem(stringResource(R.string.mode_import), false, false, false, { PlusGlyph2(FlowTextDim) }) { onImport() }
            Spacer(Modifier.width(4.dp))
        }
    }
}

@Composable
private fun ModeItem(
    label: String,
    active: Boolean,
    trayExpanded: Boolean,
    hasEdits: Boolean = false,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 0.92f, maxRimBoost = 0.25f)
    val lensAlpha by animateFloatAsState(
        targetValue = when {
            active && trayExpanded -> 0.16f
            active -> 0.09f
            else -> 0f
        },
        animationSpec = LiquidMotion.IndicatorSpring,
        label = "modeLensAlpha",
    )
    val labelColor by animateColorAsState(
        targetValue = if (active) FlowCream else FlowTextDim,
        animationSpec = LiquidMotion.expandSpec(),
        label = "modeLabelColor",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .clip(ModePillShape)
            .background(Color.White.copy(alpha = lensAlpha))
            .then(
                if (active) {
                    Modifier.border(
                        width = 0.8.dp,
                        brush = if (trayExpanded) ModeExpandedRimBrush else ModeCollapsedRimBrush,
                        shape = ModePillShape,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            letterSpacing = 0.3.sp,
            color = labelColor,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
        Box(
            modifier = Modifier.height(5.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            if (hasEdits) {
                Box(
                    modifier = Modifier
                        .size(3.5.dp)
                        .clip(CircleShape)
                        .background(if (active) FlowCream else FlowCream.copy(alpha = 0.78f)),
                )
            }
        }
    }
}

// ---------------------------------------------------------------- glyphs

@Composable
private fun CubeGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.09f
        drawRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(s * 0.12f, s * 0.12f),
            size = androidx.compose.ui.geometry.Size(s * 0.76f, s * 0.76f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
        )
        drawRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(s * 0.32f, s * 0.32f),
            size = androidx.compose.ui.geometry.Size(s * 0.36f, s * 0.36f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
        )
    }
}

@Composable
private fun SlidersGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.09f
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.12f, s * 0.34f),
            androidx.compose.ui.geometry.Offset(s * 0.88f, s * 0.34f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.12f, s * 0.68f),
            androidx.compose.ui.geometry.Offset(s * 0.88f, s * 0.68f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawCircle(tint, radius = s * 0.11f, center = androidx.compose.ui.geometry.Offset(s * 0.34f, s * 0.34f))
        drawCircle(tint, radius = s * 0.11f, center = androidx.compose.ui.geometry.Offset(s * 0.66f, s * 0.68f))
    }
}

@Composable
private fun CropGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.09f
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.26f, s * 0.08f),
            androidx.compose.ui.geometry.Offset(s * 0.26f, s * 0.74f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.08f, s * 0.26f),
            androidx.compose.ui.geometry.Offset(s * 0.74f, s * 0.26f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.74f, s * 0.26f),
            androidx.compose.ui.geometry.Offset(s * 0.74f, s * 0.92f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.26f, s * 0.74f),
            androidx.compose.ui.geometry.Offset(s * 0.92f, s * 0.74f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun StarGlyph(tint: Color) {
    Box(
        Modifier
            .size(18.dp)
            .drawWithCache {
                val s = size.minDimension
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s * 0.5f, s * 0.1f)
                    lineTo(s * 0.61f, s * 0.39f)
                    lineTo(s * 0.92f, s * 0.39f)
                    lineTo(s * 0.67f, s * 0.58f)
                    lineTo(s * 0.76f, s * 0.88f)
                    lineTo(s * 0.5f, s * 0.7f)
                    lineTo(s * 0.24f, s * 0.88f)
                    lineTo(s * 0.33f, s * 0.58f)
                    lineTo(s * 0.08f, s * 0.39f)
                    lineTo(s * 0.39f, s * 0.39f)
                    close()
                }
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = s * 0.09f,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                )
                onDrawBehind {
                    drawPath(path = path, color = tint, style = stroke)
                }
            },
    )
}

@Composable
private fun PlusGlyph2(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.1f
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.5f, s * 0.16f),
            androidx.compose.ui.geometry.Offset(s * 0.5f, s * 0.84f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.16f, s * 0.5f),
            androidx.compose.ui.geometry.Offset(s * 0.84f, s * 0.5f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun CompareGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(16.dp)) {
        val s = size.minDimension
        val w = s * 0.095f
        drawRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(s * 0.12f, s * 0.18f),
            size = androidx.compose.ui.geometry.Size(s * 0.76f, s * 0.64f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
        )
        drawRect(
            color = tint.copy(alpha = 0.28f),
            topLeft = androidx.compose.ui.geometry.Offset(s * 0.12f, s * 0.18f),
            size = androidx.compose.ui.geometry.Size(s * 0.38f, s * 0.64f),
        )
        drawLine(
            tint,
            androidx.compose.ui.geometry.Offset(s * 0.50f, s * 0.08f),
            androidx.compose.ui.geometry.Offset(s * 0.50f, s * 0.92f),
            strokeWidth = w * 1.1f,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun ShareGlyph(tint: Color) {
    Box(
        Modifier
            .size(15.dp)
            .drawWithCache {
                val s = size.minDimension
                val w = s * 0.105f
                val tray = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s * 0.14f, s * 0.56f)
                    lineTo(s * 0.14f, s * 0.86f)
                    lineTo(s * 0.86f, s * 0.86f)
                    lineTo(s * 0.86f, s * 0.56f)
                }
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = w,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                )
                onDrawBehind {
                    drawPath(tray, tint, style = stroke)
                    drawLine(
                        tint,
                        androidx.compose.ui.geometry.Offset(s * 0.50f, s * 0.66f),
                        androidx.compose.ui.geometry.Offset(s * 0.50f, s * 0.14f),
                        strokeWidth = w,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                    drawLine(
                        tint,
                        androidx.compose.ui.geometry.Offset(s * 0.50f, s * 0.14f),
                        androidx.compose.ui.geometry.Offset(s * 0.28f, s * 0.36f),
                        strokeWidth = w,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                    drawLine(
                        tint,
                        androidx.compose.ui.geometry.Offset(s * 0.50f, s * 0.14f),
                        androidx.compose.ui.geometry.Offset(s * 0.72f, s * 0.36f),
                        strokeWidth = w,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                }
            },
    )
}

@Composable
private fun ChevronGlyph(tint: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(16.dp)
            .drawWithCache {
                val s = size.minDimension
                val w = s * 0.11f
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s * 0.20f, s * 0.36f)
                    lineTo(s * 0.50f, s * 0.68f)
                    lineTo(s * 0.80f, s * 0.36f)
                }
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = w,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                )
                onDrawBehind {
                    drawPath(p, tint, style = stroke)
                }
            },
    )
}

// ---------------------------------------------------------------- panels

/** Small action chip used inside the adjust & effects panel headers. */
@Composable
private fun MiniChip(
    label: String,
    enabled: Boolean,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 0.94f)
    val tint = when {
        active -> GlassTint.ACTIVE
        enabled -> GlassTint.CONTROL
        else -> GlassTint.PANEL
    }
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = if (enabled) press.scale else 1f
                scaleY = if (enabled) press.scale else 1f
            }
            .glassControl(
                shape = RoundedCornerShape(999.dp),
                tint = tint,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 11.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            color = when {
                active -> FlowCream
                enabled -> FlowText
                else -> FlowTextDim.copy(alpha = 0.5f)
            },
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            letterSpacing = 0.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun AdjustPanel(
    adjust: Adjustments,
    colorGrading: com.zyon.flow.edit.ColorGrading? = null,
    showWheels: Boolean = false,
    onToggleWheels: () -> Unit = {},
    onColorGradingChange: (com.zyon.flow.edit.ColorGrading) -> Unit = {},
    maskActive: Boolean = false,
    hasMaskContent: Boolean = false,
    onToggleAdjustMask: () -> Unit = {},
    bins: IntArray?,
    rgb: RgbHistogram? = null,
    clipping: Pair<Float, Float>,
    comparing: Boolean = false,
    onChange: (Adjustments) -> Unit,
    onAutoTone: () -> Unit,
    onCompare: () -> Unit,
    onReset: () -> Unit,
    previewBitmap: Bitmap? = null,
) {
    val canReset = !adjust.isNeutral() || (colorGrading != null && !colorGrading.isIdentity)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .verticalScroll(rememberScrollState())
            .padding(top = 6.dp, bottom = 4.dp),
    ) {
        ScopeHistogramCard(
            bins = bins,
            clipping = clipping,
            rgb = rgb,
            previewBitmap = previewBitmap,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MiniChip(stringResource(R.string.auto_tone), true, onClick = onAutoTone)
            if (colorGrading != null) {
                MiniChip(
                    label = stringResource(R.string.grading_wheels_chip),
                    enabled = true,
                    active = showWheels || !colorGrading.isIdentity,
                    onClick = onToggleWheels,
                )
            }
            MiniChip(
                label = stringResource(R.string.effects_mask),
                enabled = true,
                active = maskActive && hasMaskContent,
                onClick = onToggleAdjustMask,
            )
            MiniChip(stringResource(R.string.compare_toggle), true, active = comparing, onClick = onCompare)
            Spacer(Modifier.weight(1f))
            MiniChip(stringResource(R.string.adjust_reset), enabled = canReset, onClick = onReset)
        }

        AnimatedVisibility(
            visible = showWheels && colorGrading != null,
            enter = expandVertically(LiquidMotion.expandSpec()) +
                fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = shrinkVertically(LiquidMotion.collapseSpec()) +
                fadeOut(tween(130)),
        ) {
            if (colorGrading != null) {
                ColorWheelsPanel(
                    grading = colorGrading,
                    onChange = onColorGradingChange,
                )
            }
        }

        AdjustRow(stringResource(R.string.adj_exposure), adjust.exposure) { onChange(adjust.copy(exposure = it)) }
        AdjustRow(stringResource(R.string.adj_contrast), adjust.contrast) { onChange(adjust.copy(contrast = it)) }
        AdjustRow(stringResource(R.string.adj_highlights), adjust.highlights) { onChange(adjust.copy(highlights = it)) }
        AdjustRow(stringResource(R.string.adj_shadows), adjust.shadows) { onChange(adjust.copy(shadows = it)) }
        AdjustRow(stringResource(R.string.adj_whites), adjust.whites) { onChange(adjust.copy(whites = it)) }
        AdjustRow(stringResource(R.string.adj_blacks), adjust.blacks) { onChange(adjust.copy(blacks = it)) }
        AdjustRow(stringResource(R.string.adj_saturation), adjust.saturation) { onChange(adjust.copy(saturation = it)) }
        AdjustRow(stringResource(R.string.adj_vibrance), adjust.vibrance) { onChange(adjust.copy(vibrance = it)) }
        AdjustRow(stringResource(R.string.adj_warmth), adjust.warmth) { onChange(adjust.copy(warmth = it)) }
        AdjustRow(stringResource(R.string.adj_hue), adjust.hueShift) { onChange(adjust.copy(hueShift = it)) }
        AdjustRow(stringResource(R.string.adj_dehaze), adjust.dehaze) { onChange(adjust.copy(dehaze = it)) }
        UnitAdjustRow(stringResource(R.string.adj_fade), adjust.fade) { onChange(adjust.copy(fade = it)) }
        UnitAdjustRow(stringResource(R.string.adj_vignette), adjust.vignette) { onChange(adjust.copy(vignette = it)) }
        UnitAdjustRow(stringResource(R.string.adj_grain), adjust.grain) { onChange(adjust.copy(grain = it)) }
        AnalogGrainSliders(adjust = adjust, onChange = onChange)
        UnitAdjustRow(stringResource(R.string.adj_sharpen), adjust.sharpen) { onChange(adjust.copy(sharpen = it)) }
        UnitAdjustRow(stringResource(R.string.adj_sharpen_mask), adjust.sharpenMask) { onChange(adjust.copy(sharpenMask = it)) }
        UnitAdjustRow(stringResource(R.string.adj_denoise_luma), adjust.denoiseLuma) { onChange(adjust.copy(denoiseLuma = it)) }
        UnitAdjustRow(stringResource(R.string.adj_denoise_colour), adjust.denoiseColour) { onChange(adjust.copy(denoiseColour = it)) }
        UnitAdjustRow(stringResource(R.string.adj_texture), adjust.texture) { onChange(adjust.copy(texture = it)) }
        UnitAdjustRow(stringResource(R.string.adj_clarity), adjust.clarity) { onChange(adjust.copy(clarity = it)) }
    }
}

@Composable
private fun SparkGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.085f
        val c = androidx.compose.ui.geometry.Offset(s * 0.5f, s * 0.5f)
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.5f, s * 0.06f),
            androidx.compose.ui.geometry.Offset(s * 0.5f, s * 0.94f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.06f, s * 0.5f),
            androidx.compose.ui.geometry.Offset(s * 0.94f, s * 0.5f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.2f, s * 0.2f),
            androidx.compose.ui.geometry.Offset(s * 0.8f, s * 0.8f),
            strokeWidth = w * 0.8f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.8f, s * 0.2f),
            androidx.compose.ui.geometry.Offset(s * 0.2f, s * 0.8f),
            strokeWidth = w * 0.8f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawCircle(tint, radius = s * 0.1f, center = c)
    }
}


/** Compute the rendered image bounds in canvas coordinates (ContentScale.Fit + zoom/pan). */
private fun computeImageRect(
    canvasSize: androidx.compose.ui.unit.IntSize,
    bitmap: Bitmap?,
    zoom: Float = 1f,
    panX: Float = 0f,
    panY: Float = 0f,
): androidx.compose.ui.geometry.Rect {
    if (bitmap == null || canvasSize.width <= 0 || canvasSize.height <= 0 ||
        bitmap.width <= 0 || bitmap.height <= 0
    ) {
        return androidx.compose.ui.geometry.Rect.Zero
    }
    val z = zoom.coerceAtLeast(0.01f)
    val baseScale = minOf(
        canvasSize.width.toFloat() / bitmap.width,
        canvasSize.height.toFloat() / bitmap.height,
    )
    val dw = bitmap.width * baseScale * z
    val dh = bitmap.height * baseScale * z
    val cx = canvasSize.width / 2f + panX
    val cy = canvasSize.height / 2f + panY
    return androidx.compose.ui.geometry.Rect(
        left = cx - dw / 2f,
        top = cy - dh / 2f,
        right = cx + dw / 2f,
        bottom = cy + dh / 2f,
    )
}

/** Map a touch point (ContentScale.Fit + canvas zoom/pan) to normalised image coordinates. */
private fun deviceToImage(
    pos: Offset,
    box: androidx.compose.ui.unit.IntSize,
    bitmap: Bitmap?,
    zoom: Float = 1f,
    panX: Float = 0f,
    panY: Float = 0f,
): Offset? {
    if (bitmap == null || box.width == 0 || box.height == 0 || bitmap.width == 0 || bitmap.height == 0) return null
    val z = zoom.coerceAtLeast(0.01f)
    val cx = box.width / 2f
    val cy = box.height / 2f
    // Invert the graphicsLayer(scale = zoom, translation = pan) applied around the box centre.
    val unzoomedX = (pos.x - cx - panX) / z + cx
    val unzoomedY = (pos.y - cy - panY) / z + cy
    val scale = minOf(
        box.width.toFloat() / bitmap.width,
        box.height.toFloat() / bitmap.height,
    )
    val dw = bitmap.width * scale
    val dh = bitmap.height * scale
    val ox = (box.width - dw) / 2f
    val oy = (box.height - dh) / 2f
    val nx = (unzoomedX - ox) / dw
    val ny = (unzoomedY - oy) / dh
    if (nx < 0f || nx > 1f || ny < 0f || ny > 1f) return null
    return Offset(nx, ny)
}

@Composable
private fun CurveGlyph(tint: Color) {
    Box(
        Modifier
            .size(18.dp)
            .drawWithCache {
                val s = size.minDimension
                val w = s * 0.09f
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s * 0.1f, s * 0.9f)
                    cubicTo(s * 0.35f, s * 0.9f, s * 0.4f, s * 0.1f, s * 0.9f, s * 0.1f)
                }
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = w,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                )
                onDrawBehind {
                    drawPath(p, tint, style = stroke)
                }
            },
    )
}

@Composable
private fun BorderGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.075f
        drawRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(s * 0.1f, s * 0.1f),
            size = androidx.compose.ui.geometry.Size(s * 0.8f, s * 0.8f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w * 2.2f),
        )
        drawRect(
            color = tint.copy(alpha = 0.45f),
            topLeft = androidx.compose.ui.geometry.Offset(s * 0.34f, s * 0.34f),
            size = androidx.compose.ui.geometry.Size(s * 0.32f, s * 0.32f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
        )
    }
}

private val HSL_GLYPH_COLORS = arrayOf(
    Color(0xFFE04B4B), Color(0xFFE08A3C), Color(0xFFD9C43C), Color(0xFF4CAF50),
    Color(0xFF3CB8C0), Color(0xFF4A7BD0), Color(0xFF8E5BD0), Color(0xFFD050A8),
)

@Composable
private fun HslGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val cx = s / 2f
        val cy = s / 2f
        val r = s * 0.36f
        val topLeft = androidx.compose.ui.geometry.Offset(cx - r, cy - r)
        val arcSize = androidx.compose.ui.geometry.Size(r * 2, r * 2)
        val sweep = 360f / HSL_GLYPH_COLORS.size + 2f
        for (i in HSL_GLYPH_COLORS.indices) {
            val a0 = (i / HSL_GLYPH_COLORS.size.toFloat()) * 360f
            drawArc(
                color = HSL_GLYPH_COLORS[i],
                startAngle = a0,
                sweepAngle = sweep,
                useCenter = true,
                topLeft = topLeft,
                size = arcSize,
            )
        }
        drawCircle(
            color = Color.Black.copy(alpha = 0.75f),
            radius = r * 0.42f,
            center = androidx.compose.ui.geometry.Offset(cx, cy),
        )
        drawCircle(
            color = tint,
            radius = r * 0.42f,
            center = androidx.compose.ui.geometry.Offset(cx, cy),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = s * 0.06f),
        )
    }
}

@Composable
private fun SplitGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.085f
        drawRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(s * 0.1f, s * 0.16f),
            size = androidx.compose.ui.geometry.Size(s * 0.8f, s * 0.68f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
        )
        drawLine(
            tint,
            androidx.compose.ui.geometry.Offset(s * 0.5f, s * 0.16f),
            androidx.compose.ui.geometry.Offset(s * 0.5f, s * 0.84f),
            strokeWidth = w * 2f,
        )
    }
}

@Composable
private fun TextGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.085f
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.16f, s * 0.22f),
            androidx.compose.ui.geometry.Offset(s * 0.84f, s * 0.22f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.5f, s * 0.22f),
            androidx.compose.ui.geometry.Offset(s * 0.5f, s * 0.82f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint, androidx.compose.ui.geometry.Offset(s * 0.34f, s * 0.82f),
            androidx.compose.ui.geometry.Offset(s * 0.66f, s * 0.82f),
            strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun LayersGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.075f
        // three stacked planes, offset: the classic layers mark
        repeat(3) { i ->
            val y = s * (0.28f + i * 0.22f)
            drawLine(
                tint,
                androidx.compose.ui.geometry.Offset(s * 0.5f, y),
                androidx.compose.ui.geometry.Offset(s * 0.88f, y + s * 0.11f),
                strokeWidth = w,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            drawLine(
                tint,
                androidx.compose.ui.geometry.Offset(s * 0.5f, y),
                androidx.compose.ui.geometry.Offset(s * 0.12f, y + s * 0.11f),
                strokeWidth = w,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            drawLine(
                tint,
                androidx.compose.ui.geometry.Offset(s * 0.12f, y + s * 0.11f),
                androidx.compose.ui.geometry.Offset(s * 0.5f, y + s * 0.22f),
                strokeWidth = w,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
            drawLine(
                tint,
                androidx.compose.ui.geometry.Offset(s * 0.88f, y + s * 0.11f),
                androidx.compose.ui.geometry.Offset(s * 0.5f, y + s * 0.22f),
                strokeWidth = w,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun StickerGlyph(tint: Color) {
    Box(
        Modifier
            .size(18.dp)
            .drawWithCache {
                val s = size.minDimension
                val w = s * 0.075f
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(s * 0.5f, s * 0.1f)
                    lineTo(s * 0.6f, s * 0.4f)
                    lineTo(s * 0.9f, s * 0.4f)
                    lineTo(s * 0.65f, s * 0.58f)
                    lineTo(s * 0.74f, s * 0.9f)
                    lineTo(s * 0.5f, s * 0.7f)
                    lineTo(s * 0.26f, s * 0.9f)
                    lineTo(s * 0.35f, s * 0.58f)
                    lineTo(s * 0.1f, s * 0.4f)
                    lineTo(s * 0.4f, s * 0.4f)
                    close()
                }
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = w,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                )
                onDrawBehind {
                    drawPath(path, tint, style = stroke)
                }
            },
    )
}

private sealed class OverlayDragTarget {
    data class BaseText(val id: Long) : OverlayDragTarget()
    data class BaseSticker(val id: Long) : OverlayDragTarget()
    data class LayerText(val layerId: Long) : OverlayDragTarget()
    data class LayerSticker(val layerId: Long) : OverlayDragTarget()
}

/**
 * Find the movable text/sticker nearest a touch point across BOTH base overlays
 * and visible unlocked TEXT/STICKER layers. Currently selected layer gets first
 * priority, followed by upper layers, then base texts, then base stickers.
 */
private fun hitTestAllOverlays(
    overlays: com.zyon.flow.edit.Overlays,
    layers: List<PhotoLayer>,
    selectedLayerId: Long?,
    nx: Float,
    ny: Float,
): OverlayDragTarget? {
    // Generous radius: fingers are bigger than glyphs.
    val radius = 0.16f

    // 1. Currently selected TEXT or STICKER layer wins if within hit radius.
    if (selectedLayerId != null) {
        val sel = layers.firstOrNull { it.id == selectedLayerId && it.visible && !it.locked }
        if (sel != null) {
            when (sel.content) {
                LayerContent.TEXT -> sel.text?.takeIf { !it.isBlank() }?.let { t ->
                    if (kotlin.math.hypot(t.x - nx, t.y - ny) < radius) {
                        return OverlayDragTarget.LayerText(sel.id)
                    }
                }
                LayerContent.STICKER -> sel.sticker?.takeIf { it.visible }?.let { s ->
                    if (kotlin.math.hypot(s.x - nx, s.y - ny) < radius) {
                        return OverlayDragTarget.LayerSticker(sel.id)
                    }
                }
                else -> {}
            }
        }
    }

    // 2. Any other visible, unlocked TEXT or STICKER layer (top-of-stack first).
    var bestLayer: OverlayDragTarget? = null
    var bestLayerDist = Float.MAX_VALUE
    layers.asReversed().forEach { layer ->
        if (!layer.visible || layer.locked) return@forEach
        when (layer.content) {
            LayerContent.TEXT -> layer.text?.takeIf { !it.isBlank() }?.let { t ->
                val d = kotlin.math.hypot(t.x - nx, t.y - ny)
                if (d < radius && d < bestLayerDist) {
                    bestLayerDist = d
                    bestLayer = OverlayDragTarget.LayerText(layer.id)
                }
            }
            LayerContent.STICKER -> layer.sticker?.takeIf { it.visible }?.let { s ->
                val d = kotlin.math.hypot(s.x - nx, s.y - ny)
                if (d < radius && d < bestLayerDist) {
                    bestLayerDist = d
                    bestLayer = OverlayDragTarget.LayerSticker(layer.id)
                }
            }
            else -> {}
        }
    }
    if (bestLayer != null) return bestLayer

    // 3. Base text overlays.
    var bestText: Long? = null
    var bestTextDist = Float.MAX_VALUE
    overlays.texts.filter { !it.isBlank() }.forEach { t ->
        val d = kotlin.math.hypot(t.x - nx, t.y - ny)
        if (d < radius && d < bestTextDist) {
            bestTextDist = d
            bestText = t.id
        }
    }
    bestText?.let { return OverlayDragTarget.BaseText(it) }

    // 4. Base sticker overlays.
    var bestSticker: Long? = null
    var bestStickerDist = Float.MAX_VALUE
    overlays.stickers.filter { it.visible }.forEach { s ->
        val d = kotlin.math.hypot(s.x - nx, s.y - ny)
        if (d < radius && d < bestStickerDist) {
            bestStickerDist = d
            bestSticker = s.id
        }
    }
    bestSticker?.let { return OverlayDragTarget.BaseSticker(it) }
    return null
}

/** Selection frame drawn around every movable overlay (base & layers) while editing text/stickers. */
@Composable
private fun OverlayHandles(
    overlays: com.zyon.flow.edit.Overlays,
    layers: List<PhotoLayer>,
    selectedTextId: Long?,
    selectedLayerId: Long?,
    canvasSize: androidx.compose.ui.unit.IntSize,
    bitmap: Bitmap?,
    zoomState: FloatState,
    panXState: FloatState,
    panYState: FloatState,
) {
    if (bitmap == null || canvasSize.width == 0 || bitmap.width == 0 || bitmap.height == 0) return
    val scale = minOf(
        canvasSize.width.toFloat() / bitmap.width,
        canvasSize.height.toFloat() / bitmap.height,
    )
    val dw = bitmap.width * scale
    val dh = bitmap.height * scale
    val ox = (canvasSize.width - dw) / 2f
    val oy = (canvasSize.height - dh) / 2f

    androidx.compose.foundation.Canvas(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val z = zoomState.floatValue
                scaleX = z
                scaleY = z
                translationX = panXState.floatValue
                translationY = panYState.floatValue
            },
    ) {
        val selStroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f)
        val idleStroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
        val shadowStroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
        fun marker(x: Float, y: Float, selected: Boolean) {
            val cx = ox + x * dw
            val cy = oy + y * dh
            val r = if (selected) 26f else 20f
            drawCircle(
                color = if (selected) FlowCream else FlowCream.copy(alpha = 0.45f),
                radius = r,
                center = Offset(cx, cy),
                style = if (selected) selStroke else idleStroke,
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.35f),
                radius = r + 1.5f,
                center = Offset(cx, cy),
                style = shadowStroke,
            )
        }
        overlays.texts.forEach {
            if (!it.isBlank()) marker(it.x, it.y, selectedLayerId == null && it.id == selectedTextId)
        }
        overlays.stickers.forEach {
            if (it.visible) marker(it.x, it.y, false)
        }
        layers.forEach { layer ->
            if (!layer.visible || layer.locked) return@forEach
            val isSel = layer.id == selectedLayerId
            when (layer.content) {
                LayerContent.TEXT -> layer.text?.takeIf { !it.isBlank() }?.let { marker(it.x, it.y, isSel) }
                LayerContent.STICKER -> layer.sticker?.takeIf { it.visible }?.let { marker(it.x, it.y, isSel) }
                else -> {}
            }
        }
    }
}

