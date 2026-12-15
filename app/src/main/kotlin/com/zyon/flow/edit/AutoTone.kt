/**
 * Flow — one-tap auto tone.
 *
 * Looks at the histogram and the channel means of the photo and proposes values
 * for the same sliders a person would reach for first: exposure to centre the
 * midtones, warmth to neutralise a colour cast, and whites/blacks to use the ends
 * of the range instead of leaving a gap.
 *
 * Deliberately conservative. Auto that overshoots is worse than no auto, so every
 * number is clamped and nothing that is already good gets touched.
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import kotlin.math.abs

object AutoTone {

    /** Result of a measurement pass; all values are 0..1 unless noted. */
    private class Stats(
        val p02: Float,
        val p10: Float,
        val p25: Float,
        val medianLuma: Float,
        val p75: Float,
        val p90: Float,
        val p98: Float,
        val clippedHi: Float,
        val crushedLo: Float,
        val midMeanR: Float,
        val midMeanB: Float,
        val meanSat: Float,
    )

    fun suggest(src: Bitmap): Adjustments {
        val stats = measure(src) ?: return Adjustments()
        return fromStats(stats)
    }

    private fun measure(src: Bitmap): Stats? {
        if (src.width <= 0 || src.height <= 0) return null
        val small = ImageOps.sampleForHistogram(src, 240)
        val w = small.width
        val h = small.height
        val px = IntArray(w * h)
        try {
            if (w <= 0 || h <= 0) return null
            small.getPixels(px, 0, w, 0, 0, w, h)
        } finally {
            if (small !== src) small.recycle()
        }

        val n = px.size
        if (n == 0) return null
        val hist = IntArray(256)
        var midR = 0.0
        var midB = 0.0
        var midCount = 0
        var allR = 0.0
        var allB = 0.0
        var sumSat = 0.0
        var clippedHiCount = 0
        var crushedLoCount = 0

        val inv255 = 1f / 255f
        for (i in px.indices) {
            val p = px[i]
            val r = ((p shr 16) and 0xFF) * inv255
            val g = ((p shr 8) and 0xFF) * inv255
            val b = (p and 0xFF) * inv255
            val l = (r * 0.299f + g * 0.587f + b * 0.114f).coerceIn(0f, 1f)
            val bin = (l * 255f + 0.5f).toInt().coerceIn(0, 255)
            hist[bin]++

            if (l > 0.96f) clippedHiCount++
            if (l < 0.04f) crushedLoCount++

            allR += r
            allB += b
            if (l in 0.12f..0.88f) {
                midR += r
                midB += b
                midCount++
            }
            val mx = maxOf(r, maxOf(g, b))
            val mn = minOf(r, minOf(g, b))
            sumSat += (mx - mn)
        }

        fun percentile(q: Float): Float {
            val target = (q * n).toInt().coerceIn(1, n)
            var acc = 0
            for (b in 0..255) {
                acc += hist[b]
                if (acc >= target) return b / 255f
            }
            return 1f
        }

        val useMid = midCount >= (n / 10).coerceAtLeast(1)
        val mr = if (useMid) (midR / midCount).toFloat() else (allR / n).toFloat()
        val mb = if (useMid) (midB / midCount).toFloat() else (allB / n).toFloat()

        return Stats(
            p02 = percentile(0.02f),
            p10 = percentile(0.10f),
            p25 = percentile(0.25f),
            medianLuma = percentile(0.50f),
            p75 = percentile(0.75f),
            p90 = percentile(0.90f),
            p98 = percentile(0.98f),
            clippedHi = clippedHiCount.toFloat() / n,
            crushedLo = crushedLoCount.toFloat() / n,
            midMeanR = mr,
            midMeanB = mb,
            meanSat = (sumSat / n).toFloat(),
        )
    }

    private fun fromStats(s: Stats): Adjustments {
        fun clean(v: Float, deadZone: Float = 0.02f): Float =
            if (abs(v) < deadZone) 0f else v

        // ---- 1. Exposure: gently centre midtones without blowing highlights or crushing darks.
        val target = 0.46f
        var exposure = 0f
        if (s.medianLuma > 0.03f && abs(s.medianLuma - target) > 0.04f) {
            val ratio = target / s.medianLuma
            var raw = (kotlin.math.ln(ratio.toDouble()) / kotlin.math.ln(2.0)).toFloat() * 0.34f
            // Dampen positive exposure when highlights are already close to clipping.
            if (raw > 0f) {
                val headroom = ((0.96f - s.p98) / 0.16f).coerceIn(0.20f, 1f)
                raw *= headroom
            } else {
                // Dampen negative exposure when shadows are already deep.
                val floor = ((s.p02 - 0.02f) / 0.14f).coerceIn(0.25f, 1f)
                raw *= floor
            }
            exposure = clean(raw.coerceIn(-0.42f, 0.42f))
        }

        // Estimate shifted key percentiles after exposure so downstream sliders cooperate.
        val expMul = (1f + exposure * 0.55f).coerceIn(0.5f, 1.5f)
        val estP98 = (s.p98 * expMul).coerceIn(0f, 1f)
        val estP90 = (s.p90 * expMul).coerceIn(0f, 1f)
        val estP10 = (s.p10 * expMul).coerceIn(0f, 1f)
        val estP02 = (s.p02 * expMul).coerceIn(0f, 1f)

        // ---- 2. Highlights: gently recover hot or clipping highlights.
        var highlights = 0f
        if (estP98 > 0.93f || s.clippedHi > 0.025f || estP90 > 0.86f) {
            val hot = ((estP98 - 0.91f) * 2.2f).coerceAtLeast(0f) +
                (s.clippedHi * 1.4f) +
                ((estP90 - 0.84f) * 1.1f).coerceAtLeast(0f)
            highlights = clean(-hot.coerceIn(0f, 0.36f))
        }

        // ---- 3. Shadows: lift crushed or backlit shadows without flattening moody frames.
        var shadows = 0f
        val dynamicRange = s.p90 - s.p10
        if (estP10 < 0.14f || s.crushedLo > 0.05f) {
            val lift = ((0.14f - estP10) * 1.5f).coerceAtLeast(0f) +
                ((s.crushedLo - 0.04f) * 0.9f).coerceAtLeast(0f)
            // Backlit high-contrast scenes benefit most from shadow recovery.
            val drBoost = if (dynamicRange > 0.68f && s.p25 < 0.26f) 1.2f else 0.85f
            shadows = clean((lift * drBoost).coerceIn(0f, 0.36f))
        }

        // ---- 4. Whites: only open up the top end when there is real headroom (no clipping).
        var whites = 0f
        val topGap = 0.93f - estP98
        if (topGap > 0.05f && highlights == 0f) {
            whites = clean((topGap * 1.35f).coerceIn(0f, 0.30f))
        }

        // ---- 5. Blacks: positive blacks deepen a hazy/lifted black floor (matching applyTone).
        var blacks = 0f
        val botGap = estP02 - 0.04f
        if (botGap > 0.03f) {
            blacks = clean((botGap * 1.35f).coerceIn(0f, 0.30f))
        }

        // ---- 6. Contrast: lift genuinely flat photos; subtly soften overly harsh ones.
        var contrast = 0f
        val spread = estP98 - estP02
        val iqr = s.p75 - s.p25
        if (spread < 0.74f) {
            contrast = clean(((0.74f - spread) * 0.65f).coerceIn(0f, 0.26f))
        } else if (spread > 0.94f && iqr > 0.56f) {
            contrast = clean(-((iqr - 0.54f) * 0.45f).coerceIn(0f, 0.12f))
        }

        // ---- 7. Warmth: neutralise warm/cool cast in midtones (negative of R - B).
        // Positive warmth adds red & subtracts blue in Filters.buildMatrix, so a
        // warm cast (midMeanR > midMeanB) needs NEGATIVE warmth to neutralise it.
        val cast = s.midMeanB - s.midMeanR
        var warmth = 0f
        if (abs(cast) > 0.025f) {
            var w = (cast * 1.25f).coerceIn(-0.28f, 0.28f)
            // Preserve intentional colour mood on vivid scenes (sunsets, neon, foliage).
            if (s.meanSat > 0.28f) {
                val damp = (1f - ((s.meanSat - 0.28f) / 0.28f) * 0.65f).coerceIn(0.30f, 1f)
                w *= damp
            }
            warmth = clean(w)
        }

        // ---- 8. Vibrance: subtle lift on muted colour photos, never touch B&W frames.
        var vibrance = 0f
        if (s.meanSat in 0.035f..0.19f) {
            vibrance = clean(((0.19f - s.meanSat) * 0.95f).coerceIn(0f, 0.16f))
        }

        return Adjustments(
            exposure = exposure,
            contrast = contrast,
            warmth = warmth,
            highlights = highlights,
            shadows = shadows,
            whites = whites,
            blacks = blacks,
            vibrance = vibrance,
        )
    }
}
