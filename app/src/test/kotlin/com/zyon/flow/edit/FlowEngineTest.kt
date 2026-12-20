package com.zyon.flow.edit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter

class FlowEngineTest {

    @Test
    fun blendModesBehaveAsExpected() {
        val out = FloatArray(3)

        // Opacity 0 always preserves base
        BlendMath.blendRgb(0.3f, 0.5f, 0.7f, 0.9f, 0.1f, 0.2f, LayerBlendMode.MULTIPLY, 0f, out)
        assertEquals(0.3f, out[0], 1e-4f)
        assertEquals(0.5f, out[1], 1e-4f)
        assertEquals(0.7f, out[2], 1e-4f)

        // Multiply darkens
        BlendMath.blendRgb(0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, LayerBlendMode.MULTIPLY, 1f, out)
        assertEquals(0.25f, out[0], 1e-4f)

        // Screen brightens
        BlendMath.blendRgb(0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, LayerBlendMode.SCREEN, 1f, out)
        assertEquals(0.75f, out[0], 1e-4f)

        // Luminosity adopts top luma while preserving base red dominance
        BlendMath.blendRgb(0.8f, 0.2f, 0.2f, 0.7f, 0.7f, 0.7f, LayerBlendMode.LUMINOSITY, 1f, out)
        val lOut = out[0] * 0.299f + out[1] * 0.587f + out[2] * 0.114f
        assertEquals(0.7f, lOut, 0.02f)
        assertTrue(out[0] > out[1] && out[0] > out[2])
    }

    @Test
    fun threeWayColorGradingIsLuminanceWeighted() {
        // Warm red shadows, cool blue highlights
        val grading = ColorGrading(
            shadows = ColorWheel(hue = 0f, sat = 1f),
            highlights = ColorWheel(hue = 240f, sat = 1f),
        )
        val prep = grading.prepared()
        val darkOut = FloatArray(3)
        val brightOut = FloatArray(3)

        BlendMath.applyToneRgb(
            0.12f, 0.12f, 0.12f,
            0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f,
            prep, darkOut,
        )
        BlendMath.applyToneRgb(
            0.88f, 0.88f, 0.88f,
            0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f,
            prep, brightOut,
        )

        assertTrue("Shadows should shift warm/red", darkOut[0] > darkOut[2] + 0.05f)
        assertTrue("Highlights should shift cool/blue", brightOut[2] > brightOut[0] + 0.05f)
    }

    @Test
    fun legacySplitToneDoesNotCancelOut() {
        val darkOut = FloatArray(3)
        val brightOut = FloatArray(3)

        BlendMath.applyToneRgb(
            0.15f, 0.15f, 0.15f,
            0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f,
            splitShadow = 1f, splitHighlight = 1f,
            grading = null, out = darkOut,
        )
        BlendMath.applyToneRgb(
            0.85f, 0.85f, 0.85f,
            0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f,
            splitShadow = 1f, splitHighlight = 1f,
            grading = null, out = brightOut,
        )

        assertTrue("Positive splitShadow should cool darks", darkOut[2] > darkOut[0] + 0.05f)
        assertTrue("Positive splitHighlight should warm brights", brightOut[0] > brightOut[2] + 0.05f)
    }

    @Test
    fun colorGradingJsonRoundTrip() {
        val g = ColorGrading(
            shadows = ColorWheel(hue = 215f, sat = 0.65f),
            midtones = ColorWheel(hue = 38f, sat = 0.25f),
            highlights = ColorWheel(hue = 52f, sat = 0.45f),
            balance = -0.3f,
        )
        val decoded = ColorGrading.decode(ColorGrading.encode(g))
        assertEquals(g.shadows.hue, decoded.shadows.hue, 1e-3f)
        assertEquals(g.shadows.sat, decoded.shadows.sat, 1e-3f)
        assertEquals(g.midtones.hue, decoded.midtones.hue, 1e-3f)
        assertEquals(g.highlights.sat, decoded.highlights.sat, 1e-3f)
        assertEquals(g.balance, decoded.balance, 1e-3f)
        assertTrue(ColorGrading.decode("not-json").isIdentity)
    }

    @Test
    fun bakeFullLookProducesValidRoundTrippableCube() {
        // Identity state -> identity cube
        val idLut = CubeIO.bakeFullLook(EditState(), size = 5)
        val sample = idLut.sample(0.25f, 0.5f, 0.75f)
        assertEquals(0.25f, sample[0], 1e-3f)
        assertEquals(0.5f, sample[1], 1e-3f)
        assertEquals(0.75f, sample[2], 1e-3f)
        assertFalse(CubeIO.hasBakeableLook(EditState(), null))

        // Full look without any base cube: adjustments + colour wheels + curves + colour layer with Screen blend
        val state = EditState(
            adjustments = Adjustments(exposure = 0.2f, contrast = 0.15f),
            colorGrading = ColorGrading(
                shadows = ColorWheel(hue = 210f, sat = 0.5f),
                highlights = ColorWheel(hue = 40f, sat = 0.4f),
            ),
            curves = Curves(
                master = Curve(listOf(CurvePoint(0f, 0.05f), CurvePoint(0.5f, 0.55f), CurvePoint(1f, 0.98f))),
            ),
            layers = listOf(
                PhotoLayer(
                    id = 1L,
                    content = LayerContent.COLOUR,
                    opacity = 0.5f,
                    blendMode = LayerBlendMode.SCREEN,
                    adjustments = Adjustments(warmth = 0.3f),
                ),
            ),
        )
        assertTrue(CubeIO.hasBakeableLook(state, null))

        val baked = CubeIO.bakeFullLook(state, size = 9)
        val baos = ByteArrayOutputStream()
        CubeIO.export(baked, OutputStreamWriter(baos), "Flow Test Look")
        val parsed = CubeIO.parse(ByteArrayInputStream(baos.toByteArray())).getOrThrow()

        assertEquals(9, parsed.size)
        assertEquals("Flow Test Look", parsed.title)
        val restored = Lut(parsed.size, parsed.data)
        val s1 = baked.sample(0.3f, 0.4f, 0.5f)
        val s2 = restored.sample(0.3f, 0.4f, 0.5f)
        assertEquals(s1[0], s2[0], 1e-4f)
        assertEquals(s1[1], s2[1], 1e-4f)
        assertEquals(s1[2], s2[2], 1e-4f)
    }

    @Test
    fun colorMatrixIdentityAndExposure() {
        val id = buildColorMatrixValues(Preset("original", "Original"), Adjustments())
        assertTrue(isIdentityColorMatrix(id))

        val bright = buildColorMatrixValues(Preset("original", "Original"), Adjustments(exposure = 0.5f))
        assertFalse(isIdentityColorMatrix(bright))
        val out = FloatArray(3)
        applyColorMatrixRgb(bright, 0.4f, 0.4f, 0.4f, out)
        assertTrue(out[0] > 0.45f)
    }

    @Test
    fun curveMonotonicityAndHslGreyImmunity() {
        val sCurve = Curve(
            listOf(
                CurvePoint(0f, 0f),
                CurvePoint(0.25f, 0.18f),
                CurvePoint(0.75f, 0.84f),
                CurvePoint(1f, 1f),
            ),
        ).lut()
        for (i in 1..255) {
            assertTrue("Curve must stay monotone at $i", sCurve[i] >= sCurve[i - 1])
        }

        val hsl = Hsl().with(HslBand.RED, HslShift(hue = 0.8f, saturation = 0.8f, luminance = 0.5f))
        val prep = hsl.prepare()
        val grey = FloatArray(3)
        prep.applyRgb(0.5f, 0.5f, 0.5f, grey)
        assertEquals(0.5f, grey[0], 1e-4f)
        assertEquals(0.5f, grey[1], 1e-4f)
        assertEquals(0.5f, grey[2], 1e-4f)
    }

    @Test
    fun maskSnapshotIsIsolatedFromMutation() {
        val mask = MaskData(32, 32)
        mask.paint(0.5f, 0.5f, 0.25f)
        val snap = mask.snapshot()
        mask.clear()
        assertFalse(mask.hasContent())
        assertTrue(snap.hasContent())
        assertTrue(snap.sample(0.5f, 0.5f) > 0.8f)
    }

    @Test
    fun layerCodecAndRecipePreserveBlendModeAndGrading() {
        val layers = listOf(
            PhotoLayer(
                id = 42L,
                content = LayerContent.CUBE,
                opacity = 0.7f,
                blendMode = LayerBlendMode.SOFT_LIGHT,
                lutKey = "kodak_portra",
                lutIntensity = 0.8f,
            ),
        )
        val decoded = LayerCodec.decode(LayerCodec.encode(layers))
        assertEquals(1, decoded.size)
        assertEquals(LayerBlendMode.SOFT_LIGHT, decoded[0].blendMode)
        assertEquals(0.7f, decoded[0].opacity, 1e-4f)

        // Legacy JSON without blendMode falls back cleanly to NORMAL
        val legacy = """[{"id":7,"content":"EFFECT","effectId":"halation"}]"""
        val legacyDecoded = LayerCodec.decode(legacy)
        assertEquals(LayerBlendMode.NORMAL, legacyDecoded[0].blendMode)

        val state = EditState(
            colorGrading = ColorGrading(midtones = ColorWheel(120f, 0.5f), balance = 0.2f),
            layers = layers,
        )
        val recipe = Recipe.from("Cinema", state)
        val applied = recipe.applyTo(EditState())
        assertEquals(120f, applied.colorGrading.midtones.hue, 1e-3f)
        assertEquals(0.2f, applied.colorGrading.balance, 1e-3f)
        assertEquals(LayerBlendMode.SOFT_LIGHT, applied.layers[0].blendMode)
    }

    @Test
    fun appLanguageTagResolution() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(""))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("ja"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en-US"))
        assertEquals(AppLanguage.PORTUGUESE, AppLanguage.fromTag("pt-BR"))
        assertEquals(AppLanguage.SPANISH, AppLanguage.fromTag("es_MX"))
        assertEquals(AppLanguage.FRENCH, AppLanguage.fromTag("fr"))
        assertEquals(AppLanguage.GERMAN, AppLanguage.fromTag("DE-at"))
    }
}
