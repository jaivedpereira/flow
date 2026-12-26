package com.zyon.flow.edit

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CreativeV19Test {

    // -------------------------------------------------------------------------
    // RecipeShare: .flowrecipe JSON, FLOW1: compact codes, pure-Kotlin QR
    // -------------------------------------------------------------------------

    @Test
    fun recipeShareFileAndCompactRoundTrip() {
        val state = EditState(
            presetId = "film",
            lutKey = "kp4",
            lutIntensity = 0.85f,
            effectId = "halation",
            effectIntensity = 0.6f,
            effectParam = 0.42f,
            adjustments = Adjustments(
                exposure = 0.25f,
                contrast = 0.15f,
                saturation = -0.1f,
                warmth = 0.18f,
                fade = 0.2f,
                vignette = 0.3f,
                grain = 0.4f,
                grainSize = 0.72f,
                grainRoughness = 0.65f,
                grainColor = 0.35f,
                grainShadows = 0.8f,
                clarity = 0.22f,
                highlights = -0.3f,
                shadows = 0.2f,
            ),
            splitShadow = -0.25f,
            splitHighlight = 0.3f,
            colorGrading = ColorGrading(
                shadows = ColorWheel(210f, 0.4f),
                highlights = ColorWheel(45f, 0.35f),
                balance = -0.15f,
            ),
            curves = Curves(
                master = Curve(listOf(CurvePoint(0f, 0.04f), CurvePoint(0.5f, 0.56f), CurvePoint(1f, 0.96f))),
            ),
            hsl = Hsl().with(HslBand.ORANGE, HslShift(hue = 0.05f, saturation = 0.15f, luminance = 0.1f)),
            border = Border(
                width = 0.04f,
                color = 0xFFEDE7DC.toInt(),
                rounded = 0.02f,
                frameStyle = FrameStyle.EXIF_DARK,
                showLutName = true,
            ),
            layers = listOf(
                PhotoLayer(
                    id = 10L,
                    content = LayerContent.CUBE,
                    opacity = 0.55f,
                    blendMode = LayerBlendMode.SOFT_LIGHT,
                    lutKey = "a4",
                    lutIntensity = 0.7f,
                ),
            ),
        )
        val original = Recipe.from("Portra Dusk", state, id = 999L)

        // 1. Pretty .flowrecipe JSON round-trip
        val jsonFile = RecipeShare.encodeFile(original)
        assertTrue(jsonFile.contains("\"flow-recipe-v1\""))
        val fromFile = RecipeShare.decodeFile(jsonFile)
        assertNotNull(fromFile)
        assertRecipeMatches(original, fromFile!!)

        // 2. Compact FLOW1: share code round-trip
        val compact = RecipeShare.encodeCompactCode(original)
        assertTrue(compact.startsWith(RecipeShare.COMPACT_PREFIX))
        assertTrue("Compact code should be much shorter than pretty JSON", compact.length < jsonFile.length)
        val fromCompact = RecipeShare.decodeFile(compact)
        assertNotNull(fromCompact)
        assertRecipeMatches(original, fromCompact!!)
    }

    private fun assertRecipeMatches(expected: Recipe, actual: Recipe) {
        assertEquals(expected.name, actual.name)
        assertEquals(expected.presetId, actual.presetId)
        assertEquals(expected.lutKey, actual.lutKey)
        assertEquals(expected.lutIntensity, actual.lutIntensity, 1e-4f)
        assertEquals(expected.effectId, actual.effectId)
        assertEquals(expected.effectIntensity, actual.effectIntensity, 1e-4f)
        assertEquals(expected.effectParam, actual.effectParam, 1e-4f)
        assertEquals(expected.exposure, actual.exposure, 1e-4f)
        assertEquals(expected.contrast, actual.contrast, 1e-4f)
        assertEquals(expected.grain, actual.grain, 1e-4f)
        assertEquals(expected.grainSize, actual.grainSize, 1e-4f)
        assertEquals(expected.grainRoughness, actual.grainRoughness, 1e-4f)
        assertEquals(expected.grainColor, actual.grainColor, 1e-4f)
        assertEquals(expected.grainShadows, actual.grainShadows, 1e-4f)
        assertEquals(expected.frameStyle, actual.frameStyle)
        assertEquals(expected.showLutName, actual.showLutName)
        assertEquals(expected.borderWidth, actual.borderWidth, 1e-4f)
        assertEquals(expected.borderColor, actual.borderColor)
        assertEquals(expected.splitShadow, actual.splitShadow, 1e-4f)
        assertEquals(expected.splitHighlight, actual.splitHighlight, 1e-4f)

        val applied = actual.applyTo(EditState())
        assertEquals(FrameStyle.EXIF_DARK, applied.border.frameStyle)
        assertTrue(applied.border.showLutName)
        assertEquals(0.72f, applied.adjustments.grainSize, 1e-4f)
        assertEquals(0.8f, applied.adjustments.grainShadows, 1e-4f)
        assertEquals(1, applied.layers.size)
        assertEquals("a4", applied.layers[0].lutKey)
    }

    @Test
    fun recipeShareMalformedInputsReturnNull() {
        assertNull(RecipeShare.decodeFile(""))
        assertNull(RecipeShare.decodeFile("   "))
        assertNull(RecipeShare.decodeFile("not json at all"))
        assertNull(RecipeShare.decodeFile("""{"format":"wrong-v9","recipe":{"name":"X"}}"""))
        assertNull(RecipeShare.decodeFile("""{"format":"flow-recipe-v1"}"""))
        assertNull(RecipeShare.decodeFile("""{"format":"flow-recipe-v1","recipe":{"name":""}}"""))
        assertNull(RecipeShare.decodeFile("FLOW1:"))
        assertNull(RecipeShare.decodeFile("FLOW1:!!!not-base64!!!"))
        assertNull(RecipeShare.decodeFile("FLOW1:AAAA"))
    }

    @Test
    fun qrMatrixDimensionsFinderPatternsAndCapacityBounds() {
        // Version 1 (<= 17 bytes): 21x21
        val v1 = RecipeShare.generateQrMatrix("FLOW1:hello")
        assertNotNull(v1)
        assertEquals(21, v1!!.size)
        assertEquals(21, v1[0].size)
        assertFinderPatterns(v1)

        // Version 7+ (e.g. 160 bytes -> V8 = 49x49, exercises version info + alignment patterns + multi-block RS)
        val mediumPayload = "FLOW1:" + "A".repeat(160)
        val vMed = RecipeShare.generateQrMatrix(mediumPayload)
        assertNotNull(vMed)
        val nMed = vMed!!.size
        assertTrue("Dimension must follow 21 + 4*(v-1)", (nMed - 21) % 4 == 0 && nMed >= 45)
        assertFinderPatterns(vMed)
        // Fixed dark module at (size - 8, 8)
        assertTrue(vMed[nMed - 8][8])

        // Compact recipe code fits comfortably inside QR V1..15
        val recipe = Recipe.from("Street 400", EditState(lutKey = "kp4", adjustments = Adjustments(contrast = 0.2f, grain = 0.3f)))
        val qrForRecipe = RecipeShare.generateQrMatrix(RecipeShare.encodeCompactCode(recipe))
        assertNotNull(qrForRecipe)
        assertFinderPatterns(qrForRecipe!!)

        // Exact Version 15 capacity (520 bytes) succeeds with 77x77; 521 bytes returns null cleanly
        val atCap = RecipeShare.generateQrMatrix("X".repeat(520))
        assertNotNull(atCap)
        assertEquals(77, atCap!!.size)
        assertFinderPatterns(atCap)

        val overCap = RecipeShare.generateQrMatrix("X".repeat(521))
        assertNull(overCap)
    }

    private fun assertFinderPatterns(m: Array<BooleanArray>) {
        val n = m.size
        val origins = listOf(0 to 0, 0 to (n - 7), (n - 7) to 0)
        for ((r0, c0) in origins) {
            for (dr in 0 until 7) {
                for (dc in 0 until 7) {
                    val dist = maxOf(kotlin.math.abs(dr - 3), kotlin.math.abs(dc - 3))
                    val expectedDark = dist != 2
                    assertEquals(
                        "Finder mismatch at origin=($r0,$c0) offset=($dr,$dc)",
                        expectedDark,
                        m[r0 + dr][c0 + dc],
                    )
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Scopes: Waveform & Vectorscope pixel accuracy
    // -------------------------------------------------------------------------

    @Test
    fun scopesWaveformAndVectorscopeLandInExpectedRegions() {
        val w = 16
        val h = 16

        // 1. Pure black -> waveform row 0, vectorscope center
        val black = IntArray(w * h) { 0xFF000000.toInt() }
        val blackScope = Scopes.analyze(black, w, h, wfCols = 16, wfRows = 32, vsSize = 64)
        for (col in 0 until 16) {
            assertEquals(1f, blackScope.waveformAt(col, 0), 1e-4f)
            assertEquals(0f, blackScope.waveformAt(col, 31), 1e-4f)
        }
        val mid = 32
        assertTrue(
            "Black should land near vectorscope center",
            (mid - 1..mid + 1).any { r -> (mid - 1..mid + 1).any { c -> blackScope.vectorscopeAt(c, r) > 0.9f } },
        )

        // 2. Pure white -> waveform top row (wfRows - 1)
        val white = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        val whiteScope = Scopes.analyze(white, w, h, wfCols = 16, wfRows = 32, vsSize = 64)
        for (col in 0 until 16) {
            assertEquals(1f, whiteScope.waveformAt(col, 31), 1e-4f)
            assertEquals(0f, whiteScope.waveformAt(col, 0), 1e-4f)
        }

        // 3. Pure red -> BT.709 luma ~0.2126, Vectorscope upper-left (Cb < 0, Cr = +0.5 -> row 0, col < mid)
        val red = IntArray(w * h) { 0xFFFF0000.toInt() }
        val redScope = Scopes.analyze(red, w, h, wfCols = 16, wfRows = 32, vsSize = 64)
        assertTrue("Red waveform should peak near row 7", redScope.waveformAt(0, 7) > 0.9f || redScope.waveformAt(0, 6) > 0.9f)
        var redPeakRow = -1
        var redPeakCol = -1
        var redMax = 0f
        for (r in 0 until 64) {
            for (c in 0 until 64) {
                val v = redScope.vectorscopeAt(c, r)
                if (v > redMax) {
                    redMax = v
                    redPeakRow = r
                    redPeakCol = c
                }
            }
        }
        assertEquals("Pure red has Cr=+0.5 -> row 0", 0, redPeakRow)
        assertTrue("Pure red has Cb<0 -> left of center", redPeakCol < 32)
        assertEquals(0xFFFF0000.toInt(), redScope.vectorscopeHue[redPeakRow * 64 + redPeakCol])

        // 4. Warm skin tone (217, 158, 128) -> lands in upper-left quadrant near the ~123° skin-tone I-line
        val skinArgb = (0xFF shl 24) or (217 shl 16) or (158 shl 8) or 128
        val skin = IntArray(w * h) { skinArgb }
        val skinScope = Scopes.analyze(skin, w, h, wfCols = 16, wfRows = 32, vsSize = 64)
        var skinRow = -1
        var skinCol = -1
        var skinMax = 0f
        for (r in 0 until 64) {
            for (c in 0 until 64) {
                val v = skinScope.vectorscopeAt(c, r)
                if (v > skinMax) {
                    skinMax = v
                    skinRow = r
                    skinCol = c
                }
            }
        }
        assertTrue("Skin tone should be in upper-left quadrant (col < 32)", skinCol < 32)
        assertTrue("Skin tone should be in upper-left quadrant (row < 32)", skinRow < 32)
        // Verify angle relative to center is close to 123° I-line (±15°)
        val dx = skinCol - 31.5
        val dy = 31.5 - skinRow
        val angleDeg = Math.toDegrees(kotlin.math.atan2(dy, dx))
        assertTrue("Skin tone angle ($angleDeg°) should sit near 123° I-line", angleDeg in 108.0..138.0)
    }

    // -------------------------------------------------------------------------
    // Snapshots: full EditState JSON round-trip
    // -------------------------------------------------------------------------

    @Test
    fun snapshotJsonRoundTripPreservesFullEditState() {
        val state = EditState(
            presetId = "vintage",
            lutKey = "f2",
            lutIntensity = 0.75f,
            effectId = "bloom",
            effectIntensity = 0.4f,
            effectParam = 0.65f,
            curves = Curves(
                master = Curve(listOf(CurvePoint(0f, 0.02f), CurvePoint(0.6f, 0.7f), CurvePoint(1f, 1f))),
            ),
            hsl = Hsl().with(HslBand.BLUE, HslShift(hue = -0.2f, saturation = 0.3f, luminance = -0.1f)),
            border = Border(
                width = 0.05f,
                color = 0xFF000000.toInt(),
                rounded = 0.03f,
                frameStyle = FrameStyle.FILM_STRIP,
                showLutName = true,
            ),
            useMask = true,
            maskTarget = MaskTarget.BOTH,
            maskShape = MaskShape.RADIAL,
            maskGeometry = MaskGeometry(0.4f, 0.3f, 0.7f, 0.8f, feather = 0.5f, invert = true),
            maskAdditive = true,
            overlays = Overlays(
                texts = listOf(TextLayer(id = 1L, text = "TOKYO 35MM", x = 0.5f, y = 0.9f, style = TextStyle.MONO)),
                stickers = listOf(StickerLayer(id = 2L, emoji = "✦", x = 0.2f, y = 0.2f)),
            ),
            spots = listOf(Spot(id = 3L, x = 0.35f, y = 0.45f, radius = 0.05f, offsetX = 0.08f, offsetY = -0.04f)),
            layers = listOf(
                PhotoLayer(id = 5L, content = LayerContent.COLOUR, opacity = 0.8f, blendMode = LayerBlendMode.OVERLAY),
            ),
            adjustments = Adjustments(
                exposure = 0.3f,
                contrast = -0.1f,
                grain = 0.5f,
                grainSize = 0.8f,
                grainRoughness = 0.7f,
                grainColor = 0.4f,
                grainShadows = 0.9f,
            ),
            transform = Transform(
                rotation = 90,
                flipH = true,
                straighten = -2.5f,
                aspect = 4f / 5f,
                perspectiveV = 0.2f,
                perspectiveH = -0.15f,
            ),
            splitShadow = 0.15f,
            splitHighlight = -0.2f,
            colorGrading = ColorGrading(midtones = ColorWheel(35f, 0.3f), balance = 0.1f),
        )
        val snap = ProjectSnapshot(
            id = "snap-01",
            projectId = "proj-42",
            name = "Warm Film Draft",
            createdAt = 1735140000000L,
            state = state,
        )

        val json = SnapshotStore.toJson(snap)
        val restored = SnapshotStore.fromJson(json)
        assertNotNull(restored)
        assertEquals(snap.id, restored!!.id)
        assertEquals(snap.projectId, restored.projectId)
        assertEquals(snap.name, restored.name)
        assertEquals(snap.createdAt, restored.createdAt)
        assertEquals(state.lutKey, restored.state.lutKey)
        assertEquals(state.border.frameStyle, restored.state.border.frameStyle)
        assertEquals(state.border.showLutName, restored.state.border.showLutName)
        assertEquals(state.adjustments.grainSize, restored.state.adjustments.grainSize, 1e-4f)
        assertEquals(state.adjustments.grainRoughness, restored.state.adjustments.grainRoughness, 1e-4f)
        assertEquals(state.adjustments.grainColor, restored.state.adjustments.grainColor, 1e-4f)
        assertEquals(state.adjustments.grainShadows, restored.state.adjustments.grainShadows, 1e-4f)
        assertEquals(state.transform.rotation, restored.state.transform.rotation)
        assertEquals(state.transform.flipH, restored.state.transform.flipH)
        assertEquals(state.transform.straighten, restored.state.transform.straighten, 1e-4f)
        assertEquals(state.transform.aspect!!, restored.state.transform.aspect!!, 1e-4f)
        assertEquals(state.maskShape, restored.state.maskShape)
        assertEquals(state.maskGeometry.invert, restored.state.maskGeometry.invert)
        assertEquals(1, restored.state.overlays.texts.size)
        assertEquals("TOKYO 35MM", restored.state.overlays.texts[0].text)
        assertEquals(1, restored.state.spots.size)
        assertEquals(1, restored.state.layers.size)
        assertEquals(LayerBlendMode.OVERLAY, restored.state.layers[0].blendMode)

        // Malformed snapshot JSON returns null safely
        assertNull(SnapshotStore.fromJson(JSONObject("{}")))
        assertNull(SnapshotStore.fromJson(JSONObject("""{"id":"a","projectId":"b","name":"c"}""")))
    }

    // -------------------------------------------------------------------------
    // GpuPreviewParams helper sanity
    // -------------------------------------------------------------------------

    @Test
    fun gpuPreviewParamsDeltaDetection() {
        assertFalse(GpuPreviewParams().hasDelta)
        assertTrue(GpuPreviewParams(exposure = 0.2f).hasDelta)
        assertTrue(GpuPreviewParams(grain = 0.1f).hasDelta)

        val base = Adjustments(exposure = 0.1f, grain = 0.2f)
        val same = GpuPreviewParams.delta(base, base)
        assertFalse(same.hasDelta)

        val moved = GpuPreviewParams.delta(
            base.copy(exposure = 0.4f, grainSize = 0.8f),
            base,
        )
        assertTrue(moved.hasDelta)
        assertEquals(0.3f, moved.exposure, 1e-4f)
        assertEquals(0.8f, moved.grainSize, 1e-4f)
    }
}
