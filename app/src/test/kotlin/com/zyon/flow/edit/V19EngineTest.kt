package com.zyon.flow.edit

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class V19EngineTest {

    @Test
    fun adjustmentsGrainDefaultsAndPristineState() {
        val adj = Adjustments()
        assertEquals(0f, adj.grain, 1e-5f)
        assertEquals(0.5f, adj.grainSize, 1e-5f)
        assertEquals(0.5f, adj.grainRoughness, 1e-5f)
        assertEquals(0f, adj.grainColor, 1e-5f)
        assertEquals(0.5f, adj.grainShadows, 1e-5f)
        assertFalse(adj.hasAnyChange())
        assertTrue(EditState().isPristine)

        assertEquals(1f, ImageOps.grainClusterScale(0f), 1e-5f)
        assertEquals(2f, ImageOps.grainClusterScale(0.5f), 1e-5f)
        assertEquals(3f, ImageOps.grainClusterScale(1f), 1e-5f)
    }

    @Test
    fun grainShadowWeightAttenuatesHighlights() {
        // Uniform at grainShadows = 0
        assertEquals(1f, ImageOps.grainShadowWeight(0.15f, 0f), 1e-5f)
        assertEquals(1f, ImageOps.grainShadowWeight(0.90f, 0f), 1e-5f)

        // Stronger in shadows/midtones than highlights as grainShadows rises
        val shadowW = ImageOps.grainShadowWeight(0.18f, 1f)
        val midW = ImageOps.grainShadowWeight(0.50f, 1f)
        val highW = ImageOps.grainShadowWeight(0.92f, 1f)
        assertTrue("Shadows ($shadowW) should exceed midtones ($midW)", shadowW > midW)
        assertTrue("Midtones ($midW) should exceed highlights ($highW)", midW > highW)
        assertTrue("Highlights ($highW) should stay noticeably cleaner", highW < 0.35f)
    }

    @Test
    fun grainPixelPassRespondsToSizeRoughnessColorAndShadows() {
        val w = 64
        val h = 64
        val midGrey = (0xFF shl 24) or (128 shl 16) or (128 shl 8) or 128

        // 1. Monochrome vs RGB chroma noise
        val mono = IntArray(w * h) { midGrey }
        ImageOps.applyGrainToPixels(mono, w, h, amount = 0.8f, grainSize = 0.5f, grainRoughness = 0.5f, grainColor = 0f, grainShadows = 0f)
        for (p in mono) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            assertEquals("grainColor=0 must keep R==G", r, g)
            assertEquals("grainColor=0 must keep G==B", g, b)
        }

        val chroma = IntArray(w * h) { midGrey }
        ImageOps.applyGrainToPixels(chroma, w, h, amount = 0.8f, grainSize = 0.5f, grainRoughness = 0.5f, grainColor = 1f, grainShadows = 0f)
        val meanChromaSpread = chroma.map { p ->
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            abs(r - g) + abs(b - g)
        }.average()
        assertTrue("grainColor=1 should introduce per-channel RGB variance (got $meanChromaSpread)", meanChromaSpread > 5.0)

        // 2. Roughness increases variance
        val smooth = IntArray(w * h) { midGrey }
        val rough = IntArray(w * h) { midGrey }
        ImageOps.applyGrainToPixels(smooth, w, h, amount = 0.8f, grainSize = 0.5f, grainRoughness = 0f, grainColor = 0f, grainShadows = 0f)
        ImageOps.applyGrainToPixels(rough, w, h, amount = 0.8f, grainSize = 0.5f, grainRoughness = 1f, grainColor = 0f, grainShadows = 0f)
        val smoothStd = channelStdDev(smooth, 128.0)
        val roughStd = channelStdDev(rough, 128.0)
        assertTrue("Rough grain std ($roughStd) should exceed smooth grain std ($smoothStd)", roughStd > smoothStd * 1.25)

        // 3. Size increases spatial cluster correlation (smaller neighbor diff relative to std)
        val fine = IntArray(w * h) { midGrey }
        val coarse = IntArray(w * h) { midGrey }
        ImageOps.applyGrainToPixels(fine, w, h, amount = 0.8f, grainSize = 0f, grainRoughness = 0.4f, grainColor = 0f, grainShadows = 0f)
        ImageOps.applyGrainToPixels(coarse, w, h, amount = 0.8f, grainSize = 1f, grainRoughness = 0.4f, grainColor = 0f, grainShadows = 0f)
        val fineRatio = meanHorizontalDiff(fine, w, h) / channelStdDev(fine, 128.0).coerceAtLeast(1e-3)
        val coarseRatio = meanHorizontalDiff(coarse, w, h) / channelStdDev(coarse, 128.0).coerceAtLeast(1e-3)
        assertTrue("Coarse grain ($coarseRatio) should have stronger spatial clustering than fine ($fineRatio)", coarseRatio < fineRatio * 0.7)

        // 4. Shadow weighting puts more grain in dark tones than bright tones
        val darkPx = IntArray(w * h) { (0xFF shl 24) or (48 shl 16) or (48 shl 8) or 48 }
        val brightPx = IntArray(w * h) { (0xFF shl 24) or (232 shl 16) or (232 shl 8) or 232 }
        ImageOps.applyGrainToPixels(darkPx, w, h, amount = 0.8f, grainSize = 0.5f, grainRoughness = 0.5f, grainColor = 0f, grainShadows = 1f)
        ImageOps.applyGrainToPixels(brightPx, w, h, amount = 0.8f, grainSize = 0.5f, grainRoughness = 0.5f, grainColor = 0f, grainShadows = 1f)
        val darkStd = channelStdDev(darkPx, 48.0)
        val brightStd = channelStdDev(brightPx, 232.0)
        assertTrue("Shadow grain std ($darkStd) should exceed highlight std ($brightStd)", darkStd > brightStd * 2.0)
    }

    @Test
    fun exifInfoFormattingHandlesCameraSettingsAndEdgeCases() {
        val fuji = ImageOps.formatExifInfo(
            make = "FUJIFILM",
            model = "X-T5",
            lensModel = "XF23mmF1.4 R LM WR",
            focalLength = "230/10",
            focalLength35 = "35",
            fNumber = "18/10",
            exposureTime = "0.004",
            iso = "400",
            dateTimeOriginal = "2025:08:14 17:32:05",
        )
        assertFalse(fuji.isEmpty)
        assertEquals("FUJIFILM X-T5", fuji.camera)
        assertEquals("XF23mmF1.4 R LM WR", fuji.lens)
        assertEquals("35mm · f/1.8 · 1/250s · ISO 400", fuji.settings)
        assertEquals("2025.08.14", fuji.date)

        // Deduplicates make when model already starts with make
        val leica = ImageOps.formatExifInfo(
            make = "Leica Camera AG",
            model = "Leica Camera AG Q3",
            focalLength = "28/1",
            fNumber = "2.0",
            exposureTime = "2.0",
            iso = "100, 100",
            dateTimeOriginal = "2026:01:02 09:00:00",
        )
        assertEquals("Leica Camera AG Q3", leica.camera)
        assertEquals("28mm · f/2 · 2s · ISO 100", leica.settings)
        assertEquals("2026.01.02", leica.date)

        // Malformed / missing fields degrade cleanly to empty ExifInfo
        val empty = ImageOps.formatExifInfo(
            focalLength = "0/0",
            fNumber = "bad",
            exposureTime = "-1",
            iso = "abc",
            dateTimeOriginal = "short",
        )
        assertTrue(empty.isEmpty)
    }

    @Test
    fun safeExifTagsExcludeOrientationAndGps() {
        val tags = ImageOps.SAFE_EXIF_TAGS
        assertTrue(tags.none { it.equals("Orientation", ignoreCase = true) })
        assertTrue(tags.none { it.startsWith("GPS", ignoreCase = true) })
        assertTrue(tags.contains("Make"))
        assertTrue(tags.contains("Model"))
        assertTrue(tags.contains("DateTimeOriginal"))
    }

    @Test
    fun frameStyleAndBorderProjectJsonRoundTrip() {
        assertEquals(FrameStyle.CLEAN, FrameStyle.fromId(null))
        assertEquals(FrameStyle.CLEAN, FrameStyle.fromId("unknown"))
        assertEquals(FrameStyle.EXIF_LIGHT, FrameStyle.fromId("exif_light"))
        assertEquals(FrameStyle.EXIF_DARK, FrameStyle.fromId("EXIF_DARK"))
        assertEquals(FrameStyle.FILM_STRIP, FrameStyle.fromId("film_strip"))
        assertEquals(FrameStyle.NONE, FrameStyle.fromId("none"))

        assertTrue(Border().isNone)
        assertTrue(Border(width = 0.05f, frameStyle = FrameStyle.NONE).isNone)
        assertFalse(Border(width = 0.04f, frameStyle = FrameStyle.CLEAN).isNone)
        assertFalse(Border(width = 0f, frameStyle = FrameStyle.EXIF_LIGHT).isNone)
        assertFalse(Border(width = 0f, frameStyle = FrameStyle.EXIF_DARK).isNone)
        assertFalse(Border(width = 0f, frameStyle = FrameStyle.FILM_STRIP).isNone)

        val proj = Project(
            id = 99L,
            photoUri = "content://media/external/images/media/99",
            lutKey = "portra400",
            lutIntensity = 0.85f,
            effectId = "none",
            effectIntensity = 1f,
            effectParam = 0.5f,
            presetId = "original",
            exposure = 0.1f,
            contrast = 0f,
            saturation = 0f,
            warmth = 0f,
            fade = 0f,
            vignette = 0f,
            grain = 0.45f,
            grainSize = 0.75f,
            grainRoughness = 0.8f,
            grainColor = 0.35f,
            grainShadows = 0.9f,
            sharpen = 0f,
            clarity = 0f,
            highlights = 0f,
            shadows = 0f,
            vibrance = 0f,
            hueShift = 0f,
            rotation = 0,
            flipH = false,
            straighten = 0f,
            aspect = null,
            curvesJson = "",
            hslJson = "",
            borderWidth = 0.03f,
            borderColor = 0xFFFFFFFF.toInt(),
            borderRounded = 0.02f,
            borderFrameStyle = FrameStyle.EXIF_DARK.id,
            borderShowLutName = true,
            useMask = false,
            updatedAt = 123456L,
        )

        val restored = ProjectStore.fromJson(ProjectStore.toJson(proj))
        val state = restored.toState()
        assertEquals(0.45f, state.adjustments.grain, 1e-4f)
        assertEquals(0.75f, state.adjustments.grainSize, 1e-4f)
        assertEquals(0.8f, state.adjustments.grainRoughness, 1e-4f)
        assertEquals(0.35f, state.adjustments.grainColor, 1e-4f)
        assertEquals(0.9f, state.adjustments.grainShadows, 1e-4f)
        assertEquals(FrameStyle.EXIF_DARK, state.border.frameStyle)
        assertTrue(state.border.showLutName)

        // Legacy project JSON without v1.9 fields restores backward-compatible defaults
        val legacyJson = JSONObject().apply {
            put("id", 7L)
            put("photoUri", "content://legacy/7")
            put("grain", 0.25)
            put("borderWidth", 0.04)
        }
        val legacyState = ProjectStore.fromJson(legacyJson).toState()
        assertEquals(0.25f, legacyState.adjustments.grain, 1e-4f)
        assertEquals(0.5f, legacyState.adjustments.grainSize, 1e-4f)
        assertEquals(0.5f, legacyState.adjustments.grainRoughness, 1e-4f)
        assertEquals(0f, legacyState.adjustments.grainColor, 1e-4f)
        assertEquals(0.5f, legacyState.adjustments.grainShadows, 1e-4f)
        assertEquals(FrameStyle.CLEAN, legacyState.border.frameStyle)
        assertFalse(legacyState.border.showLutName)
    }

    @Test
    fun photoLayerMaskIdAndGrainFieldsRoundTripThroughLayerCodec() {
        val layers = listOf(
            PhotoLayer(
                id = 101L,
                content = LayerContent.COLOUR,
                adjustments = Adjustments(
                    grain = 0.5f,
                    grainSize = 0.9f,
                    grainRoughness = 0.7f,
                    grainColor = 0.4f,
                    grainShadows = 0.8f,
                ),
                maskId = "p99_l101",
            ),
            PhotoLayer(
                id = 102L,
                content = LayerContent.CUBE,
                lutKey = "kodak_gold",
                maskId = null,
            ),
        )
        val decoded = LayerCodec.decode(LayerCodec.encode(layers))
        assertEquals(2, decoded.size)
        assertEquals("p99_l101", decoded[0].maskId)
        assertEquals(0.9f, decoded[0].adjustments.grainSize, 1e-4f)
        assertEquals(0.7f, decoded[0].adjustments.grainRoughness, 1e-4f)
        assertEquals(0.4f, decoded[0].adjustments.grainColor, 1e-4f)
        assertEquals(0.8f, decoded[0].adjustments.grainShadows, 1e-4f)
        assertNull(decoded[1].maskId)

        // Legacy layer JSON without maskId / grain sub-fields decodes safely
        val legacy = """[{"id":5,"content":"COLOUR","adj":{"grain":0.3}}]"""
        val legacyDecoded = LayerCodec.decode(legacy)
        assertEquals(1, legacyDecoded.size)
        assertNull(legacyDecoded[0].maskId)
        assertEquals(0.3f, legacyDecoded[0].adjustments.grain, 1e-4f)
        assertEquals(0.5f, legacyDecoded[0].adjustments.grainSize, 1e-4f)
        assertEquals(0.5f, legacyDecoded[0].adjustments.grainRoughness, 1e-4f)
        assertEquals(0f, legacyDecoded[0].adjustments.grainColor, 1e-4f)
        assertEquals(0.5f, legacyDecoded[0].adjustments.grainShadows, 1e-4f)
    }

    @Test
    fun editClipboardPreservesGrainAndFrameAndClearsLayerMasks() {
        val source = EditState(
            adjustments = Adjustments(
                grain = 0.6f,
                grainSize = 0.8f,
                grainRoughness = 0.65f,
                grainColor = 0.25f,
                grainShadows = 0.85f,
            ),
            border = Border(frameStyle = FrameStyle.FILM_STRIP, showLutName = true),
            layers = listOf(
                PhotoLayer(id = 11L, content = LayerContent.CUBE, lutKey = "velvia", maskId = "layer_mask_11"),
            ),
        )
        EditClipboard.copy(source)
        val pasted = EditClipboard.paste(EditState())
        EditClipboard.clear()

        assertEquals(0.8f, pasted.adjustments.grainSize, 1e-4f)
        assertEquals(0.65f, pasted.adjustments.grainRoughness, 1e-4f)
        assertEquals(0.25f, pasted.adjustments.grainColor, 1e-4f)
        assertEquals(0.85f, pasted.adjustments.grainShadows, 1e-4f)
        assertEquals(FrameStyle.FILM_STRIP, pasted.border.frameStyle)
        assertTrue(pasted.border.showLutName)
        assertEquals(1, pasted.layers.size)
        assertNull("Pasted adjustment layer must not carry photo-specific maskId", pasted.layers[0].maskId)
    }

    @Test
    fun transformIsIdentityChecksAllGeometryFields() {
        assertTrue(Transform().isIdentity)
        assertTrue(Transform(rotation = 360).isIdentity)
        assertFalse(Transform(rotation = 90).isIdentity)
        assertFalse(Transform(flipH = true).isIdentity)
        assertFalse(Transform(straighten = 1.5f).isIdentity)
        assertFalse(Transform(aspect = 1f).isIdentity)
        assertFalse(Transform(perspectiveV = 0.1f).isIdentity)
        assertFalse(Transform(perspectiveH = -0.1f).isIdentity)
    }

    private fun channelStdDev(px: IntArray, mean: Double): Double {
        var sumSq = 0.0
        for (p in px) {
            val r = ((p shr 16) and 0xFF).toDouble()
            val d = r - mean
            sumSq += d * d
        }
        return sqrt(sumSq / px.size)
    }

    private fun meanHorizontalDiff(px: IntArray, w: Int, h: Int): Double {
        var sum = 0.0
        var count = 0
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w - 1) {
                val r0 = (px[row + x] shr 16) and 0xFF
                val r1 = (px[row + x + 1] shr 16) and 0xFF
                sum += abs(r1 - r0)
                count++
            }
        }
        return sum / count.coerceAtLeast(1)
    }
}
