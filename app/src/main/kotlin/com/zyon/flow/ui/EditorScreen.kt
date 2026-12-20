/**
 * Flow — editor: preset carousel with live photo thumbnails.
 */

package com.zyon.flow.ui

import com.zyon.flow.R

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.zyon.flow.edit.ImageOps
import com.zyon.flow.edit.LayerContent
import com.zyon.flow.edit.Layers
import com.zyon.flow.edit.Lut
import com.zyon.flow.edit.LutEntry
import com.zyon.flow.edit.LutPack
import com.zyon.flow.edit.MaskStore
import com.zyon.flow.edit.CubeIO
import com.zyon.flow.edit.MaskData
import com.zyon.flow.edit.MaskGeometry
import com.zyon.flow.edit.MaskShape
import com.zyon.flow.edit.MaskShapes
import com.zyon.flow.edit.Overlays
import com.zyon.flow.edit.PhotoLayer
import com.zyon.flow.edit.Prefs
import com.zyon.flow.edit.TextLayer
import com.zyon.flow.edit.Transform
import com.zyon.flow.edit.PhotoStore
import com.zyon.flow.edit.hasAnyChange
import com.zyon.flow.edit.maskOverlayBitmap
import com.zyon.flow.edit.Project
import com.zyon.flow.edit.ProjectStore
import com.zyon.flow.edit.Recipe
import com.zyon.flow.edit.RecipeStore
import com.zyon.flow.ui.theme.glass
import com.zyon.flow.ui.theme.glassControl
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowSurface
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREVIEW_MAX = 900
private const val EXPORT_MAX = 3000

@Composable
fun EditorScreen(
    photoUri: Uri?,
    initial: Project?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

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
    var mode by remember { mutableIntStateOf(0) }
    var holdingOriginal by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    /** Which stage the export overlay is reporting, and how far along. */
    var renderStage by remember { mutableStateOf(RenderStage.PREPARING) }
    var renderProgress by remember { mutableStateOf<Float?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    var mask by remember { mutableStateOf(MaskData()) }
    var brushing by remember { mutableStateOf(false) }
    var brushRadius by remember { mutableStateOf(0.10f) }
    var maskVersion by remember { mutableIntStateOf(0) }
    var canvasSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    var splitMode by remember { mutableStateOf(false) }
    var splitFraction by remember { mutableStateOf(0.5f) }
    /** Range-mask controls: luminance band, or hue band. */
    var rangeMin by remember { mutableStateOf(0f) }
    var rangeMax by remember { mutableStateOf(0.45f) }
    var rangeHue by remember { mutableStateOf(30f) }
    var rangeTolerance by remember { mutableStateOf(40f) }
    /** Canvas zoom: 1 = fit, up to 6x. Pinch to change, double-tap to reset. */
    var zoom by remember { mutableStateOf(1f) }
    var panX by remember { mutableStateOf(0f) }
    var panY by remember { mutableStateOf(0f) }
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
    var spotRadius by remember { mutableStateOf(0.045f) }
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
                maskVersion++
                selectedTextId = null
                splitMode = false
                compareMode = false
                brushing = false
                spotMode = false
                rgbHist = null
                fastStage = null
                fastSrc = null
                zoom = 1f
                panX = 0f
                panY = 0f
                thumbs.clear()
                effectThumbs.clear()
                previewSrc = ImageOps.load(context, local, PREVIEW_MAX)
                exportSrc = ImageOps.load(context, local, EXPORT_MAX)
                fastSrc = previewSrc?.let { p ->
                    Bitmap.createScaledBitmap(
                        p,
                        (p.width / 2).coerceAtLeast(1),
                        (p.height / 2).coerceAtLeast(1),
                        true,
                    )
                }
            }
        }
    }

    LaunchedEffect(photoUri) {
        fastStage = null
        fastSrc = null
        zoom = 1f
        panX = 0f
        panY = 0f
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
        }
        val uri = photoUri ?: return@LaunchedEffect
        previewSrc = ImageOps.load(context, uri, PREVIEW_MAX)
        exportSrc = ImageOps.load(context, uri, EXPORT_MAX)
        fastSrc = previewSrc?.let { p ->
            Bitmap.createScaledBitmap(
                p,
                (p.width / 2).coerceAtLeast(1),
                (p.height / 2).coerceAtLeast(1),
                true,
            )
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

    val fastRequests = remember { Channel<EditState>(Channel.CONFLATED) }
    LaunchedEffect(previewSrc, activeLut, layerLuts) {
        val resolver: (String?, Boolean) -> android.graphics.Typeface? = { name, bold ->
            com.zyon.flow.edit.FontStore.typeface(context, name, bold)
        }
        for (requested in fastRequests) {
            val fast = fastSrc ?: continue
            val lut = requested.customLut ?: activeLut
            val m = mask
            val out = withContext(Dispatchers.Default) {
                runCatching {
                    ImageOps.render(fast, requested, lut, m, resolver, withFinish = false, lutResolver = { key -> layerLuts[key] })
                }.getOrNull()
            }
            if (out != null) fastStage = out
        }
    }

    // Layers up to and including the highest active adjustment layer run in the
    // expensive pass (so content layers under an effect/cube get graded too).
    // Content layers strictly above all adjustments stay in the cheap finish tail.
    val lastAdjIdx = state.layers.indexOfLast { it.content.isAdjustment && it.isRenderable }
    val expensiveLayers = if (lastAdjIdx >= 0) state.layers.take(lastAdjIdx + 1) else emptyList()

    // Expensive pass: runs with the exact cube and effect intensities so combining a
    // cube with an effect (or adjustments / crop / stacked cubes) always matches the
    // final export pixel-for-pixel. While dragging, fastRequests updates at half-res
    // in real time and the full-resolution frame lands as soon as the finger stops.
    LaunchedEffect(
        previewSrc,
        activeLut,
        layerLuts,
        state.lutKey,
        state.lutIntensity,
        state.customLut,
        state.effectId,
        state.effectIntensity,
        state.effectParam,
        state.presetId,
        // Vignette, grain and border run in applyFinish so dragging them stays instant.
        state.adjustments.copy(vignette = 0f, grain = 0f),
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
        val src = previewSrc ?: return@LaunchedEffect
        val lut = state.customLut ?: activeLut
        val snapshot = state
        val m = mask
        val resolver: (String?, Boolean) -> android.graphics.Typeface? = { name, bold ->
            com.zyon.flow.edit.FontStore.typeface(context, name, bold)
        }

        fastRequests.trySend(snapshot)

        delay(200)
        lookStage = withContext(Dispatchers.Default) {
            ImageOps.render(src, snapshot, lut, m, resolver, withFinish = false, lutResolver = { key -> layerLuts[key] })
        }
        fastStage = null
    }

    // Cheap tail (vignette, grain, overlays, border), driven by a conflated channel
    // so dragging those controls never cancels in-flight renders.
    val finishRequests = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(Unit) {
        val resolver: (String?, Boolean) -> android.graphics.Typeface? = { name, bold ->
            com.zyon.flow.edit.FontStore.typeface(context, name, bold)
        }
        for (tick in finishRequests) {
            val look = fastStage ?: lookStage ?: continue
            val snapshot = state
            val result = withContext(Dispatchers.Default) {
                ImageOps.applyFinish(look, snapshot, customTypeface = resolver)
            }
            rendered = result
        }
    }

    LaunchedEffect(
        lookStage,
        fastStage,
        state.adjustments.vignette,
        state.adjustments.grain,
        state.overlays,
        state.layers,
        state.border,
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
                    com.zyon.flow.edit.LayerThumbs.render(layer, photo, 120)
                }.getOrNull()?.let { map[layer.id] = it }
            }
            map
        }
        val base = withContext(Dispatchers.Default) {
            runCatching { com.zyon.flow.edit.LayerThumbs.photo(photo, 120) }.getOrNull()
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

    // Rebuild the mask whenever a gradient shape or its geometry changes.
    LaunchedEffect(
        state.maskShape,
        state.maskGeometry,
        state.maskAdditive,
        rangeMin,
        rangeMax,
        rangeHue,
        rangeTolerance,
        previewSrc,
    ) {
        if (state.maskShape == MaskShape.BRUSH) return@LaunchedEffect
        val src = previewSrc ?: return@LaunchedEffect
        withContext(Dispatchers.Default) {
            val add = state.maskAdditive
            when (state.maskShape) {
                MaskShape.LINEAR -> MaskShapes.fillLinear(mask, state.maskGeometry, add)
                MaskShape.RADIAL -> MaskShapes.fillRadial(mask, state.maskGeometry, add)
                MaskShape.LUMA -> MaskShapes.fillLumaRange(mask, src, rangeMin, rangeMax)
                MaskShape.COLOUR -> MaskShapes.fillColourRange(mask, src, rangeHue, rangeTolerance)
                else -> {}
            }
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
                )
            }
            renderStage = RenderStage.WRITING
            renderProgress = 0.82f
            val savedUri = try {
                ImageOps.exportUri(context, out, exportSettings)
            } finally {
                if (out !== src) out.recycle()
            }
            renderProgress = 1f
            currentUri?.let { uri ->
                val id = savedProjectId ?: System.currentTimeMillis().also { savedProjectId = it }
                ProjectStore.upsert(context, Project.from(uri, snapshot, id))
                MaskStore.save(context, id, mask)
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

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowBlack)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // ---- top bar ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .glassControl(shape = CircleShape, tint = GlassTint.CONTROL)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center,
            ) {
                CloseGlyph(tint = FlowText)
            }

            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(18.dp)
                    .background(FlowLine),
            )
            Spacer(Modifier.width(8.dp))

            // undo / redo
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .glassControl(shape = CircleShape, tint = GlassTint.CONTROL)
                    .clickable(enabled = canUndo) {
                        val prev = history.undo() ?: return@clickable
                        replayingHistory = true
                        state = prev
                        canUndo = history.canUndo
                        canRedo = history.canRedo
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "↶",
                    color = if (canUndo) FlowText else FlowTextDim.copy(alpha = 0.3f),
                    fontSize = 15.sp,
                )
            }
            Spacer(Modifier.width(5.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .glassControl(shape = CircleShape, tint = GlassTint.CONTROL)
                    .clickable(enabled = canRedo) {
                        val next = history.redo() ?: return@clickable
                        replayingHistory = true
                        state = next
                        canUndo = history.canUndo
                        canRedo = history.canRedo
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "↷",
                    color = if (canRedo) FlowText else FlowTextDim.copy(alpha = 0.3f),
                    fontSize = 15.sp,
                )
            }
            Spacer(Modifier.width(5.dp))

            // revert every edit, keeping the imported photo
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .glassControl(shape = CircleShape, tint = GlassTint.CONTROL)
                    .clickable(enabled = !state.isPristine) {
                        state = EditState()
                        mask.clear()
                        maskVersion++
                        selectedTextId = null
                        splitMode = false
                        compareMode = false
                        toast = null
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "↺",
                    color = if (state.isPristine) FlowTextDim.copy(alpha = 0.35f) else FlowText,
                    fontSize = 17.sp,
                )
            }

            Spacer(Modifier.weight(1f))
            Text(
                text = stringResource(R.string.save),
                color = if (exportSrc != null && !saving) FlowText else FlowTextDim,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .glassControl(shape = RoundedCornerShape(10.dp))
                    .clickable(enabled = exportSrc != null && !saving) { showExport = true }
                    .padding(horizontal = 13.dp, vertical = 8.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.publish),
                color = if (exportSrc != null && !saving) FlowCream else FlowTextDim,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .glassControl(shape = RoundedCornerShape(10.dp), tint = GlassTint.ACTIVE)
                    .clickable(enabled = exportSrc != null && !saving) { commitShare() }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        // ---- canvas ----
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            val shown = if (holdingOriginal || compareMode) previewSrc else rendered
            if (shown == null) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.no_photo),
                        color = FlowTextDim,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(FlowCream)
                            .clickable {
                                picker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            }
                            .padding(horizontal = 22.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.home_import),
                            color = FlowBlack,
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
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = shown.asImageBitmap(),
                            contentDescription = "Edited photo",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = zoom,
                                    scaleY = zoom,
                                    translationX = panX,
                                    translationY = panY,
                                ),
                        )
                    }

                    // Split compare: the original clipped to the left of the handle.
                    if (splitMode && previewSrc != null) {
                        Image(
                            bitmap = previewSrc!!.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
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

                    // Brush overlay
                    if (brushing && mask.hasContent()) {
                        val ov = remember(maskVersion) { maskOverlayBitmap(mask) }
                        Image(
                            bitmap = ov.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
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
                            zoom = zoom,
                            panX = panX,
                            panY = panY,
                        )
                    }

                    val latestState by rememberUpdatedState(state)
                    val latestFrame by rememberUpdatedState(activeFrame)
                    val latestZoom by rememberUpdatedState(zoom)
                    val latestPanX by rememberUpdatedState(panX)
                    val latestPanY by rememberUpdatedState(panY)
                    val latestBrushRadius by rememberUpdatedState(brushRadius)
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
                                        val next = (zoom * gestureZoom).coerceIn(1f, 6f)
                                        if (next <= 1.02f) {
                                            zoom = 1f
                                            panX = 0f
                                            panY = 0f
                                        } else {
                                            zoom = next
                                            panX += pan.x
                                            panY += pan.y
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
                                        try {
                                            detectDragGestures(
                                                onDragStart = { off ->
                                                    draggingCanvasTool = true
                                                    val n = deviceToImage(off, canvasSize, latestFrame, latestZoom, latestPanX, latestPanY)
                                                    if (n != null) {
                                                        mask.paint(n.x, n.y, latestBrushRadius)
                                                        maskVersion++
                                                        last = off
                                                    }
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    val n = deviceToImage(change.position, canvasSize, latestFrame, latestZoom, latestPanX, latestPanY)
                                                    val prev = last?.let { deviceToImage(it, canvasSize, latestFrame, latestZoom, latestPanX, latestPanY) }
                                                    if (n != null) {
                                                        if (prev != null) {
                                                            mask.stroke(prev.x, prev.y, n.x, n.y, latestBrushRadius)
                                                        } else {
                                                            mask.paint(n.x, n.y, latestBrushRadius)
                                                        }
                                                        maskVersion++
                                                        last = change.position
                                                    }
                                                },
                                                onDragEnd = {
                                                    last = null
                                                    draggingCanvasTool = false
                                                },
                                                onDragCancel = {
                                                    last = null
                                                    draggingCanvasTool = false
                                                },
                                            )
                                        } finally {
                                            draggingCanvasTool = false
                                        }
                                    }

                                    mode == 5 || mode == 6 -> {
                                        // Drag text / stickers (both base overlays AND TEXT/STICKER layers) directly on the frame.
                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val n = deviceToImage(down.position, canvasSize, latestFrame, latestZoom, latestPanX, latestPanY)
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
                                                    val pos = deviceToImage(change.position, canvasSize, latestFrame, latestZoom, latestPanX, latestPanY)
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
                                        // Tapping places a repair patch at that
                                        // point. Coordinates map through ContentScale.Fit
                                        // so letterboxed photos land accurately.
                                        detectTapGestures(
                                            onTap = { offset ->
                                                val n = deviceToImage(offset, canvasSize, latestFrame, latestZoom, latestPanX, latestPanY)
                                                    ?: return@detectTapGestures
                                                val st = latestState
                                                state = st.copy(
                                                    spots = st.spots + com.zyon.flow.edit.SpotRemoval.newSpot(
                                                        x = n.x,
                                                        y = n.y,
                                                        radius = latestSpotRadius,
                                                    ),
                                                )
                                            },
                                        )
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
                                                if (zoom > 1.05f) {
                                                    zoom = 1f
                                                    panX = 0f
                                                    panY = 0f
                                                } else {
                                                    zoom = 2.5f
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
                }
            }
            // Zoom control. Pinch works too, but a visible target is the only
            // way most people will find it.
            if (previewSrc != null) {
                val zoomed = zoom > 1.02f
                val zoomLabel = when {
                    !zoomed -> "1x"
                    kotlin.math.abs(zoom - kotlin.math.round(zoom)) < 0.05f -> "${kotlin.math.round(zoom).toInt()}x"
                    else -> String.format(java.util.Locale.US, "%.1fx", zoom)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 10.dp, end = 12.dp)
                        .glassControl(
                            shape = RoundedCornerShape(10.dp),
                            tint = if (zoomed) GlassTint.ACTIVE else GlassTint.CONTROL,
                        )
                        .clickable {
                            zoom = when {
                                zoom < 1.4f -> 2.5f
                                zoom < 2.9f -> 4f
                                else -> 1f
                            }
                            if (zoom <= 1.02f) {
                                panX = 0f
                                panY = 0f
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = zoomLabel,
                        color = FlowCream,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                        fontWeight = if (zoomed) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }

            // fixed before/after badge
            if (compareMode && previewSrc != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                        .glassControl(shape = RoundedCornerShape(9.dp), tint = GlassTint.ACTIVE)
                        .clickable { compareMode = false }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.compare_original),
                        color = FlowCream,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        letterSpacing = 1.sp,
                    )
                }
            }

            if (holdingOriginal && previewSrc != null) {
                Pill("ORIGINAL", Modifier.align(Alignment.TopCenter).padding(top = 10.dp), filled = false)
            }
            if (toast != null) {
                Pill(toast!!, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), filled = true)
            }
        }

        if (previewSrc != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(FlowSurface),
            ) {
                // resolved outside the lambdas: stringResource is @Composable only
                // A layer is the edit target when one is selected and it is not empty.
        // Everything below reads through these two so the tabs keep working on the
        // base look when nothing is selected.
                val selLayer = Layers.selected(state)
                val editLayer = selLayer?.takeIf { it.content != LayerContent.EMPTY }
                val copiedMsg = stringResource(R.string.look_copied)
                val pastedMsg = stringResource(R.string.look_pasted)

                // Show which layer is being edited whenever a non-base layer is active
                // (Mode 0 has its own cube-stack strip, and Mode 7 is the Layers panel).
                if (editLayer != null && mode != 0 && mode != 7) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(FlowElevated)
                            .padding(horizontal = 16.dp, vertical = 5.dp),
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

                when (mode) {
                    0 -> {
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
                        if (state.lutKey != null || state.customLut != null || cubeLayers.isNotEmpty()) {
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
                                onRemoveLayer = { id -> state = Layers.remove(state, id) },
                            )
                        }

                        if (hasActiveCube) {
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
                                        state = Layers.remove(state, editingCubeLayer.id)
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
                        )
                    }
                    1 -> Column {
                        // Spot removal controls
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
                            onRange = { lo, hi -> rangeMin = lo; rangeMax = hi },
                            onHue = { rangeHue = it },
                            onTolerance = { rangeTolerance = it },
                            onAdditive = { state = state.copy(maskAdditive = it) },
                            onShape = {
                                state = state.copy(maskShape = it, useMask = true)
                                if (it == MaskShape.BRUSH) {
                                    mask.clear()
                                    maskVersion++
                                }
                            },
                            onGeometry = { state = state.copy(maskGeometry = it, useMask = true) },
                        )
                        MaskControls(
                            useMask = state.useMask,
                            brushing = brushing,
                            maskTarget = state.maskTarget,
                            onToggleMask = { state = state.copy(useMask = !state.useMask) },
                            onToggleBrush = {
                                brushing = !brushing
                                if (brushing) {
                                    spotMode = false
                                    state = state.copy(useMask = true)
                                    splitMode = false
                                }
                            },
                            onTargetChange = { state = state.copy(maskTarget = it, useMask = true) },
                            onClear = {
                                mask.clear()
                                maskVersion++
                            },
                            onInvert = {
                                mask.invert()
                                maskVersion++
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
                                state = if (next == null) {
                                    com.zyon.flow.edit.Layers.remove(state, editLayer.id)
                                } else {
                                    com.zyon.flow.edit.Layers.update(state, editLayer.id) {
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
                                state = if (next == null) {
                                    com.zyon.flow.edit.Layers.remove(state, editLayer.id)
                                } else {
                                    com.zyon.flow.edit.Layers.update(state, editLayer.id) {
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
                        onDelete = { state = com.zyon.flow.edit.Layers.remove(state, it) },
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
                    )
                    8 -> CropPanel(transform = state.transform, onChange = { state = state.copy(transform = it) })
                    9 -> BorderPanel(
                        border = state.border,
                        onChange = { state = state.copy(border = it) },
                    )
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
                    )
                }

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

                ModeBar(
                    selected = mode,
                    activeModes = activeModes,
                    splitActive = splitMode,
                    onSelect = { newMode ->
                        mode = newMode
                        // Split belongs to the look views; leaving it on across
                        // an editing tab made the canvas feel stuck.
                        if (newMode in 5..8) splitMode = false
                        // The brush and the repair tool both capture canvas
                        // taps, so both release it when their tab is left.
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
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isFav) FlowCream.copy(alpha = 0.16f) else FlowElevated)
                        .border(
                            1.dp,
                            if (isFav) FlowCream else FlowLine,
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { onToggleFavorite(activeCubeKey) }
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isFav) "★" else "☆",
                        color = if (isFav) FlowCream else FlowTextDim,
                        fontSize = 11.sp,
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
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) FlowCream else FlowElevated)
                    .border(
                        1.dp,
                        if (selected) FlowCream else FlowLine,
                        RoundedCornerShape(8.dp),
                    )
                    .clickable(onClick = onSelectBase)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "$baseLabel$pct",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) FlowBlack else FlowText,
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
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 265.dp)
            .padding(top = 6.dp, bottom = 4.dp),
    ) {
        // Search bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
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

        Spacer(Modifier.height(7.dp))

        // Curated tag chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.height(30.dp),
        ) {
            items(CubeTag.entries, key = { it.name }) { tag ->
                val selected = tag == activeTag
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) FlowCream else Color.Transparent)
                        .border(
                            1.dp,
                            if (selected) FlowCream else FlowLine,
                            RoundedCornerShape(8.dp),
                        )
                        .clickable { onTagChange(tag) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    val tagLabel = if (tag == CubeTag.FAVORITES) {
                        "★ ${stringResource(tag.labelRes).uppercase()}"
                    } else {
                        stringResource(tag.labelRes).uppercase()
                    }
                    Text(
                        text = tagLabel,
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 0.8.sp,
                        fontSize = 9.sp,
                        color = if (selected) FlowBlack else if (tag == CubeTag.FAVORITES && favoriteKeys.isNotEmpty()) FlowCream else FlowTextDim,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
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
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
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
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            letterSpacing = 0.4.sp,
            color = if (selected) FlowText else FlowTextDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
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

@Composable
private fun IntensityRow(value: Float, onChange: (Float) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.effects_intensity),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            letterSpacing = 1.2.sp,
            color = FlowTextDim,
            modifier = Modifier.width(74.dp),
        )
        androidx.compose.material3.Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = FlowCream,
                activeTrackColor = FlowCream.copy(alpha = 0.85f),
                inactiveTrackColor = FlowLine,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "${(value * 100).toInt()}",
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color = FlowCream,
            textAlign = TextAlign.End,
            modifier = Modifier.width(30.dp),
        )
    }
}

// ---------------------------------------------------------------- mode bar

@Composable
private fun ModeBar(
    selected: Int,
    activeModes: Set<Int>,
    splitActive: Boolean,
    onSelect: (Int) -> Unit,
    onToggleSplit: () -> Unit,
    onImport: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .glass(
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
                tint = GlassTint.PANEL,
                elevation = 10.dp,
            )
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Spacer(Modifier.width(6.dp))
        ModeItem(stringResource(R.string.mode_cubes), selected == 0, 0 in activeModes, { CubeGlyph(if (selected == 0) FlowCream else FlowTextDim) }) { onSelect(0) }
        ModeItem(stringResource(R.string.mode_effects), selected == 1, 1 in activeModes, { SparkGlyph(if (selected == 1) FlowCream else FlowTextDim) }) { onSelect(1) }
        ModeItem(stringResource(R.string.mode_adjust), selected == 2, 2 in activeModes, { SlidersGlyph(if (selected == 2) FlowCream else FlowTextDim) }) { onSelect(2) }
        ModeItem(stringResource(R.string.mode_curves), selected == 3, 3 in activeModes, { CurveGlyph(if (selected == 3) FlowCream else FlowTextDim) }) { onSelect(3) }
        ModeItem(stringResource(R.string.mode_hsl), selected == 4, 4 in activeModes, { HslGlyph(if (selected == 4) FlowCream else FlowTextDim) }) { onSelect(4) }
        ModeItem(stringResource(R.string.mode_text), selected == 5, 5 in activeModes, { TextGlyph(if (selected == 5) FlowCream else FlowTextDim) }) { onSelect(5) }
        ModeItem(stringResource(R.string.mode_sticker), selected == 6, 6 in activeModes, { StickerGlyph(if (selected == 6) FlowCream else FlowTextDim) }) { onSelect(6) }
        ModeItem(stringResource(R.string.mode_layers), selected == 7, 7 in activeModes, { LayersGlyph(if (selected == 7) FlowCream else FlowTextDim) }) { onSelect(7) }
        ModeItem(stringResource(R.string.mode_crop), selected == 8, 8 in activeModes, { CropGlyph(if (selected == 8) FlowCream else FlowTextDim) }) { onSelect(8) }
        ModeItem(stringResource(R.string.mode_border), selected == 9, 9 in activeModes, { BorderGlyph(if (selected == 9) FlowCream else FlowTextDim) }) { onSelect(9) }
        ModeItem(stringResource(R.string.mode_recipe), selected == 10, false, { StarGlyph(if (selected == 10) FlowCream else FlowTextDim) }) { onSelect(10) }
        ModeItem(stringResource(R.string.mode_split), splitActive, splitActive, { SplitGlyph(if (splitActive) FlowCream else FlowTextDim) }) { onToggleSplit() }
        ModeItem(stringResource(R.string.mode_import), false, false, { PlusGlyph2(FlowTextDim) }) { onImport() }
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun ModeItem(
    label: String,
    active: Boolean,
    hasEdits: Boolean = false,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp),
    ) {
        Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            letterSpacing = 0.3.sp,
            color = if (active) FlowCream else FlowTextDim,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
        Box(
            modifier = Modifier.height(6.dp),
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
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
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
        drawPath(
            path = path,
            color = tint,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = s * 0.09f,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
    }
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
private fun Pill(text: String, modifier: Modifier = Modifier, filled: Boolean) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (filled) FlowCream else FlowBlack.copy(alpha = 0.7f))
            .padding(horizontal = 11.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            letterSpacing = 1.2.sp,
            color = if (filled) FlowBlack else FlowText,
            fontWeight = FontWeight.SemiBold,
        )
    }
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
    val tint = when {
        active -> GlassTint.ACTIVE
        enabled -> GlassTint.CONTROL
        else -> GlassTint.PANEL
    }
    Box(
        modifier = Modifier
            .glassControl(
                shape = RoundedCornerShape(8.dp),
                tint = tint,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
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
) {
    val canReset = !adjust.isNeutral() || (colorGrading != null && !colorGrading.isIdentity)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .verticalScroll(rememberScrollState())
            .padding(top = 6.dp, bottom = 4.dp),
    ) {
        Histogram(
            bins = bins,
            rgb = rgb,
            clipping = clipping,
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

        if (showWheels && colorGrading != null) {
            ColorWheelsPanel(
                grading = colorGrading,
                onChange = onColorGradingChange,
            )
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
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val w = s * 0.09f
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(s * 0.1f, s * 0.9f)
            cubicTo(s * 0.35f, s * 0.9f, s * 0.4f, s * 0.1f, s * 0.9f, s * 0.1f)
        }
        drawPath(
            p, tint,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = w,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
            ),
        )
    }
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

@Composable
private fun HslGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension
        val cx = s / 2f
        val cy = s / 2f
        val r = s * 0.36f
        val cols = intArrayOf(
            0xFFE04B4B.toInt(), 0xFFE08A3C.toInt(), 0xFFD9C43C.toInt(), 0xFF4CAF50.toInt(),
            0xFF3CB8C0.toInt(), 0xFF4A7BD0.toInt(), 0xFF8E5BD0.toInt(), 0xFFD050A8.toInt(),
        )
        cols.forEachIndexed { i, c ->
            val a0 = (i / cols.size.toFloat()) * 360f
            drawArc(
                color = Color(c),
                startAngle = a0,
                sweepAngle = 360f / cols.size + 2f,
                useCenter = true,
                topLeft = androidx.compose.ui.geometry.Offset(cx - r, cy - r),
                size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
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
    androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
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
        drawPath(
            path, tint,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = w,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
    }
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
    zoom: Float = 1f,
    panX: Float = 0f,
    panY: Float = 0f,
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
            .graphicsLayer(
                scaleX = zoom,
                scaleY = zoom,
                translationX = panX,
                translationY = panY,
            ),
    ) {
        fun marker(x: Float, y: Float, selected: Boolean) {
            val cx = ox + x * dw
            val cy = oy + y * dh
            val r = if (selected) 26f else 20f
            drawCircle(
                color = if (selected) FlowCream else FlowCream.copy(alpha = 0.45f),
                radius = r,
                center = Offset(cx, cy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = if (selected) 3f else 2f),
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.35f),
                radius = r + 1.5f,
                center = Offset(cx, cy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f),
            )
        }
        overlays.texts.filter { !it.isBlank() }.forEach {
            marker(it.x, it.y, selectedLayerId == null && it.id == selectedTextId)
        }
        overlays.stickers.filter { it.visible }.forEach {
            marker(it.x, it.y, false)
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

