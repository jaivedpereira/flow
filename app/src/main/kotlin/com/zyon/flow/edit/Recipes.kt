/**
 * Flow — saved recipes: a complete, reusable look (cubes, stacked layers,
 * effects, tone adjustments, curves, HSL, split tone and border).
 * Stored locally as JSON in SharedPreferences; never leaves the device.
 */

package com.zyon.flow.edit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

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
            border = Border(width = borderWidth, color = borderColor, rounded = borderRounded),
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

    companion object {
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
                Recipe(
                    id = id,
                    name = o.optString("name", "Look ${i + 1}"),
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
                    layersJson = o.optString("layersJson", "[]"),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, recipes: List<Recipe>) {
        val arr = JSONArray()
        recipes.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("name", r.name)
                    put("presetId", r.presetId)
                    put("lutKey", r.lutKey ?: JSONObject.NULL)
                    put("lutIntensity", r.lutIntensity.toDouble())
                    put("effectId", r.effectId)
                    put("effectIntensity", r.effectIntensity.toDouble())
                    put("effectParam", r.effectParam.toDouble())
                    put("exposure", r.exposure.toDouble())
                    put("contrast", r.contrast.toDouble())
                    put("saturation", r.saturation.toDouble())
                    put("warmth", r.warmth.toDouble())
                    put("fade", r.fade.toDouble())
                    put("vignette", r.vignette.toDouble())
                    put("grain", r.grain.toDouble())
                    put("sharpen", r.sharpen.toDouble())
                    put("texture", r.texture.toDouble())
                    put("clarity", r.clarity.toDouble())
                    put("highlights", r.highlights.toDouble())
                    put("shadows", r.shadows.toDouble())
                    put("whites", r.whites.toDouble())
                    put("blacks", r.blacks.toDouble())
                    put("dehaze", r.dehaze.toDouble())
                    put("denoiseColour", r.denoiseColour.toDouble())
                    put("denoiseLuma", r.denoiseLuma.toDouble())
                    put("sharpenMask", r.sharpenMask.toDouble())
                    put("vibrance", r.vibrance.toDouble())
                    put("hueShift", r.hueShift.toDouble())
                    put("splitShadow", r.splitShadow.toDouble())
                    put("splitHighlight", r.splitHighlight.toDouble())
                    put("colorGrading", r.colorGradingJson)
                    put("curves", r.curvesJson)
                    put("hsl", r.hslJson)
                    put("borderWidth", r.borderWidth.toDouble())
                    put("borderColor", r.borderColor)
                    put("borderRounded", r.borderRounded.toDouble())
                    put("layersJson", r.layersJson)
                },
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, arr.toString()).apply()
    }
}
