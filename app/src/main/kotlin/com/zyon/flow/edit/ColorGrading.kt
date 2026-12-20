/**
 * Flow — 3-way colour grading (shadows / midtones / highlights wheels),
 * layer blend modes, and mask targets.
 *
 * Pure Kotlin with no Android Bitmap dependency so both the bitmap pipeline
 * and 3D .cube LUT baking share the exact same pixel math and run under JVM tests.
 */

package com.zyon.flow.edit

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Which pipeline stages receive the active mask. */
enum class MaskTarget(val label: String) {
    EFFECT("Effect"),
    ADJUSTMENTS("Adjust"),
    BOTH("Both"),
}

/** Per-layer compositing blend mode. */
enum class LayerBlendMode(val label: String) {
    NORMAL("Normal"),
    MULTIPLY("Multiply"),
    SCREEN("Screen"),
    OVERLAY("Overlay"),
    SOFT_LIGHT("Soft Light"),
    LUMINOSITY("Luminosity"),
    ;

    val isNormal: Boolean get() = this == NORMAL
}

/** One tonal colour wheel: [hue] in degrees [0, 360), [sat] in [0, 1]. */
data class ColorWheel(
    val hue: Float = 0f,
    val sat: Float = 0f,
) {
    val isNeutral: Boolean get() = sat < 0.004f

    /**
     * Zero-luma chromatic RGB tint offset for this wheel.
     * Subtracting Rec.601 luminance keeps exposure steady while pushing colour.
     */
    fun tintOffset(scale: Float = 0.30f): FloatArray {
        if (isNeutral) return floatArrayOf(0f, 0f, 0f)
        val h = ((hue % 360f) + 360f) % 360f
        val x = 1f - abs(((h / 60f) % 2f) - 1f)
        var r = 0f
        var g = 0f
        var b = 0f
        when {
            h < 60f -> { r = 1f; g = x }
            h < 120f -> { r = x; g = 1f }
            h < 180f -> { g = 1f; b = x }
            h < 240f -> { g = x; b = 1f }
            h < 300f -> { r = x; b = 1f }
            else -> { r = 1f; b = x }
        }
        val l = r * 0.299f + g * 0.587f + b * 0.114f
        val strength = sat.coerceIn(0f, 1f) * scale
        return floatArrayOf(
            (r - l) * strength,
            (g - l) * strength,
            (b - l) * strength,
        )
    }
}

/** Three-zone tonal colour grading plus shadow/highlight balance (-1..1). */
data class ColorGrading(
    val shadows: ColorWheel = ColorWheel(),
    val midtones: ColorWheel = ColorWheel(),
    val highlights: ColorWheel = ColorWheel(),
    /** Shifts the shadow/highlight crossover point (-1 = more highlights, +1 = more shadows). */
    val balance: Float = 0f,
) {
    val isIdentity: Boolean
        get() = shadows.isNeutral && midtones.isNeutral && highlights.isNeutral

    /**
     * Precomputed tint offsets so inner pixel loops do zero allocations or trig.
     * Layout: [shR, shG, shB, midR, midG, midB, hiR, hiG, hiB, pivot].
     */
    fun prepared(): FloatArray {
        val sh = shadows.tintOffset(0.34f)
        val mid = midtones.tintOffset(0.28f)
        val hi = highlights.tintOffset(0.34f)
        val pivot = (0.5f + balance.coerceIn(-1f, 1f) * 0.25f).coerceIn(0.20f, 0.80f)
        return floatArrayOf(
            sh[0], sh[1], sh[2],
            mid[0], mid[1], mid[2],
            hi[0], hi[1], hi[2],
            pivot,
        )
    }

    companion object {
        fun encode(g: ColorGrading): String {
            if (g.isIdentity && abs(g.balance) < 0.004f) return ""
            return JSONObject().apply {
                put("shH", g.shadows.hue.toDouble())
                put("shS", g.shadows.sat.toDouble())
                put("mdH", g.midtones.hue.toDouble())
                put("mdS", g.midtones.sat.toDouble())
                put("hiH", g.highlights.hue.toDouble())
                put("hiS", g.highlights.sat.toDouble())
                put("bal", g.balance.toDouble())
            }.toString()
        }

        fun decode(json: String?): ColorGrading {
            if (json.isNullOrBlank()) return ColorGrading()
            return runCatching {
                val o = JSONObject(json)
                ColorGrading(
                    shadows = ColorWheel(
                        hue = o.optDouble("shH", 0.0).toFloat(),
                        sat = o.optDouble("shS", 0.0).toFloat().coerceIn(0f, 1f),
                    ),
                    midtones = ColorWheel(
                        hue = o.optDouble("mdH", 0.0).toFloat(),
                        sat = o.optDouble("mdS", 0.0).toFloat().coerceIn(0f, 1f),
                    ),
                    highlights = ColorWheel(
                        hue = o.optDouble("hiH", 0.0).toFloat(),
                        sat = o.optDouble("hiS", 0.0).toFloat().coerceIn(0f, 1f),
                    ),
                    balance = o.optDouble("bal", 0.0).toFloat().coerceIn(-1f, 1f),
                )
            }.getOrDefault(ColorGrading())
        }
    }
}

/** Pure-Kotlin colour blending and single-pixel tone math shared across render and LUT baking. */
object BlendMath {

    fun blendChannel(base: Float, top: Float, mode: LayerBlendMode): Float = when (mode) {
        LayerBlendMode.NORMAL -> top
        LayerBlendMode.MULTIPLY -> base * top
        LayerBlendMode.SCREEN -> 1f - (1f - base) * (1f - top)
        LayerBlendMode.OVERLAY ->
            if (base < 0.5f) 2f * base * top else 1f - 2f * (1f - base) * (1f - top)
        LayerBlendMode.SOFT_LIGHT ->
            (1f - 2f * top) * base * base + 2f * top * base
        LayerBlendMode.LUMINOSITY -> top
    }

    /**
     * Blend [top] over [base] using [mode] and [amount] (0..1), writing RGB (0..1) into [out].
     * Luminosity mode replaces base luminance with top luminance while keeping base chroma.
     */
    fun blendRgb(
        br: Float,
        bg: Float,
        bb: Float,
        tr: Float,
        tg: Float,
        tb: Float,
        mode: LayerBlendMode,
        amount: Float,
        out: FloatArray,
    ) {
        val k = amount.coerceIn(0f, 1f)
        if (k <= 0.001f) {
            out[0] = br
            out[1] = bg
            out[2] = bb
            return
        }
        var rr: Float
        var rg: Float
        var rb: Float
        if (mode == LayerBlendMode.LUMINOSITY) {
            val lBase = br * 0.299f + bg * 0.587f + bb * 0.114f
            val lTop = tr * 0.299f + tg * 0.587f + tb * 0.114f
            val d = lTop - lBase
            rr = br + d
            rg = bg + d
            rb = bb + d
            // Clip out-of-gamut channels smoothly back toward lTop (W3C ClipColor).
            val mn = min(rr, min(rg, rb))
            val mx = max(rr, max(rg, rb))
            if (mn < 0f && lTop > mn) {
                val s = lTop / (lTop - mn)
                rr = lTop + (rr - lTop) * s
                rg = lTop + (rg - lTop) * s
                rb = lTop + (rb - lTop) * s
            }
            if (mx > 1f && mx > lTop) {
                val s = (1f - lTop) / (mx - lTop)
                rr = lTop + (rr - lTop) * s
                rg = lTop + (rg - lTop) * s
                rb = lTop + (rb - lTop) * s
            }
        } else {
            rr = blendChannel(br, tr, mode)
            rg = blendChannel(bg, tg, mode)
            rb = blendChannel(bb, tb, mode)
        }
        out[0] = (br + (rr - br) * k).coerceIn(0f, 1f)
        out[1] = (bg + (rg - bg) * k).coerceIn(0f, 1f)
        out[2] = (bb + (rb - bb) * k).coerceIn(0f, 1f)
    }

    /**
     * Per-pixel luminance-dependent tone controls + real luminance-weighted
     * split tone & 3-way colour grading. Precomputed [hueCos]/[hueSin] keep hot
     * loops trig-free.
     */
    fun applyToneRgb(
        rIn: Float,
        gIn: Float,
        bIn: Float,
        highlights: Float,
        shadows: Float,
        vibrance: Float,
        hueShift: Float,
        hueCos: Float,
        hueSin: Float,
        whites: Float,
        blacks: Float,
        splitShadow: Float,
        splitHighlight: Float,
        grading: FloatArray?,
        out: FloatArray,
    ) {
        var r = rIn
        var g = gIn
        var b = bIn
        val l = (r * 0.299f + g * 0.587f + b * 0.114f).coerceIn(0f, 1f)

        if (whites != 0f) {
            val t = ((l - 0.25f) / 0.75f).coerceIn(0f, 1f)
            val wgt = t * t * (3f - 2f * t)
            val shift = whites * wgt * 0.42f
            r += shift
            g += shift
            b += shift
        }
        if (blacks != 0f) {
            val lift = -blacks * 0.22f
            r += lift
            g += lift
            b += lift
            if (blacks > 0f) {
                val grip = (1f - l) * blacks * 0.35f
                r -= grip * r
                g -= grip * g
                b -= grip * b
            }
        }
        if (shadows != 0f) {
            val k = shadows * (1f - l) * 0.45f
            r += k
            g += k
            b += k
        }
        if (highlights != 0f) {
            val k = highlights * l * 0.45f
            r += k
            g += k
            b += k
        }
        if (vibrance != 0f) {
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val sat = mx - mn
            val boost = vibrance * (1f - sat) * 1.1f
            val avg = (r + g + b) / 3f
            r += (r - avg) * boost
            g += (g - avg) * boost
            b += (b - avg) * boost
        }
        if (hueShift != 0f) {
            val nr = (0.299f + 0.701f * hueCos + 0.168f * hueSin) * r +
                (0.587f - 0.587f * hueCos + 0.330f * hueSin) * g +
                (0.114f - 0.114f * hueCos - 0.497f * hueSin) * b
            val ng = (0.299f - 0.299f * hueCos - 0.328f * hueSin) * r +
                (0.587f + 0.413f * hueCos + 0.035f * hueSin) * g +
                (0.114f - 0.114f * hueCos + 0.292f * hueSin) * b
            val nb = (0.299f - 0.300f * hueCos + 1.250f * hueSin) * r +
                (0.587f - 0.588f * hueCos - 1.050f * hueSin) * g +
                (0.114f + 0.886f * hueCos - 0.203f * hueSin) * b
            r = nr
            g = ng
            b = nb
        }

        // Real luminance-weighted split tone (legacy sliders) & 3-way colour grading.
        val hasSplit = abs(splitShadow) >= 0.004f || abs(splitHighlight) >= 0.004f
        if (hasSplit || grading != null) {
            val lNow = (r * 0.299f + g * 0.587f + b * 0.114f).coerceIn(0f, 1f)
            val pivot = grading?.get(9) ?: 0.5f
            val shT = ((pivot - lNow) / pivot).coerceIn(0f, 1f)
            val hiT = ((lNow - pivot) / (1f - pivot)).coerceIn(0f, 1f)
            val wSh = shT * shT
            val wHi = hiT * hiT
            val wMid = (4f * lNow * (1f - lNow)).coerceIn(0f, 1f)

            if (hasSplit) {
                // Shadow: + teal (cool), - orange (warm). Highlight: + warm, - cool.
                val sh = splitShadow.coerceIn(-1f, 1f) * 0.16f * wSh
                val hi = splitHighlight.coerceIn(-1f, 1f) * 0.16f * wHi
                r += hi - sh
                g += (hi + sh) * 0.15f
                b += sh - hi
            }
            if (grading != null) {
                r += grading[0] * wSh + grading[3] * wMid + grading[6] * wHi
                g += grading[1] * wSh + grading[4] * wMid + grading[7] * wHi
                b += grading[2] * wSh + grading[5] * wMid + grading[8] * wHi
            }
        }

        out[0] = r.coerceIn(0f, 1f)
        out[1] = g.coerceIn(0f, 1f)
        out[2] = b.coerceIn(0f, 1f)
    }

    /** Convenience for precomputing hue rotation cos/sin once outside loops. */
    fun hueCosSin(hueShift: Float): Pair<Float, Float> {
        if (abs(hueShift) < 0.004f) return 1f to 0f
        val ang = hueShift * Math.PI.toFloat() * 2f
        return cos(ang) to sin(ang)
    }
}
