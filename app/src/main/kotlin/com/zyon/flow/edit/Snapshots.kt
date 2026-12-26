/**
 * Flow — non-destructive named EditState snapshots per project.
 *
 * Persisted as lightweight JSON files under `filesDir/snapshots/<projectId>.json`
 * without ever duplicating the underlying photograph.
 */

package com.zyon.flow.edit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class ProjectSnapshot(
    val id: String,
    val projectId: String,
    val name: String,
    val createdAt: Long,
    val state: EditState,
)

object SnapshotStore {

    private fun dir(context: Context): File =
        File(context.filesDir, "snapshots").apply { mkdirs() }

    private fun safeKey(projectId: String): String =
        projectId.trim().replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "default" }

    private fun file(context: Context, projectId: String): File =
        File(dir(context), "${safeKey(projectId)}.json")

    /** List all snapshots saved for [projectId], newest first. */
    fun list(context: Context, projectId: String): List<ProjectSnapshot> {
        val f = file(context, projectId)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { fromJson(it) }
            }.sortedByDescending { it.createdAt }
        }.getOrDefault(emptyList())
    }

    /** Save a new snapshot of [state] under [projectId] and return it. */
    fun save(
        context: Context,
        projectId: String,
        name: String,
        state: EditState,
    ): ProjectSnapshot {
        val existing = list(context, projectId)
        val cleanName = name.trim().ifBlank { "Snapshot ${existing.size + 1}" }
        val snap = ProjectSnapshot(
            id = UUID.randomUUID().toString(),
            projectId = projectId,
            name = cleanName,
            createdAt = System.currentTimeMillis(),
            state = state,
        )
        writeAll(context, projectId, listOf(snap) + existing)
        return snap
    }

    /** Rename an existing snapshot and return the updated list. */
    fun rename(
        context: Context,
        projectId: String,
        snapshotId: String,
        newName: String,
    ): List<ProjectSnapshot> {
        val clean = newName.trim()
        val current = list(context, projectId)
        if (clean.isEmpty()) return current
        val updated = current.map { if (it.id == snapshotId) it.copy(name = clean) else it }
        writeAll(context, projectId, updated)
        return updated
    }

    /** Delete one snapshot by [snapshotId] and return the remaining list. */
    fun delete(
        context: Context,
        projectId: String,
        snapshotId: String,
    ): List<ProjectSnapshot> {
        val remaining = list(context, projectId).filterNot { it.id == snapshotId }
        if (remaining.isEmpty()) {
            deleteAllForProject(context, projectId)
        } else {
            writeAll(context, projectId, remaining)
        }
        return remaining
    }

    /** Remove the entire snapshot file for [projectId]. */
    fun deleteAllForProject(context: Context, projectId: String) {
        runCatching { file(context, projectId).delete() }
    }

    private fun writeAll(context: Context, projectId: String, snapshots: List<ProjectSnapshot>) {
        runCatching {
            val arr = JSONArray()
            snapshots.forEach { arr.put(toJson(it)) }
            file(context, projectId).writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    /** Pure JSON serialiser for [ProjectSnapshot] (JVM-testable). */
    fun toJson(snapshot: ProjectSnapshot): JSONObject = JSONObject().apply {
        put("id", snapshot.id)
        put("projectId", snapshot.projectId)
        put("name", snapshot.name)
        put("createdAt", snapshot.createdAt)
        put("state", encodeState(snapshot.state))
    }

    /** Pure JSON deserialiser for [ProjectSnapshot] (JVM-testable); returns `null` on invalid input. */
    fun fromJson(json: JSONObject): ProjectSnapshot? = runCatching {
        val id = json.optString("id", "").trim()
        val projectId = json.optString("projectId", "").trim()
        val name = json.optString("name", "").trim()
        val stateObj = json.optJSONObject("state") ?: return null
        if (id.isEmpty() || projectId.isEmpty() || name.isEmpty()) return null
        ProjectSnapshot(
            id = id,
            projectId = projectId,
            name = name,
            createdAt = json.optLong("createdAt", 0L),
            state = decodeState(stateObj),
        )
    }.getOrNull()

    fun encodeState(s: EditState): JSONObject = JSONObject().apply {
        put("presetId", s.presetId)
        put("lutKey", s.lutKey ?: JSONObject.NULL)
        put("lutIntensity", s.lutIntensity.toDouble())
        put("customLutName", s.customLutName ?: JSONObject.NULL)
        put("effectId", s.effectId)
        put("effectIntensity", s.effectIntensity.toDouble())
        put("effectParam", s.effectParam.toDouble())
        put("curves", CurveCodec.encodeCurves(s.curves))
        put("hsl", CurveCodec.encodeHsl(s.hsl))
        put(
            "border",
            JSONObject().apply {
                put("width", s.border.width.toDouble())
                put("color", s.border.color)
                put("rounded", s.border.rounded.toDouble())
                put("frameStyle", s.border.frameStyle.id)
                put("showLutName", s.border.showLutName)
            },
        )
        put("useMask", s.useMask)
        put("maskTarget", s.maskTarget.name)
        put("maskShape", s.maskShape.name)
        put("maskAdditive", s.maskAdditive)
        put(
            "maskGeometry",
            JSONObject().apply {
                put("startX", s.maskGeometry.startX.toDouble())
                put("startY", s.maskGeometry.startY.toDouble())
                put("endX", s.maskGeometry.endX.toDouble())
                put("endY", s.maskGeometry.endY.toDouble())
                put("feather", s.maskGeometry.feather.toDouble())
                put("invert", s.maskGeometry.invert)
            },
        )
        put("overlays", encodeOverlays(s.overlays))
        put("spotsJson", SpotCodec.encode(s.spots))
        put("layersJson", LayerCodec.encode(s.layers))
        put(
            "adjustments",
            JSONObject().apply {
                val a = s.adjustments
                put("exposure", a.exposure.toDouble())
                put("contrast", a.contrast.toDouble())
                put("saturation", a.saturation.toDouble())
                put("warmth", a.warmth.toDouble())
                put("fade", a.fade.toDouble())
                put("vignette", a.vignette.toDouble())
                put("grain", a.grain.toDouble())
                put("grainSize", a.grainSize.toDouble())
                put("grainRoughness", a.grainRoughness.toDouble())
                put("grainColor", a.grainColor.toDouble())
                put("grainShadows", a.grainShadows.toDouble())
                put("sharpen", a.sharpen.toDouble())
                put("texture", a.texture.toDouble())
                put("clarity", a.clarity.toDouble())
                put("highlights", a.highlights.toDouble())
                put("shadows", a.shadows.toDouble())
                put("whites", a.whites.toDouble())
                put("blacks", a.blacks.toDouble())
                put("dehaze", a.dehaze.toDouble())
                put("denoiseColour", a.denoiseColour.toDouble())
                put("denoiseLuma", a.denoiseLuma.toDouble())
                put("sharpenMask", a.sharpenMask.toDouble())
                put("vibrance", a.vibrance.toDouble())
                put("hueShift", a.hueShift.toDouble())
            },
        )
        put(
            "transform",
            JSONObject().apply {
                val t = s.transform
                put("rotation", t.rotation)
                put("flipH", t.flipH)
                put("straighten", t.straighten.toDouble())
                put("aspect", t.aspect?.toDouble() ?: JSONObject.NULL)
                put("perspectiveV", t.perspectiveV.toDouble())
                put("perspectiveH", t.perspectiveH.toDouble())
            },
        )
        put("splitShadow", s.splitShadow.toDouble())
        put("splitHighlight", s.splitHighlight.toDouble())
        put("colorGrading", ColorGrading.encode(s.colorGrading))
    }

    fun decodeState(o: JSONObject): EditState {
        val adjObj = o.optJSONObject("adjustments")
        val adjustments = if (adjObj == null) {
            Adjustments()
        } else {
            Adjustments(
                exposure = adjObj.optDouble("exposure", 0.0).toFloat(),
                contrast = adjObj.optDouble("contrast", 0.0).toFloat(),
                saturation = adjObj.optDouble("saturation", 0.0).toFloat(),
                warmth = adjObj.optDouble("warmth", 0.0).toFloat(),
                fade = adjObj.optDouble("fade", 0.0).toFloat(),
                vignette = adjObj.optDouble("vignette", 0.0).toFloat(),
                grain = adjObj.optDouble("grain", 0.0).toFloat(),
                grainSize = adjObj.optDouble("grainSize", 0.5).toFloat(),
                grainRoughness = adjObj.optDouble("grainRoughness", 0.5).toFloat(),
                grainColor = adjObj.optDouble("grainColor", 0.0).toFloat(),
                grainShadows = adjObj.optDouble("grainShadows", 0.5).toFloat(),
                sharpen = adjObj.optDouble("sharpen", 0.0).toFloat(),
                texture = adjObj.optDouble("texture", 0.0).toFloat(),
                clarity = adjObj.optDouble("clarity", 0.0).toFloat(),
                highlights = adjObj.optDouble("highlights", 0.0).toFloat(),
                shadows = adjObj.optDouble("shadows", 0.0).toFloat(),
                whites = adjObj.optDouble("whites", 0.0).toFloat(),
                blacks = adjObj.optDouble("blacks", 0.0).toFloat(),
                dehaze = adjObj.optDouble("dehaze", 0.0).toFloat(),
                denoiseColour = adjObj.optDouble("denoiseColour", 0.0).toFloat(),
                denoiseLuma = adjObj.optDouble("denoiseLuma", 0.0).toFloat(),
                sharpenMask = adjObj.optDouble("sharpenMask", 0.0).toFloat(),
                vibrance = adjObj.optDouble("vibrance", 0.0).toFloat(),
                hueShift = adjObj.optDouble("hueShift", 0.0).toFloat(),
            )
        }

        val tObj = o.optJSONObject("transform")
        val transform = if (tObj == null) {
            Transform()
        } else {
            Transform(
                rotation = tObj.optInt("rotation", 0),
                flipH = tObj.optBoolean("flipH", false),
                straighten = tObj.optDouble("straighten", 0.0).toFloat(),
                aspect = if (tObj.isNull("aspect")) null else tObj.optDouble("aspect", 1.0).toFloat(),
                perspectiveV = tObj.optDouble("perspectiveV", 0.0).toFloat(),
                perspectiveH = tObj.optDouble("perspectiveH", 0.0).toFloat(),
            )
        }

        val bObj = o.optJSONObject("border")
        val border = if (bObj == null) {
            Border()
        } else {
            Border(
                width = bObj.optDouble("width", 0.0).toFloat(),
                color = bObj.optInt("color", 0xFFFFFFFF.toInt()),
                rounded = bObj.optDouble("rounded", 0.0).toFloat(),
                frameStyle = FrameStyle.fromId(bObj.optString("frameStyle", FrameStyle.CLEAN.id)),
                showLutName = bObj.optBoolean("showLutName", false),
            )
        }

        val mgObj = o.optJSONObject("maskGeometry")
        val maskGeometry = if (mgObj == null) {
            MaskGeometry()
        } else {
            MaskGeometry(
                startX = mgObj.optDouble("startX", 0.5).toFloat(),
                startY = mgObj.optDouble("startY", 0.15).toFloat(),
                endX = mgObj.optDouble("endX", 0.5).toFloat(),
                endY = mgObj.optDouble("endY", 0.85).toFloat(),
                feather = mgObj.optDouble("feather", 0.35).toFloat(),
                invert = mgObj.optBoolean("invert", false),
            )
        }

        return EditState(
            presetId = o.optString("presetId", "original"),
            lutKey = if (o.isNull("lutKey")) null else o.optString("lutKey", "").ifBlank { null },
            lutIntensity = o.optDouble("lutIntensity", 1.0).toFloat(),
            customLutName = if (o.isNull("customLutName")) null else o.optString("customLutName", "").ifBlank { null },
            effectId = o.optString("effectId", "none"),
            effectIntensity = o.optDouble("effectIntensity", 1.0).toFloat(),
            effectParam = o.optDouble("effectParam", 0.5).toFloat(),
            curves = CurveCodec.decodeCurves(o.optString("curves", "")),
            hsl = CurveCodec.decodeHsl(o.optString("hsl", "")),
            border = border,
            useMask = o.optBoolean("useMask", false),
            maskTarget = runCatching { MaskTarget.valueOf(o.optString("maskTarget", MaskTarget.EFFECT.name)) }
                .getOrDefault(MaskTarget.EFFECT),
            maskShape = runCatching { MaskShape.valueOf(o.optString("maskShape", MaskShape.BRUSH.name)) }
                .getOrDefault(MaskShape.BRUSH),
            maskGeometry = maskGeometry,
            maskAdditive = o.optBoolean("maskAdditive", false),
            overlays = decodeOverlays(o.optJSONObject("overlays")),
            spots = SpotCodec.decode(o.optString("spotsJson", "[]")),
            layers = LayerCodec.decode(o.optString("layersJson", "[]")),
            adjustments = adjustments,
            transform = transform,
            splitShadow = o.optDouble("splitShadow", 0.0).toFloat(),
            splitHighlight = o.optDouble("splitHighlight", 0.0).toFloat(),
            colorGrading = ColorGrading.decode(o.optString("colorGrading", "")),
        )
    }

    private fun encodeOverlays(overlays: Overlays): JSONObject = JSONObject().apply {
        val texts = JSONArray()
        overlays.texts.forEach { t ->
            texts.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("text", t.text)
                    put("x", t.x.toDouble())
                    put("y", t.y.toDouble())
                    put("size", t.size.toDouble())
                    put("color", t.color)
                    put("style", t.style.name)
                    put("fontFile", t.fontFile ?: JSONObject.NULL)
                    put("bold", t.bold)
                    put("letterSpacing", t.letterSpacing.toDouble())
                    put("shadow", t.shadow)
                    put("rotation", t.rotation.toDouble())
                    put("visible", t.visible)
                    put("opacity", t.opacity.toDouble())
                },
            )
        }
        val stickers = JSONArray()
        overlays.stickers.forEach { s ->
            stickers.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("emoji", s.emoji)
                    put("x", s.x.toDouble())
                    put("y", s.y.toDouble())
                    put("size", s.size.toDouble())
                    put("rotation", s.rotation.toDouble())
                    put("visible", s.visible)
                    put("opacity", s.opacity.toDouble())
                },
            )
        }
        put("texts", texts)
        put("stickers", stickers)
    }

    private fun decodeOverlays(o: JSONObject?): Overlays {
        if (o == null) return Overlays()
        val textsArr = o.optJSONArray("texts")
        val texts = if (textsArr == null) {
            emptyList()
        } else {
            (0 until textsArr.length()).mapNotNull { i ->
                val t = textsArr.optJSONObject(i) ?: return@mapNotNull null
                TextLayer(
                    id = t.optLong("id", i + 1L),
                    text = t.optString("text", "FLOW"),
                    x = t.optDouble("x", 0.5).toFloat(),
                    y = t.optDouble("y", 0.85).toFloat(),
                    size = t.optDouble("size", 0.08).toFloat(),
                    color = t.optInt("color", 0xFFFFFFFF.toInt()),
                    style = runCatching { TextStyle.valueOf(t.optString("style", "SANS")) }
                        .getOrDefault(TextStyle.SANS),
                    fontFile = if (t.isNull("fontFile")) null else t.optString("fontFile", "").ifBlank { null },
                    bold = t.optBoolean("bold", true),
                    letterSpacing = t.optDouble("letterSpacing", 0.15).toFloat(),
                    shadow = t.optBoolean("shadow", true),
                    rotation = t.optDouble("rotation", 0.0).toFloat(),
                    visible = t.optBoolean("visible", true),
                    opacity = t.optDouble("opacity", 1.0).toFloat(),
                )
            }
        }
        val stickersArr = o.optJSONArray("stickers")
        val stickers = if (stickersArr == null) {
            emptyList()
        } else {
            (0 until stickersArr.length()).mapNotNull { i ->
                val s = stickersArr.optJSONObject(i) ?: return@mapNotNull null
                StickerLayer(
                    id = s.optLong("id", i + 1L),
                    emoji = s.optString("emoji", "✦"),
                    x = s.optDouble("x", 0.5).toFloat(),
                    y = s.optDouble("y", 0.5).toFloat(),
                    size = s.optDouble("size", 0.14).toFloat(),
                    rotation = s.optDouble("rotation", 0.0).toFloat(),
                    visible = s.optBoolean("visible", true),
                    opacity = s.optDouble("opacity", 1.0).toFloat(),
                )
            }
        }
        return Overlays(texts = texts, stickers = stickers)
    }
}
