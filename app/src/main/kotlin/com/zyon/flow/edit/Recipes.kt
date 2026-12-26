/**
 * Flow — saved recipes: a complete, reusable look (cubes, stacked layers,
 * effects, tone adjustments, curves, HSL, split tone and border).
 * Stored locally as JSON in SharedPreferences; never leaves the device.
 */

package com.zyon.flow.edit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

data class Recipe(
    val id: Long = System.currentTimeMillis(),
    val name: String,
    val presetId: String = "original",
    val lutKey: String? = null,
    val lutIntensity: Float = 1f,
    val effectId: String = "none",
    val effectIntensity: Float = 1f,
    val effectParam: Float = 0.5f,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val fade: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val grainSize: Float = 0.5f,
    val grainRoughness: Float = 0.5f,
    val grainColor: Float = 0f,
    val grainShadows: Float = 0.5f,
    val sharpen: Float = 0f,
    val texture: Float = 0f,
    val clarity: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val dehaze: Float = 0f,
    val denoiseColour: Float = 0f,
    val denoiseLuma: Float = 0f,
    val sharpenMask: Float = 0f,
    val vibrance: Float = 0f,
    val hueShift: Float = 0f,
    val splitShadow: Float = 0f,
    val splitHighlight: Float = 0f,
    val colorGradingJson: String = "",
    val curvesJson: String = "",
    val hslJson: String = "",
    val borderWidth: Float = 0f,
    val borderColor: Int = 0xFFFFFFFF.toInt(),
    val borderRounded: Float = 0f,
    val frameStyle: String = FrameStyle.CLEAN.id,
    val showLutName: Boolean = false,
    /** Serialised adjustment layers (stacked cubes, colour grades, effects). */
    val layersJson: String = "[]",
) {
    /** Build a fresh [EditState] for batch processing or previewing from scratch. */
    fun toState(): EditState = applyTo(EditState())

    /**
     * Apply this saved look onto [target], keeping the photo's own geometry,
     * spots, mask and text/sticker overlays intact.
     */
    fun applyTo(target: EditState): EditState {
        val contentLayers = target.layers.filter { !it.content.isAdjustment }
        val recipeAdjLayers = LayerCodec.decode(layersJson)
            .filter { it.content.isAdjustment }
            .mapIndexed { idx, layer ->
                // Fresh IDs avoid collisions with any existing content layers.
                layer.copy(id = System.nanoTime() + idx + 1L)
            }
        return target.copy(
            presetId = presetId,
            lutKey = lutKey,
            lutIntensity = lutIntensity,
            customLut = null,
            customLutName = null,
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
            curves = CurveCodec.decodeCurves(curvesJson),
            hsl = CurveCodec.decodeHsl(hslJson),
            border = Border(
                width = borderWidth,
                color = borderColor,
                rounded = borderRounded,
                frameStyle = FrameStyle.fromId(frameStyle),
                showLutName = showLutName,
            ),
            layers = recipeAdjLayers + contentLayers,
            selectedLayerId = null,
        )
    }

    /** Short primary badge shown on the recipe tile (cube code, effect, or look initials). */
    fun badgeText(): String {
        if (!lutKey.isNullOrBlank()) return lutKey.uppercase().take(4)
        val extraCube = LayerCodec.decode(layersJson).firstOrNull {
            it.content == LayerContent.CUBE && !it.lutKey.isNullOrBlank()
        }
        if (extraCube != null) return extraCube.lutKey!!.uppercase().take(4)
        if (effectId != "none") return effectId.uppercase().take(4)
        if (presetId != "original") return presetId.uppercase().take(4)
        return name.trim().take(2).uppercase().ifBlank { "LK" }
    }

    /** Compact tag summary shown under the badge (e.g. "+2 CUBES · FX"). */
    fun summaryNote(): String {
        val parts = ArrayList<String>(3)
        val adjLayers = LayerCodec.decode(layersJson)
        val extraCubes = adjLayers.count { it.content == LayerContent.CUBE && !it.lutKey.isNullOrBlank() }
        if (!lutKey.isNullOrBlank() && extraCubes > 0) {
            parts += "${1 + extraCubes} LUTs"
        } else if (extraCubes > 0) {
            parts += "$extraCubes LUT"
        } else if (!lutKey.isNullOrBlank()) {
            parts += "LUT"
        }
        if (effectId != "none" || adjLayers.any { it.content == LayerContent.EFFECT && it.effectId != "none" }) {
            parts += "FX"
        }
        if (!CurveCodec.decodeCurves(curvesJson).isIdentity) parts += "CRV"
        if (!CurveCodec.decodeHsl(hslJson).isIdentity) parts += "HSL"
        if (!ColorGrading.decode(colorGradingJson).isIdentity) parts += "GRD"
        return parts.take(3).joinToString(" · ")
    }

    /**
     * Serialise this recipe to a [JSONObject].
     * When [compact] is true, fields equal to their default value are omitted so
     * compact share codes and QR payloads stay as small as possible.
     */
    fun toJson(compact: Boolean = false): JSONObject = JSONObject().apply {
        if (!compact) put("id", id)
        put("name", name)

        fun putFloat(key: String, value: Float, default: Float = 0f) {
            if (!compact || abs(value - default) > 1e-4f) put(key, value.toDouble())
        }

        if (!compact || presetId != "original") put("presetId", presetId)
        if (!compact) {
            put("lutKey", lutKey ?: JSONObject.NULL)
        } else if (!lutKey.isNullOrBlank()) {
            put("lutKey", lutKey)
        }
        putFloat("lutIntensity", lutIntensity, 1f)
        if (!compact || effectId != "none") put("effectId", effectId)
        putFloat("effectIntensity", effectIntensity, 1f)
        putFloat("effectParam", effectParam, 0.5f)

        putFloat("exposure", exposure)
        putFloat("contrast", contrast)
        putFloat("saturation", saturation)
        putFloat("warmth", warmth)
        putFloat("fade", fade)
        putFloat("vignette", vignette)
        putFloat("grain", grain)
        putFloat("grainSize", grainSize, 0.5f)
        putFloat("grainRoughness", grainRoughness, 0.5f)
        putFloat("grainColor", grainColor, 0f)
        putFloat("grainShadows", grainShadows, 0.5f)
        putFloat("sharpen", sharpen)
        putFloat("texture", texture)
        putFloat("clarity", clarity)
        putFloat("highlights", highlights)
        putFloat("shadows", shadows)
        putFloat("whites", whites)
        putFloat("blacks", blacks)
        putFloat("dehaze", dehaze)
        putFloat("denoiseColour", denoiseColour)
        putFloat("denoiseLuma", denoiseLuma)
        putFloat("sharpenMask", sharpenMask)
        putFloat("vibrance", vibrance)
        putFloat("hueShift", hueShift)
        putFloat("splitShadow", splitShadow)
        putFloat("splitHighlight", splitHighlight)

        if (!compact || (colorGradingJson.isNotBlank() && !ColorGrading.decode(colorGradingJson).isIdentity)) {
            put("colorGrading", colorGradingJson)
        }
        if (!compact || (curvesJson.isNotBlank() && !CurveCodec.decodeCurves(curvesJson).isIdentity)) {
            put("curves", curvesJson)
        }
        if (!compact || (hslJson.isNotBlank() && hslJson != "{}" && !CurveCodec.decodeHsl(hslJson).isIdentity)) {
            put("hsl", hslJson)
        }
        putFloat("borderWidth", borderWidth)
        if (!compact || borderColor != 0xFFFFFFFF.toInt()) put("borderColor", borderColor)
        putFloat("borderRounded", borderRounded)
        if (!compact || frameStyle != FrameStyle.CLEAN.id) put("frameStyle", frameStyle)
        if (!compact || showLutName) put("showLutName", showLutName)
        if (!compact || (layersJson.isNotBlank() && layersJson != "[]")) put("layersJson", layersJson)
    }

    companion object {
        fun fromJson(
            o: JSONObject,
            fallbackId: Long = System.currentTimeMillis(),
            fallbackName: String = "Look",
        ): Recipe = Recipe(
            id = o.optLong("id", fallbackId).let { if (it == 0L) fallbackId else it },
            name = o.optString("name", fallbackName).ifBlank { fallbackName },
            presetId = o.optString("presetId", "original"),
            lutKey = if (o.isNull("lutKey")) null else o.optString("lutKey", "").ifBlank { null },
            lutIntensity = o.optDouble("lutIntensity", 1.0).toFloat(),
            effectId = o.optString("effectId", "none"),
            effectIntensity = o.optDouble("effectIntensity", 1.0).toFloat(),
            effectParam = o.optDouble("effectParam", 0.5).toFloat(),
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
            vibrance = o.optDouble("vibrance", 0.0).toFloat(),
            hueShift = o.optDouble("hueShift", 0.0).toFloat(),
            splitShadow = o.optDouble("splitShadow", 0.0).toFloat(),
            splitHighlight = o.optDouble("splitHighlight", 0.0).toFloat(),
            colorGradingJson = o.optString("colorGrading", ""),
            curvesJson = o.optString("curves", ""),
            hslJson = o.optString("hsl", ""),
            borderWidth = o.optDouble("borderWidth", 0.0).toFloat(),
            borderColor = o.optInt("borderColor", 0xFFFFFFFF.toInt()),
            borderRounded = o.optDouble("borderRounded", 0.0).toFloat(),
            frameStyle = FrameStyle.fromId(o.optString("frameStyle", FrameStyle.CLEAN.id)).id,
            showLutName = o.optBoolean("showLutName", false),
            layersJson = o.optString("layersJson", "[]"),
        )

        fun from(name: String, state: EditState, id: Long = System.currentTimeMillis()): Recipe {
            val adjLayers = state.layers.filter { it.content.isAdjustment && it.isRenderable }
            return Recipe(
                id = id,
                name = name.trim().ifBlank { "Look" },
                presetId = state.presetId,
                lutKey = state.lutKey,
                lutIntensity = state.lutIntensity,
                effectId = state.effectId,
                effectIntensity = state.effectIntensity,
                effectParam = state.effectParam,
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
                vibrance = state.adjustments.vibrance,
                hueShift = state.adjustments.hueShift,
                splitShadow = state.splitShadow,
                splitHighlight = state.splitHighlight,
                colorGradingJson = ColorGrading.encode(state.colorGrading),
                curvesJson = CurveCodec.encodeCurves(state.curves),
                hslJson = CurveCodec.encodeHsl(state.hsl),
                borderWidth = state.border.width,
                borderColor = state.border.color,
                borderRounded = state.border.rounded,
                frameStyle = state.border.frameStyle.id,
                showLutName = state.border.showLutName,
                layersJson = LayerCodec.encode(adjLayers),
            )
        }

        /** Suggest a sensible default name based on the active cube / effect. */
        fun defaultName(state: EditState, existingCount: Int): String {
            val parts = ArrayList<String>(2)
            state.lutKey?.let { parts += it.uppercase() }
            val extraCubes = state.layers.filter {
                it.content == LayerContent.CUBE && it.isRenderable && !it.lutKey.isNullOrBlank()
            }
            if (extraCubes.isNotEmpty()) {
                parts += extraCubes.first().lutKey!!.uppercase()
            }
            if (parts.isEmpty() && state.effectId != "none") {
                parts += Effects.byId(state.effectId).name
            }
            return if (parts.isNotEmpty()) {
                parts.joinToString(" + ")
            } else {
                "Look ${existingCount + 1}"
            }
        }
    }
}

object RecipeStore {
    private const val PREFS = "flow_recipes"
    private const val KEY = "recipes"

    fun load(context: Context): List<Recipe> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val seenIds = HashSet<Long>()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                var id = o.optLong("id", 0L)
                if (id == 0L || !seenIds.add(id)) {
                    id = (i + 1L) * 1000L + o.optString("name", "").hashCode().toLong()
                    while (!seenIds.add(id)) id++
                }
                Recipe.fromJson(o, fallbackId = id, fallbackName = "Look ${i + 1}").copy(id = id)
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, recipes: List<Recipe>) {
        val arr = JSONArray()
        recipes.forEach { r -> arr.put(r.toJson(compact = false)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }
}
