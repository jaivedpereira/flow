/**
 * Flow — project serialisation v2.
 *
 * Everything the editor can change is persisted: cubes, effects, curves, HSL,
 * border, geometry, and the brush mask (stored as a PNG beside the photo).
 * Masks are 192x144, so a project costs ~30 KB of mask, not megabytes.
 */

package com.zyon.flow.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Project(
    val id: Long,
    val photoUri: String,
    val lutKey: String?,
    val lutIntensity: Float,
    val effectId: String,
    val effectIntensity: Float,
    val effectParam: Float,
    val presetId: String,
    val exposure: Float,
    val contrast: Float,
    val saturation: Float,
    val warmth: Float,
    val fade: Float,
    val vignette: Float,
    val grain: Float,
    val grainSize: Float = 0.5f,
    val grainRoughness: Float = 0.5f,
    val grainColor: Float = 0f,
    val grainShadows: Float = 0.5f,
    val sharpen: Float,
    val texture: Float = 0f,
    val clarity: Float,
    val highlights: Float,
    val shadows: Float,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val dehaze: Float = 0f,
    val denoiseColour: Float = 0f,
    val denoiseLuma: Float = 0f,
    val sharpenMask: Float = 0f,
    val perspectiveV: Float = 0f,
    val perspectiveH: Float = 0f,
    val spotsJson: String = "[]",
    val vibrance: Float,
    val hueShift: Float,
    val rotation: Int,
    val flipH: Boolean,
    val straighten: Float,
    val aspect: Float?,
    val curvesJson: String,
    val hslJson: String,
    val borderWidth: Float,
    val borderColor: Int,
    val borderRounded: Float,
    val borderFrameStyle: String = FrameStyle.CLEAN.id,
    val borderShowLutName: Boolean = false,
    val useMask: Boolean,
    /** User layer stack, encoded as JSON. Empty for projects made before layers. */
    val layersJson: String = "[]",
    /** Starred by the user, shown under the Favourites filter. */
    val favorite: Boolean = false,
    val updatedAt: Long,
    val splitShadow: Float = 0f,
    val splitHighlight: Float = 0f,
    val colorGradingJson: String = "",
    val maskTarget: String = MaskTarget.EFFECT.name,
) {
    fun toState(): EditState = EditState(
        presetId = presetId,
        lutKey = lutKey,
        lutIntensity = lutIntensity,
        effectId = effectId,
        effectIntensity = effectIntensity,
        effectParam = effectParam,
        adjustments = Adjustments(
            exposure = exposure,
            contrast = contrast,
            saturation = saturation,
            warmth = warmth,
            fade = fade,
            vignette = vignette,
            grain = grain,
            grainSize = grainSize,
            grainRoughness = grainRoughness,
            grainColor = grainColor,
            grainShadows = grainShadows,
            sharpen = sharpen,
            texture = texture,
            clarity = clarity,
            highlights = highlights,
            shadows = shadows,
            whites = whites,
            blacks = blacks,
            dehaze = dehaze,
            denoiseColour = denoiseColour,
            denoiseLuma = denoiseLuma,
            sharpenMask = sharpenMask,
            vibrance = vibrance,
            hueShift = hueShift,
        ),
        splitShadow = splitShadow,
        splitHighlight = splitHighlight,
        colorGrading = ColorGrading.decode(colorGradingJson),
        transform = Transform(
            rotation = rotation,
            flipH = flipH,
            straighten = straighten,
            aspect = aspect,
            perspectiveV = perspectiveV,
            perspectiveH = perspectiveH,
        ),
        spots = com.zyon.flow.edit.SpotCodec.decode(spotsJson),
        curves = CurveCodec.decodeCurves(curvesJson),
        hsl = CurveCodec.decodeHsl(hslJson),
        border = Border(
            width = borderWidth,
            color = borderColor,
            rounded = borderRounded,
            frameStyle = FrameStyle.fromId(borderFrameStyle),
            showLutName = borderShowLutName,
        ),
        useMask = useMask,
        maskTarget = runCatching { MaskTarget.valueOf(maskTarget) }.getOrDefault(MaskTarget.EFFECT),
        layers = LayerCodec.decode(layersJson),
    )

    fun uri(): Uri = Uri.parse(photoUri)

    /** Compact cube / effect / preset pill shown on library cards. */
    fun lookTag(): String? {
        if (!lutKey.isNullOrBlank()) return lutKey.uppercase()
        val extraCube = runCatching {
            LayerCodec.decode(layersJson).firstOrNull {
                it.content == LayerContent.CUBE && !it.lutKey.isNullOrBlank()
            }?.lutKey
        }.getOrNull()
        if (!extraCube.isNullOrBlank()) return extraCube.uppercase()
        if (effectId != "none") return effectId.uppercase()
        if (presetId != "original") return presetId.uppercase()
        return null
    }

    companion object {
        /**
         * Re-saving an edited project must not clear its star. The editor builds a
         * fresh Project and knows nothing about the library flags, so the star is
         * carried through here.
         */
        private val favoriteCache = HashMap<Long, Boolean>()

        private fun favoriteOfId(id: Long): Boolean = favoriteCache[id] ?: false

        fun rememberFavorites(projects: List<Project>) {
            favoriteCache.clear()
            projects.forEach { favoriteCache[it.id] = it.favorite }
        }

        fun from(uri: Uri, state: EditState, id: Long = System.currentTimeMillis()): Project = Project(
            id = id,
            photoUri = uri.toString(),
            lutKey = state.lutKey,
            lutIntensity = state.lutIntensity,
            effectId = state.effectId,
            effectIntensity = state.effectIntensity,
            effectParam = state.effectParam,
            presetId = state.presetId,
            exposure = state.adjustments.exposure,
            contrast = state.adjustments.contrast,
            saturation = state.adjustments.saturation,
            warmth = state.adjustments.warmth,
            fade = state.adjustments.fade,
            vignette = state.adjustments.vignette,
            grain = state.adjustments.grain,
            grainSize = state.adjustments.grainSize,
            grainRoughness = state.adjustments.grainRoughness,
            grainColor = state.adjustments.grainColor,
            grainShadows = state.adjustments.grainShadows,
            sharpen = state.adjustments.sharpen,
            texture = state.adjustments.texture,
            clarity = state.adjustments.clarity,
            highlights = state.adjustments.highlights,
            shadows = state.adjustments.shadows,
            whites = state.adjustments.whites,
            blacks = state.adjustments.blacks,
            dehaze = state.adjustments.dehaze,
            denoiseColour = state.adjustments.denoiseColour,
            denoiseLuma = state.adjustments.denoiseLuma,
            sharpenMask = state.adjustments.sharpenMask,
            perspectiveV = state.transform.perspectiveV,
            perspectiveH = state.transform.perspectiveH,
            spotsJson = com.zyon.flow.edit.SpotCodec.encode(state.spots),
            vibrance = state.adjustments.vibrance,
            hueShift = state.adjustments.hueShift,
            rotation = state.transform.rotation,
            flipH = state.transform.flipH,
            straighten = state.transform.straighten,
            aspect = state.transform.aspect,
            curvesJson = CurveCodec.encodeCurves(state.curves),
            hslJson = CurveCodec.encodeHsl(state.hsl),
            borderWidth = state.border.width,
            borderColor = state.border.color,
            borderRounded = state.border.rounded,
            borderFrameStyle = state.border.frameStyle.id,
            borderShowLutName = state.border.showLutName,
            useMask = state.useMask,
            layersJson = LayerCodec.encode(state.layers),
            favorite = favoriteOfId(id),
            updatedAt = System.currentTimeMillis(),
            splitShadow = state.splitShadow,
            splitHighlight = state.splitHighlight,
            colorGradingJson = ColorGrading.encode(state.colorGrading),
            maskTarget = state.maskTarget.name,
        )
    }
}

/** JSON codecs for the structured pieces, kept out of the data class. */
object CurveCodec {

    fun encodeCurves(c: Curves): String = JSONObject().apply {
        put("m", curve(c.master))
        put("r", curve(c.red))
        put("g", curve(c.green))
        put("b", curve(c.blue))
    }.toString()

    private fun curve(c: Curve): JSONArray = JSONArray().apply {
        c.points.forEach { p -> put(JSONArray().put(p.x.toDouble()).put(p.y.toDouble())) }
    }

    fun decodeCurves(json: String?): Curves {
        if (json.isNullOrBlank()) return Curves()
        return runCatching {
            val o = JSONObject(json)
            Curves(
                master = curveOf(o.optJSONArray("m")),
                red = curveOf(o.optJSONArray("r")),
                green = curveOf(o.optJSONArray("g")),
                blue = curveOf(o.optJSONArray("b")),
            )
        }.getOrDefault(Curves())
    }

    private fun curveOf(arr: JSONArray?): Curve {
        if (arr == null || arr.length() < 2) return Curve()
        val pts = (0 until arr.length()).mapNotNull { i ->
            val p = arr.optJSONArray(i) ?: return@mapNotNull null
            CurvePoint(p.optDouble(0, 0.0).toFloat(), p.optDouble(1, 0.0).toFloat())
        }
        return if (pts.size >= 2) Curve(pts) else Curve()
    }

    fun encodeHsl(h: Hsl): String = JSONObject().apply {
        h.shifts.forEach { (band, s) ->
            if (!s.isNeutral) {
                put(
                    band.name,
                    JSONObject().apply {
                        put("h", s.hue.toDouble())
                        put("s", s.saturation.toDouble())
                        put("l", s.luminance.toDouble())
                    },
                )
            }
        }
    }.toString()

    fun decodeHsl(json: String?): Hsl {
        if (json.isNullOrBlank() || json == "{}") return Hsl()
        return runCatching {
            val o = JSONObject(json)
            val map = mutableMapOf<HslBand, HslShift>()
            HslBand.entries.forEach { band ->
                o.optJSONObject(band.name)?.let { s ->
                    map[band] = HslShift(
                        hue = s.optDouble("h", 0.0).toFloat(),
                        saturation = s.optDouble("s", 0.0).toFloat(),
                        luminance = s.optDouble("l", 0.0).toFloat(),
                    )
                }
            }
            Hsl(map)
        }.getOrDefault(Hsl())
    }
}

object ProjectStore {
    private const val PREFS = "flow_projects"
    private const val KEY = "projects"

    fun load(context: Context): List<Project> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val seenIds = HashSet<Long>()
            (0 until arr.length()).map { i ->
                val p = project(arr.getJSONObject(i))
                var id = p.id
                if (id == 0L || !seenIds.add(id)) {
                    id = System.currentTimeMillis() + i + 1L
                    while (!seenIds.add(id)) id++
                    p.copy(id = id)
                } else {
                    p
                }
            }
        }.getOrDefault(emptyList()).sortedByDescending { it.updatedAt }
    }

    internal fun fromJson(o: JSONObject): Project = project(o)

    internal fun toJson(p: Project): JSONObject = projectToJson(p)

    private fun project(o: JSONObject): Project = Project(
        id = o.getLong("id"),
        photoUri = o.getString("photoUri"),
        lutKey = if (o.isNull("lutKey")) null else o.optString("lutKey", "").ifBlank { null },
        lutIntensity = o.optDouble("lutIntensity", 1.0).toFloat(),
        effectId = o.optString("effectId", "none"),
        effectIntensity = o.optDouble("effectIntensity", 1.0).toFloat(),
        effectParam = o.optDouble("effectParam", 0.5).toFloat(),
        presetId = o.optString("presetId", "original"),
        exposure = o.optDouble("exposure", 0.0).toFloat(),
        contrast = o.optDouble("contrast", 0.0).toFloat(),
        saturation = o.optDouble("saturation", 0.0).toFloat(),
        warmth = o.optDouble("warmth", 0.0).toFloat(),
        fade = o.optDouble("fade", 0.0).toFloat(),
        vignette = o.optDouble("vignette", 0.0).toFloat(),
        grain = o.optDouble("grain", 0.0).toFloat(),
        grainSize = o.optDouble("grainSize", 0.5).toFloat(),
        grainRoughness = o.optDouble("grainRoughness", 0.5).toFloat(),
        grainColor = o.optDouble("grainColor", 0.0).toFloat(),
        grainShadows = o.optDouble("grainShadows", 0.5).toFloat(),
        sharpen = o.optDouble("sharpen", 0.0).toFloat(),
        texture = o.optDouble("texture", 0.0).toFloat(),
        clarity = o.optDouble("clarity", 0.0).toFloat(),
        highlights = o.optDouble("highlights", 0.0).toFloat(),
        shadows = o.optDouble("shadows", 0.0).toFloat(),
        whites = o.optDouble("whites", 0.0).toFloat(),
        blacks = o.optDouble("blacks", 0.0).toFloat(),
        dehaze = o.optDouble("dehaze", 0.0).toFloat(),
        denoiseColour = o.optDouble("denoiseColour", 0.0).toFloat(),
        denoiseLuma = o.optDouble("denoiseLuma", 0.0).toFloat(),
        sharpenMask = o.optDouble("sharpenMask", 0.0).toFloat(),
        perspectiveV = o.optDouble("perspectiveV", 0.0).toFloat(),
        perspectiveH = o.optDouble("perspectiveH", 0.0).toFloat(),
        spotsJson = o.optString("spotsJson", "[]"),
        vibrance = o.optDouble("vibrance", 0.0).toFloat(),
        hueShift = o.optDouble("hueShift", 0.0).toFloat(),
        rotation = o.optInt("rotation", 0),
        flipH = o.optBoolean("flipH", false),
        straighten = o.optDouble("straighten", 0.0).toFloat(),
        aspect = if (o.isNull("aspect")) null else o.optDouble("aspect", 1.0).toFloat(),
        curvesJson = o.optString("curves", ""),
        hslJson = o.optString("hsl", ""),
        borderWidth = o.optDouble("borderWidth", 0.0).toFloat(),
        borderColor = o.optInt("borderColor", 0xFFFFFFFF.toInt()),
        borderRounded = o.optDouble("borderRounded", 0.0).toFloat(),
        borderFrameStyle = o.optString("borderFrameStyle", FrameStyle.CLEAN.id),
        borderShowLutName = o.optBoolean("borderShowLutName", false),
        useMask = o.optBoolean("useMask", false),
        layersJson = o.optString("layersJson", "[]"),
        favorite = o.optBoolean("favorite", false),
        updatedAt = o.optLong("updatedAt", 0L),
        splitShadow = o.optDouble("splitShadow", 0.0).toFloat(),
        splitHighlight = o.optDouble("splitHighlight", 0.0).toFloat(),
        colorGradingJson = o.optString("colorGrading", ""),
        maskTarget = o.optString("maskTarget", MaskTarget.EFFECT.name),
    )

    private fun projectToJson(p: Project): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("photoUri", p.photoUri)
        put("lutKey", p.lutKey ?: JSONObject.NULL)
        put("lutIntensity", p.lutIntensity.toDouble())
        put("effectId", p.effectId)
        put("effectIntensity", p.effectIntensity.toDouble())
        put("effectParam", p.effectParam.toDouble())
        put("presetId", p.presetId)
        put("exposure", p.exposure.toDouble())
        put("contrast", p.contrast.toDouble())
        put("saturation", p.saturation.toDouble())
        put("warmth", p.warmth.toDouble())
        put("fade", p.fade.toDouble())
        put("vignette", p.vignette.toDouble())
        put("grain", p.grain.toDouble())
        put("grainSize", p.grainSize.toDouble())
        put("grainRoughness", p.grainRoughness.toDouble())
        put("grainColor", p.grainColor.toDouble())
        put("grainShadows", p.grainShadows.toDouble())
        put("sharpen", p.sharpen.toDouble())
        put("texture", p.texture.toDouble())
        put("clarity", p.clarity.toDouble())
        put("highlights", p.highlights.toDouble())
        put("shadows", p.shadows.toDouble())
        put("whites", p.whites.toDouble())
        put("blacks", p.blacks.toDouble())
        put("dehaze", p.dehaze.toDouble())
        put("denoiseColour", p.denoiseColour.toDouble())
        put("denoiseLuma", p.denoiseLuma.toDouble())
        put("sharpenMask", p.sharpenMask.toDouble())
        put("perspectiveV", p.perspectiveV.toDouble())
        put("perspectiveH", p.perspectiveH.toDouble())
        put("spotsJson", p.spotsJson)
        put("vibrance", p.vibrance.toDouble())
        put("hueShift", p.hueShift.toDouble())
        put("rotation", p.rotation)
        put("flipH", p.flipH)
        put("straighten", p.straighten.toDouble())
        put("aspect", p.aspect?.toDouble() ?: JSONObject.NULL)
        put("curves", p.curvesJson)
        put("hsl", p.hslJson)
        put("borderWidth", p.borderWidth.toDouble())
        put("borderColor", p.borderColor)
        put("borderRounded", p.borderRounded.toDouble())
        put("borderFrameStyle", p.borderFrameStyle)
        put("borderShowLutName", p.borderShowLutName)
        put("useMask", p.useMask)
        put("layersJson", p.layersJson)
        put("favorite", p.favorite)
        put("updatedAt", p.updatedAt)
        put("splitShadow", p.splitShadow.toDouble())
        put("splitHighlight", p.splitHighlight.toDouble())
        put("colorGrading", p.colorGradingJson)
        put("maskTarget", p.maskTarget)
    }

    fun save(context: Context, projects: List<Project>) {
        val arr = JSONArray()
        projects.forEach { p -> arr.put(projectToJson(p)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }

    fun upsert(context: Context, project: Project): List<Project> {
        val current = load(context)
        val next = (current.filterNot { it.id == project.id || it.photoUri == project.photoUri } + project)
            .sortedByDescending { it.updatedAt }
        save(context, next)
        Project.rememberFavorites(next)
        return next
    }

    /** Star or unstar a photo without touching anything else. */
    fun toggleFavorite(context: Context, id: Long): List<Project> {
        val next = load(context).map { if (it.id == id) it.copy(favorite = !it.favorite) else it }
        save(context, next)
        Project.rememberFavorites(next)
        return next
    }

    /**
     * Duplicate an existing project with its own private photo copy and brush mask,
     * so both versions can be edited or deleted independently.
     */
    suspend fun duplicate(context: Context, project: Project): List<Project>? {
        val copiedUri = PhotoStore.duplicate(context, project.photoUri) ?: return null
        val current = load(context)
        var newId = System.currentTimeMillis()
        while (current.any { it.id == newId }) newId++
        MaskStore.copy(context, project.id, newId)
        val duplicatedLayersJson = runCatching {
            val layers = LayerCodec.decode(project.layersJson)
            if (layers.none { !it.maskId.isNullOrBlank() }) {
                project.layersJson
            } else {
                val remapped = layers.map { layer ->
                    val oldMaskId = layer.maskId
                    if (oldMaskId.isNullOrBlank()) {
                        layer
                    } else {
                        val freshMaskId = "${newId}_${layer.id}"
                        MaskStore.copyById(context, oldMaskId, freshMaskId)
                        layer.copy(maskId = freshMaskId)
                    }
                }
                LayerCodec.encode(remapped)
            }
        }.getOrDefault(project.layersJson)
        val copy = project.copy(
            id = newId,
            photoUri = copiedUri.toString(),
            layersJson = duplicatedLayersJson,
            favorite = false,
            updatedAt = System.currentTimeMillis(),
        )
        val next = (current + copy).sortedByDescending { it.updatedAt }
        save(context, next)
        Project.rememberFavorites(next)
        return next
    }

    fun remove(context: Context, id: Long): List<Project> {
        val current = load(context)
        current.firstOrNull { it.id == id }?.let { removed ->
            runCatching {
                LayerCodec.decode(removed.layersJson).forEach { layer ->
                    layer.maskId?.takeIf { it.isNotBlank() }?.let { MaskStore.deleteById(context, it) }
                }
            }
        }
        MaskStore.delete(context, id)
        AlbumStore.pruneProject(context, id)
        val next = current.filterNot { it.id == id }
        save(context, next)
        Project.rememberFavorites(next)
        return next
    }
}

/** Brush masks live beside the photos, one PNG per project id (plus `layer_<maskId>.png` for per-layer masks). */
object MaskStore {
    private fun dir(context: Context): File =
        File(context.filesDir, "masks").apply { mkdirs() }

    private fun file(context: Context, id: Long): File = File(dir(context), "$id.png")

    private fun layerFile(context: Context, maskId: String): File {
        val safe = maskId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        return File(dir(context), "layer_$safe.png")
    }

    fun save(context: Context, id: Long, mask: MaskData) {
        saveToFile(file(context, id), mask)
    }

    fun load(context: Context, id: Long): MaskData? = loadFromFile(file(context, id))

    fun saveById(context: Context, maskId: String, mask: MaskData) {
        if (maskId.isBlank()) return
        saveToFile(layerFile(context, maskId), mask)
    }

    fun loadById(context: Context, maskId: String): MaskData? {
        if (maskId.isBlank()) return null
        return loadFromFile(layerFile(context, maskId))
    }

    fun deleteById(context: Context, maskId: String) {
        if (maskId.isBlank()) return
        runCatching { layerFile(context, maskId).delete() }
    }

    fun copyById(context: Context, fromMaskId: String, toMaskId: String) {
        if (fromMaskId.isBlank() || toMaskId.isBlank()) return
        runCatching {
            val src = layerFile(context, fromMaskId)
            if (src.exists()) src.copyTo(layerFile(context, toMaskId), overwrite = true)
        }
    }

    private fun saveToFile(target: File, mask: MaskData) {
        if (!mask.hasContent()) {
            runCatching { target.delete() }
            return
        }
        runCatching {
            val w = mask.width
            val h = mask.height
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val px = IntArray(w * h)
            for (i in px.indices) {
                val v = (mask.values[i].coerceIn(0f, 1f) * 255f).toInt()
                px[i] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)
            target.outputStream().use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bmp.recycle()
        }
    }

    private fun loadFromFile(f: File): MaskData? {
        if (!f.exists()) return null
        return runCatching {
            val bmp = BitmapFactory.decodeFile(f.absolutePath) ?: return null
            val mask = MaskData(bmp.width, bmp.height)
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            var any = false
            for (i in px.indices) {
                val v = ((px[i] shr 16) and 0xFF) / 255f
                mask.values[i] = v
                if (v > 0.002f) any = true
            }
            mask.setHasContent(any)
            bmp.recycle()
            mask
        }.getOrNull()
    }

    fun copy(context: Context, fromId: Long, toId: Long) {
        runCatching {
            val src = file(context, fromId)
            if (src.exists()) src.copyTo(file(context, toId), overwrite = true)
        }
    }

    fun folderSize(context: Context): Long =
        dir(context).listFiles()?.sumOf { it.length() } ?: 0L

    fun delete(context: Context, id: Long) {
        runCatching { file(context, id).delete() }
    }
}
