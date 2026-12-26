/**
 * Flow — filter engine.
 *
 * A preset is a small set of photographic parameters; [buildMatrix] folds them
 * into one ColorMatrix. Vignette, grain, sharpen and clarity are applied on the
 * bitmap afterwards because they are spatial, not per-pixel colour operations.
 */

package com.zyon.flow.edit

import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color

data class Preset(
    val id: String,
    val name: String,
    val saturation: Float = 1f,
    val contrast: Float = 1f,
    val brightness: Float = 1f,
    val warmth: Float = 0f,
    val fade: Float = 0f,
    val tintR: Float = 0f,
    val tintG: Float = 0f,
    val tintB: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
)

data class Adjustments(
    val exposure: Float = 0f,     // -1..1
    val contrast: Float = 0f,     // -1..1
    val saturation: Float = 0f,   // -1..1
    val warmth: Float = 0f,       // -1..1
    val fade: Float = 0f,         // 0..1
    val vignette: Float = 0f,     // 0..1
    val grain: Float = 0f,        // 0..1
    /** Multi-pixel grain cluster scale (0 = fine 1px, 1 = chunky 3px). */
    val grainSize: Float = 0.5f,      // 0..1
    /** Smooth Gaussian-like (0) vs clumped high-variance film grain (1). */
    val grainRoughness: Float = 0.5f, // 0..1
    /** Monochrome silver-halide (0) vs per-channel RGB chroma noise (1). */
    val grainColor: Float = 0f,       // 0..1
    /** Uniform grain (0) vs shadow/midtone-weighted with cleaner highlights (1). */
    val grainShadows: Float = 0.5f,   // 0..1
    val sharpen: Float = 0f,
    /** Medium-radius detail: Lightroom's Texture. */
    val texture: Float = 0f,      // 0..1
    val clarity: Float = 0f,      // 0..1
    val highlights: Float = 0f,   // -1..1
    val shadows: Float = 0f,      // -1..1
    /** Moves the white point: punches the top of the range. */
    val whites: Float = 0f,       // -1..1
    /** Moves the black point: sets how deep the shadows sit. */
    val blacks: Float = 0f,       // -1..1
    /** Removes atmospheric haze. Negative adds it, which is a look in itself. */
    val dehaze: Float = 0f,       // -1..1
    /** Colour noise reduction, the kind that shows up as speckle in shadows. */
    val denoiseColour: Float = 0f, // 0..1
    /** Luminance noise reduction. Softer, blurs detail as it rises. */
    val denoiseLuma: Float = 0f,   // 0..1
    /** How much of the sharpening is restricted to real edges. */
    val sharpenMask: Float = 0f,   // 0..1
    val vibrance: Float = 0f,     // -1..1
    val hueShift: Float = 0f,     // -1..1  (one full turn)
)

val Presets: List<Preset> = listOf(
    Preset("original", "Original"),
    Preset("fade", "Fade", saturation = 0.82f, contrast = 0.88f, brightness = 1.04f, fade = 0.16f),
    Preset("noir", "Noir", saturation = 0f, contrast = 1.22f, brightness = 0.98f, vignette = 0.28f, grain = 0.18f),
    Preset("film", "Film", saturation = 0.9f, contrast = 1.06f, brightness = 1.02f, warmth = 0.08f, fade = 0.1f, grain = 0.16f),
    Preset("warm", "Warm", saturation = 1.05f, contrast = 1.04f, warmth = 0.22f),
    Preset("cool", "Cool", saturation = 0.98f, contrast = 1.05f, warmth = -0.22f),
    Preset("vintage", "Vintage", saturation = 0.72f, contrast = 0.94f, brightness = 1.03f, warmth = 0.14f, fade = 0.24f, grain = 0.2f),
    Preset("mono", "Mono", saturation = 0f, contrast = 1.1f, brightness = 1.02f),
    Preset("sepia", "Sepia", saturation = 0.35f, contrast = 0.98f, warmth = 0.3f, tintR = 0.06f, tintB = -0.04f),
    Preset("chrome", "Chrome", saturation = 1.15f, contrast = 1.18f, brightness = 1.0f),
    Preset("matte", "Matte", saturation = 0.86f, contrast = 0.9f, brightness = 1.05f, fade = 0.3f),
    Preset("punch", "Punch", saturation = 1.35f, contrast = 1.22f, brightness = 0.98f),
    Preset("soft", "Soft", saturation = 0.9f, contrast = 0.92f, brightness = 1.06f, fade = 0.12f),
    Preset("retro", "Retro", saturation = 0.8f, contrast = 1.02f, warmth = 0.18f, fade = 0.18f, tintG = 0.02f),
    Preset("dusk", "Dusk", saturation = 0.95f, contrast = 1.08f, brightness = 0.97f, warmth = -0.1f, tintB = 0.05f),
    Preset("dawn", "Dawn", saturation = 1.0f, contrast = 1.03f, brightness = 1.04f, warmth = 0.12f, tintR = 0.04f),
    Preset("clean", "Clean", saturation = 1.02f, contrast = 1.02f, brightness = 1.02f),
    Preset("bold", "Bold", saturation = 1.2f, contrast = 1.3f, brightness = 0.96f, vignette = 0.18f),
)

fun presetById(id: String?): Preset = Presets.firstOrNull { it.id == id } ?: Presets.first()

/**
 * Pure-Kotlin 4x5 colour matrix builder shared by bitmap rendering and .cube LUT baking.
 * Split tone and 3-way colour grading run per pixel in [BlendMath.applyToneRgb] so
 * shadows, midtones and highlights are weighted by real luminance.
 */
fun buildColorMatrixValues(
    preset: Preset,
    adj: Adjustments,
): FloatArray {
    var m = identityColorMatrix()

    val brightness = (preset.brightness * (1f + adj.exposure * 0.55f)).coerceIn(0.2f, 2.4f)
    val contrast = (preset.contrast * (1f + adj.contrast * 0.6f)).coerceIn(0.3f, 2.4f)
    val saturation = (preset.saturation * (1f + adj.saturation * 0.75f)).coerceIn(0f, 2.4f)
    val fade = (preset.fade + adj.fade * 0.55f).coerceIn(0f, 0.6f)
    val warmth = (preset.warmth + adj.warmth * 0.6f).coerceIn(-0.6f, 0.6f)

    // brightness
    if (kotlin.math.abs(brightness - 1f) > 1e-4f) {
        m = postConcatMatrix(
            m,
            floatArrayOf(
                brightness, 0f, 0f, 0f, 0f,
                0f, brightness, 0f, 0f, 0f,
                0f, 0f, brightness, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }

    // contrast around mid-grey, then fade lifts the floor toward a matte look
    val c = contrast
    val t = (1f - c) * 127.5f + fade * 45f
    if (kotlin.math.abs(c - 1f) > 1e-4f || kotlin.math.abs(t) > 1e-4f) {
        m = postConcatMatrix(
            m,
            floatArrayOf(
                c, 0f, 0f, 0f, t,
                0f, c, 0f, 0f, t,
                0f, 0f, c, 0f, t,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }

    // saturation (Android ColorMatrix Rec.709 weights)
    if (kotlin.math.abs(saturation - 1f) > 1e-4f) {
        m = postConcatMatrix(m, saturationMatrixValues(saturation))
    }

    // warmth + tint
    val rShift = warmth * 34f + preset.tintR * 255f
    val gShift = preset.tintG * 255f
    val bShift = -warmth * 34f + preset.tintB * 255f
    if (kotlin.math.abs(rShift) > 1e-4f || kotlin.math.abs(gShift) > 1e-4f || kotlin.math.abs(bShift) > 1e-4f) {
        m = postConcatMatrix(
            m,
            floatArrayOf(
                1f, 0f, 0f, 0f, rShift,
                0f, 1f, 0f, 0f, gShift,
                0f, 0f, 1f, 0f, bShift,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
    }

    // desaturate slightly as fade grows, for the washed matte look
    if (fade > 0f) {
        m = postConcatMatrix(m, saturationMatrixValues(1f - fade * 0.35f))
    }

    return m
}

fun isIdentityColorMatrix(m: FloatArray): Boolean {
    for (r in 0..3) {
        for (c in 0..4) {
            val expected = if (r == c) 1f else 0f
            if (kotlin.math.abs(m[r * 5 + c] - expected) > 1e-4f) return false
        }
    }
    return true
}

/** Apply a 4x5 Android-convention colour matrix (offset in 0..255) to 0..1 RGB. */
fun applyColorMatrixRgb(m: FloatArray, r: Float, g: Float, b: Float, out: FloatArray) {
    val inv255 = 1f / 255f
    out[0] = (m[0] * r + m[1] * g + m[2] * b + m[4] * inv255).coerceIn(0f, 1f)
    out[1] = (m[5] * r + m[6] * g + m[7] * b + m[9] * inv255).coerceIn(0f, 1f)
    out[2] = (m[10] * r + m[11] * g + m[12] * b + m[14] * inv255).coerceIn(0f, 1f)
}

private fun identityColorMatrix(): FloatArray = floatArrayOf(
    1f, 0f, 0f, 0f, 0f,
    0f, 1f, 0f, 0f, 0f,
    0f, 0f, 1f, 0f, 0f,
    0f, 0f, 0f, 1f, 0f,
)

private fun saturationMatrixValues(sat: Float): FloatArray {
    val invSat = 1f - sat
    val r = 0.213f * invSat
    val g = 0.715f * invSat
    val b = 0.072f * invSat
    return floatArrayOf(
        r + sat, g, b, 0f, 0f,
        r, g + sat, b, 0f, 0f,
        r, g, b + sat, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
}

/** Compute post * pre in 4x5 affine colour-matrix form (matches Android ColorMatrix.postConcat). */
private fun postConcatMatrix(pre: FloatArray, post: FloatArray): FloatArray {
    val out = FloatArray(20)
    for (row in 0..3) {
        val ro = row * 5
        val p0 = post[ro]
        val p1 = post[ro + 1]
        val p2 = post[ro + 2]
        val p3 = post[ro + 3]
        for (col in 0..3) {
            out[ro + col] = p0 * pre[col] + p1 * pre[5 + col] + p2 * pre[10 + col] + p3 * pre[15 + col]
        }
        out[ro + 4] = p0 * pre[4] + p1 * pre[9] + p2 * pre[14] + p3 * pre[19] + post[ro + 4]
    }
    return out
}

/**
 * Fold preset + manual adjustments into one Android 4x5 colour matrix.
 * Legacy [splitShadow]/[splitHighlight] parameters are kept for source compatibility
 * and now applied with luminance weighting in [ImageOps.applyTone].
 */
fun buildMatrix(
    preset: Preset,
    adj: Adjustments,
    @Suppress("UNUSED_PARAMETER") splitShadow: Float = 0f,
    @Suppress("UNUSED_PARAMETER") splitHighlight: Float = 0f,
): android.graphics.ColorMatrix = android.graphics.ColorMatrix(buildColorMatrixValues(preset, adj))

fun effectiveVignette(preset: Preset, adj: Adjustments): Float =
    (preset.vignette + adj.vignette * 0.8f).coerceIn(0f, 1f)

fun effectiveGrain(preset: Preset, adj: Adjustments): Float =
    (preset.grain + adj.grain * 0.8f).coerceIn(0f, 1f)

/** Swatch colour for the preset tile. */
fun swatchColor(preset: Preset): Color {
    val base = 0.62f
    val r = (base + preset.warmth * 0.25f + preset.tintR).coerceIn(0f, 1f)
    val g = (base + preset.tintG).coerceIn(0f, 1f)
    val b = (base - preset.warmth * 0.25f + preset.tintB).coerceIn(0f, 1f)
    return if (preset.saturation < 0.2f) {
        Color(AndroidColor.rgb(150, 148, 144))
    } else {
        Color(AndroidColor.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt()))
    }
}
