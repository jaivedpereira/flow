/**
 * Flow — artistic effects, in the spirit of GrainRad.
 *
 * Every effect is a real pixel algorithm, not a filter preset:
 *   ASCII conversion, error-diffusion dithering, ordered dithering, halftone,
 *   pixelation, posterization, CRT scanlines, chromatic aberration, halation,
 *   bloom, colour noise and block displacement.
 *
 * Each effect exposes an [amount] (intensity 0..1) and one [param] (0..1) whose
 * meaning depends on the effect — see [Effect.paramLabel].
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

data class Effect(
    val id: String,
    val name: String,
    val paramLabel: String = "",
    val paramDefault: Float = 0.5f,
    val apply: (Bitmap, Float, Float) -> Bitmap,
)

object Effects {

    val All: List<Effect> = listOf(
        Effect("none", "Original", apply = { b, _, _ -> b }),
        Effect("ascii", "ASCII", "Density", 0.5f, ::ascii),
        Effect("dither-fs", "Dither", "Threshold", 0.5f) { b, a, p -> ditherError(b, a, p) },
        Effect("bayer", "Bayer", "Levels", 0.5f, ::bayer),
        Effect("halftone", "Halftone", "Dot size", 0.5f, ::halftone),
        Effect("pixelate", "Pixelate", "Block", 0.35f, ::pixelate),
        Effect("posterize", "Posterize", "Levels", 0.5f, ::posterize),
        Effect("scanlines", "CRT", "Line gap", 0.5f, ::scanlines),
        Effect("chroma", "Chroma", "Shift", 0.4f, ::chroma),
        Effect("halation", "Halation", "Glow", 0.5f, ::halation),
        Effect("bloom", "Bloom", "Radius", 0.5f, ::bloom),
        Effect("noise", "Noise", "Amount", 0.4f, ::noise),
        Effect("mosh", "Datamosh", "Block", 0.4f, ::mosh),
        Effect("threshold", "Threshold", "Cut", 0.5f, ::threshold),
        Effect("duotone", "Duotone", "Palette", 0.2f, ::duotone),
        Effect("orton", "Orton", "Dream", 0.5f, ::orton),
        Effect("lightleak", "Light Leak", "Style", 0.35f, ::lightLeak),
        Effect("tiltshift", "Tilt-Shift", "Focus", 0.5f, ::tiltShift),
    )

    /** Cap blur-heavy effects so 3000px+ exports never stall or OOM. */
    private const val MAX_BLUR_EFFECT_PIXELS = 1_500_000L

    fun byId(id: String?): Effect = All.firstOrNull { it.id == id } ?: All.first()

    // ---------------------------------------------------------------- utils

    private fun rgba(src: Bitmap): Triple<IntArray, Int, Int> {
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        return Triple(px, w, h)
    }

    private fun toBitmap(px: IntArray, w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun lum(p: Int): Int {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    private fun grey(v: Int): Int {
        val c = v.coerceIn(0, 255)
        return (0xFF shl 24) or (c shl 16) or (c shl 8) or c
    }

    /** Blend an effect result back onto the source by [amount]. Recycles [effected] if unused. */
    private fun mix(base: Bitmap, effected: Bitmap, amount: Float): Bitmap {
        val amt = amount.coerceIn(0f, 1f)
        if (amt >= 0.999f) return effected
        if (amt <= 0.001f) {
            if (effected !== base) effected.recycle()
            return base
        }
        if (base.width != effected.width || base.height != effected.height) return effected
        val w = base.width
        val h = base.height
        val a = IntArray(w * h)
        val b = IntArray(w * h)
        base.getPixels(a, 0, w, 0, 0, w, h)
        effected.getPixels(b, 0, w, 0, 0, w, h)
        if (effected !== base) effected.recycle()
        val out = IntArray(w * h)
        for (i in out.indices) {
            val pa = a[i]
            val pb = b[i]
            val ar = (pa shr 16) and 0xFF
            val ag = (pa shr 8) and 0xFF
            val ab = pa and 0xFF
            val br = (pb shr 16) and 0xFF
            val bg = (pb shr 8) and 0xFF
            val bb = pb and 0xFF
            val r = (ar + (br - ar) * amt).roundToInt().coerceIn(0, 255)
            val g = (ag + (bg - ag) * amt).roundToInt().coerceIn(0, 255)
            val bl = (ab + (bb - ab) * amt).roundToInt().coerceIn(0, 255)
            out[i] = (pa and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
        }
        return toBitmap(out, w, h)
    }

    /** Separable box blur used by halation, bloom, orton and tilt-shift. */
    internal fun blur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        if (radius <= 0 || w <= 0 || h <= 0) return src.copyOf()
        val tmp = IntArray(w * h)
        val out = IntArray(w * h)
        boxBlurPass(src, tmp, out, w, h, radius)
        return out
    }

    /** Two-pass separable box blur (triangular tent approximation to Gaussian). */
    internal fun blur2Pass(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        if (radius <= 0 || w <= 0 || h <= 0) return src.copyOf()
        val r1 = (radius * 0.7f).roundToInt().coerceAtLeast(1)
        val tmp = IntArray(w * h)
        val out = IntArray(w * h)
        boxBlurPass(src, tmp, out, w, h, r1)
        boxBlurPass(out, tmp, out, w, h, r1)
        return out
    }

    /** Single separable box blur pass: [src] -> [tmp] (horizontal) -> [dst] (vertical). */
    internal fun boxBlurPass(src: IntArray, tmp: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val span = radius * 2 + 1
        val half = span / 2
        for (y in 0 until h) {
            var sr = 0
            var sg = 0
            var sb = 0
            val row = y * w
            for (x in -radius..radius) {
                val p = src[row + x.coerceIn(0, w - 1)]
                sr += (p shr 16) and 0xFF
                sg += (p shr 8) and 0xFF
                sb += p and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = (0xFF shl 24) or
                    (((sr + half) / span) shl 16) or
                    (((sg + half) / span) shl 8) or
                    ((sb + half) / span)
                val add = src[row + (x + radius + 1).coerceAtMost(w - 1)]
                val rem = src[row + (x - radius).coerceAtLeast(0)]
                sr += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                sg += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                sb += (add and 0xFF) - (rem and 0xFF)
            }
        }
        for (x in 0 until w) {
            var sr = 0
            var sg = 0
            var sb = 0
            for (y in -radius..radius) {
                val p = tmp[y.coerceIn(0, h - 1) * w + x]
                sr += (p shr 16) and 0xFF
                sg += (p shr 8) and 0xFF
                sb += p and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or
                    (((sr + half) / span) shl 16) or
                    (((sg + half) / span) shl 8) or
                    ((sb + half) / span)
                val add = tmp[(y + radius + 1).coerceAtMost(h - 1) * w + x]
                val rem = tmp[(y - radius).coerceAtLeast(0) * w + x]
                sr += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                sg += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                sb += (add and 0xFF) - (rem and 0xFF)
            }
        }
    }

    /**
     * Produce a smooth 2-pass blurred copy of [src] whose radius is a fraction of
     * the shorter edge, downscaling automatically above [maxPixels] so large
     * exports stay fast and OOM-safe while matching preview appearance.
     */
    private fun blurredCopy(
        src: Bitmap,
        radiusFraction: Float,
        minRadius: Int = 2,
        maxPixels: Long = MAX_BLUR_EFFECT_PIXELS,
    ): IntArray {
        val w = src.width
        val h = src.height
        val total = w.toLong() * h.toLong()
        if (total > maxPixels) {
            val scale = sqrt(maxPixels.toDouble() / total).toFloat()
            val sw = (w * scale).roundToInt().coerceAtLeast(1)
            val sh = (h * scale).roundToInt().coerceAtLeast(1)
            val small = Bitmap.createScaledBitmap(src, sw, sh, true)
            val smallPx = IntArray(sw * sh)
            small.getPixels(smallPx, 0, sw, 0, 0, sw, sh)
            if (small !== src) small.recycle()
            val rad = (minOf(sw, sh) * radiusFraction).roundToInt().coerceAtLeast(minRadius)
            val blurredSmall = blur2Pass(smallPx, sw, sh, rad)
            val tmpBmp = toBitmap(blurredSmall, sw, sh)
            val up = Bitmap.createScaledBitmap(tmpBmp, w, h, true)
            if (up !== tmpBmp) tmpBmp.recycle()
            val res = IntArray(w * h)
            up.getPixels(res, 0, w, 0, 0, w, h)
            up.recycle()
            return res
        }
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val rad = (minOf(w, h) * radiusFraction).roundToInt().coerceAtLeast(minRadius)
        return blur2Pass(px, w, h, rad)
    }

    // ---------------------------------------------------------------- ascii

    private val RAMP = " .:-=+*#%@".toCharArray()
    private val RAMP_STRINGS = Array(RAMP.size) { RAMP[it].toString() }

    private fun ascii(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val w = src.width
        val h = src.height
        // cell size: denser with higher param
        val cell = (2 + (1f - param.coerceIn(0f, 1f)) * 10f).roundToInt().coerceIn(2, 12)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.BLACK)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            textSize = cell.toFloat()
            color = Color.WHITE
        }
        val cols = ((w + cell - 1) / cell).coerceAtLeast(1)
        val rows = ((h + cell - 1) / cell).coerceAtLeast(1)
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                var sum = 0
                var n = 0
                val cx = c * cell
                val cy = r * cell
                for (yy in 0 until cell) {
                    val y = (cy + yy).coerceAtMost(h - 1)
                    for (xx in 0 until cell) {
                        val x = (cx + xx).coerceAtMost(w - 1)
                        sum += lum(px[y * w + x])
                        n++
                    }
                }
                val level = if (n == 0) 0 else sum / n
                val idx = (level * (RAMP.size - 1) / 255).coerceIn(0, RAMP.size - 1)
                if (RAMP[idx] != ' ') {
                    canvas.drawText(RAMP_STRINGS[idx], cx.toFloat(), cy + cell * 0.85f, paint)
                }
            }
        }
        return mix(src, out, amount)
    }

    // ---------------------------------------------------------------- dither

    private fun ditherError(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val g = IntArray(w * h) { lum(px[it]) }
        val thr = 110f + param.coerceIn(0f, 1f) * 60f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val old = g[i].toFloat()
                val newV = if (old < thr) 0 else 255
                g[i] = newV
                val err = old - newV
                if (x + 1 < w) g[i + 1] = (g[i + 1] + err * 7f / 16f).roundToInt().coerceIn(0, 255)
                if (y + 1 < h) {
                    if (x > 0) g[i + w - 1] = (g[i + w - 1] + err * 3f / 16f).roundToInt().coerceIn(0, 255)
                    g[i + w] = (g[i + w] + err * 5f / 16f).roundToInt().coerceIn(0, 255)
                    if (x + 1 < w) g[i + w + 1] = (g[i + w + 1] + err * 1f / 16f).roundToInt().coerceIn(0, 255)
                }
            }
        }
        val out = IntArray(w * h) { grey(g[it]) }
        return mix(src, toBitmap(out, w, h), amount)
    }

    private val BAYER8 = arrayOf(
        intArrayOf(0, 32, 8, 40, 2, 34, 10, 42),
        intArrayOf(48, 16, 56, 24, 50, 18, 58, 26),
        intArrayOf(12, 44, 4, 36, 14, 46, 6, 38),
        intArrayOf(60, 28, 52, 20, 62, 30, 54, 22),
        intArrayOf(3, 35, 11, 43, 1, 33, 9, 41),
        intArrayOf(51, 19, 59, 27, 49, 17, 57, 25),
        intArrayOf(15, 47, 7, 39, 13, 45, 5, 37),
        intArrayOf(63, 31, 55, 23, 61, 29, 53, 21),
    )

    private fun bayer(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val levels = (2 + (1f - param.coerceIn(0f, 1f)) * 6f).roundToInt().coerceIn(2, 8)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val v = lum(px[i])
                val t = (BAYER8[y % 8][x % 8] / 64f) - 0.5f
                val steps = levels - 1
                val q = ((v / 255f * steps) + t * 0.9f).roundToInt().coerceIn(0, steps)
                out[i] = grey((q * 255f / steps).roundToInt())
            }
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- halftone

    private fun halftone(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val w = src.width
        val h = src.height
        val cell = (3 + (1f - param.coerceIn(0f, 1f)) * 9f).roundToInt().coerceIn(3, 12)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        for (y in 0 until h step cell) {
            for (x in 0 until w step cell) {
                var sum = 0
                var n = 0
                for (yy in 0 until cell) {
                    val yy2 = (y + yy).coerceAtMost(h - 1)
                    for (xx in 0 until cell) {
                        val xx2 = (x + xx).coerceAtMost(w - 1)
                        sum += lum(px[yy2 * w + xx2])
                        n++
                    }
                }
                val dark = 1f - (sum.toFloat() / n / 255f)
                val radius = (cell * 0.5f) * dark
                if (radius > 0.4f) {
                    canvas.drawCircle(x + cell * 0.5f, y + cell * 0.5f, radius, paint)
                }
            }
        }
        return mix(src, out, amount)
    }

    // ---------------------------------------------------------------- pixelate

    private fun pixelate(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val w = src.width
        val h = src.height
        val block = (2 + param.coerceIn(0f, 1f) * 34f).roundToInt().coerceIn(2, 40)
        val sw = (w / block).coerceAtLeast(1)
        val sh = (h / block).coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)
        val out = Bitmap.createScaledBitmap(small, w, h, false)
        if (small !== src && small !== out) small.recycle()
        return mix(src, out, amount)
    }

    // ---------------------------------------------------------------- posterize

    private fun posterize(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val levels = (2 + (1f - param.coerceIn(0f, 1f)) * 8f).roundToInt().coerceIn(2, 10)
        val step = 255f / (levels - 1)
        val out = IntArray(w * h)
        for (i in px.indices) {
            val p = px[i]
            val r = (((p shr 16) and 0xFF) / step).roundToInt() * step
            val g = (((p shr 8) and 0xFF) / step).roundToInt() * step
            val b = ((p and 0xFF) / step).roundToInt() * step
            out[i] = (p and 0xFF000000.toInt()) or
                (r.roundToInt().coerceIn(0, 255) shl 16) or
                (g.roundToInt().coerceIn(0, 255) shl 8) or
                b.roundToInt().coerceIn(0, 255)
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- scanlines

    private fun scanlines(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val step = (2 + (1f - param.coerceIn(0f, 1f)) * 6f).roundToInt().coerceIn(2, 8)
        val out = px.copyOf()
        for (y in 0 until h) {
            if (y % step == 0) {
                for (x in 0 until w) {
                    val i = y * w + x
                    val p = out[i]
                    val r = (((p shr 16) and 0xFF) * 0.62f).roundToInt()
                    val g = (((p shr 8) and 0xFF) * 0.62f).roundToInt()
                    val b = ((p and 0xFF) * 0.62f).roundToInt()
                    out[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
                }
            }
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- chroma

    private fun chroma(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val shift = (1 + param.coerceIn(0f, 1f) * 18f).roundToInt().coerceIn(1, 20)
        val out = px.copyOf()
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val srcR = y * w + (x + shift).coerceAtMost(w - 1)
                val srcB = y * w + (x - shift).coerceAtLeast(0)
                val p = px[i]
                val r = (px[srcR] shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = px[srcB] and 0xFF
                out[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- halation

    private fun halation(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val p = param.coerceIn(0f, 1f)
        val blurred = blurredCopy(src, radiusFraction = 0.008f + p * 0.036f, minRadius = 3)
        val out = IntArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            val q = blurred[i]
            val br = (q shr 16) and 0xFF
            val bg = (q shr 8) and 0xFF
            val bb = q and 0xFF
            // only bright areas glow, and they glow warm red-amber like 35mm cinema stock
            val bright = (br * 0.3f + bg * 0.6f + bb * 0.1f) / 255f
            val gain = (bright * bright * 0.9f).coerceIn(0f, 1f)
            val r = (((c shr 16) and 0xFF) + br * gain * 0.58f).roundToInt().coerceIn(0, 255)
            val g = (((c shr 8) and 0xFF) + bg * gain * 0.30f).roundToInt().coerceIn(0, 255)
            val b = ((c and 0xFF) + bb * gain * 0.14f).roundToInt().coerceIn(0, 255)
            out[i] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- bloom

    private fun bloom(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val p = param.coerceIn(0f, 1f)
        val blurred = blurredCopy(src, radiusFraction = 0.006f + p * 0.042f, minRadius = 2)
        val out = IntArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            val q = blurred[i]
            val r = (((c shr 16) and 0xFF) + ((q shr 16) and 0xFF) * 0.55f).roundToInt().coerceIn(0, 255)
            val g = (((c shr 8) and 0xFF) + ((q shr 8) and 0xFF) * 0.55f).roundToInt().coerceIn(0, 255)
            val b = ((c and 0xFF) + (q and 0xFF) * 0.55f).roundToInt().coerceIn(0, 255)
            out[i] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- noise

    @Volatile
    private var effectNoiseTile: IntArray? = null

    private fun noisePattern(): IntArray {
        effectNoiseTile?.let { return it }
        return synchronized(this) {
            effectNoiseTile?.let { return@synchronized it }
            val rnd = Random(9001)
            IntArray(256 * 256) {
                val nr = rnd.nextInt(-128, 128) and 0xFF
                val ng = rnd.nextInt(-128, 128) and 0xFF
                val nb = rnd.nextInt(-128, 128) and 0xFF
                (nr shl 16) or (ng shl 8) or nb
            }.also { effectNoiseTile = it }
        }
    }

    private fun noise(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val tile = noisePattern()
        val scale = (param.coerceIn(0f, 1f) * 90f).coerceIn(1f, 90f) / 128f
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            val ty = ((y * 137) and 255) shl 8
            val xOff = (y * 41) and 255
            for (x in 0 until w) {
                val i = row + x
                val p = px[i]
                val t = tile[ty + ((x + xOff) and 255)]
                val dr = (((t shr 16) and 0xFF).toByte().toInt() * scale).roundToInt()
                val dg = (((t shr 8) and 0xFF).toByte().toInt() * scale).roundToInt()
                val db = ((t and 0xFF).toByte().toInt() * scale).roundToInt()
                val r = (((p shr 16) and 0xFF) + dr).coerceIn(0, 255)
                val g = (((p shr 8) and 0xFF) + dg).coerceIn(0, 255)
                val b = ((p and 0xFF) + db).coerceIn(0, 255)
                out[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
            }
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- datamosh

    private fun mosh(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val maxBlock = minOf(w, h).coerceAtLeast(1)
        val block = (8 + param.coerceIn(0f, 1f) * 60f).roundToInt().coerceIn(1, maxBlock.coerceAtMost(70))
        val rnd = Random(4242)
        val out = px.copyOf()
        val rows = (h / block).coerceAtLeast(1)
        val cols = (w / block).coerceAtLeast(1)
        repeat((rows * cols / 6).coerceAtLeast(1)) {
            val bx = rnd.nextInt(0, cols) * block
            val by = rnd.nextInt(0, rows) * block
            val shiftX = rnd.nextInt(-block, block + 1)
            for (y in by until (by + block).coerceAtMost(h)) {
                for (x in bx until (bx + block).coerceAtMost(w)) {
                    val sx = (x + shiftX).coerceIn(0, w - 1)
                    out[y * w + x] = px[y * w + sx]
                }
            }
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- threshold

    private fun threshold(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val cut = 40 + param.coerceIn(0f, 1f) * 175f
        val out = IntArray(w * h) {
            val p = px[it]
            val v = lum(p)
            val c = if (v < cut) 0 else 255
            (p and 0xFF000000.toInt()) or (c shl 16) or (c shl 8) or c
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- duotone

    /** Editorial two-tone palettes: (shadow RGB, highlight RGB). */
    private val DUOTONE_PALETTES: Array<IntArray> = arrayOf(
        intArrayOf(0x14213D, 0xF5E9D3), // Cobalt & Cream
        intArrayOf(0x3B0D11, 0xFFD1BA), // Crimson & Peach
        intArrayOf(0x0E2A1E, 0xF2C96B), // Forest & Gold
        intArrayOf(0x261447, 0xB9F3DC), // Violet & Mint
        intArrayOf(0x171A4A, 0xFF8C73), // Indigo & Coral
        intArrayOf(0x261812, 0xEBD9BE), // Espresso & Sand
        intArrayOf(0x0C2D36, 0xF6B8C8), // Teal & Rose
        intArrayOf(0x18181A, 0xE6A835), // Charcoal & Ochre
    )

    private fun duotone(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val p = param.coerceIn(0f, 1f)
        val pos = p * (DUOTONE_PALETTES.size - 1)
        val idx0 = pos.toInt().coerceIn(0, DUOTONE_PALETTES.size - 1)
        val idx1 = (idx0 + 1).coerceAtMost(DUOTONE_PALETTES.size - 1)
        val frac = pos - idx0

        fun lerpChan(c0: Int, c1: Int, shift: Int): Float {
            val a = (c0 shr shift) and 0xFF
            val b = (c1 shr shift) and 0xFF
            return a + (b - a) * frac
        }

        val s0 = DUOTONE_PALETTES[idx0][0]
        val h0 = DUOTONE_PALETTES[idx0][1]
        val s1 = DUOTONE_PALETTES[idx1][0]
        val h1 = DUOTONE_PALETTES[idx1][1]

        val sr = lerpChan(s0, s1, 16)
        val sg = lerpChan(s0, s1, 8)
        val sb = lerpChan(s0, s1, 0)
        val hr = lerpChan(h0, h1, 16)
        val hg = lerpChan(h0, h1, 8)
        val hb = lerpChan(h0, h1, 0)

        // Precompute a 256-entry tonal lookup so the pixel loop stays ultra-fast.
        val lut = IntArray(256)
        for (v in 0..255) {
            val l = v / 255f
            // Subtle S-curve contrast lift so editorial duotones stay crisp.
            val smooth = l * l * (3f - 2f * l)
            val t = (l * 0.55f + smooth * 0.45f).coerceIn(0f, 1f)
            val r = (sr + (hr - sr) * t).roundToInt().coerceIn(0, 255)
            val g = (sg + (hg - sg) * t).roundToInt().coerceIn(0, 255)
            val b = (sb + (hb - sb) * t).roundToInt().coerceIn(0, 255)
            lut[v] = (r shl 16) or (g shl 8) or b
        }

        val out = IntArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            val l = lum(c).coerceIn(0, 255)
            out[i] = (c and 0xFF000000.toInt()) or lut[l]
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- orton (soft glow)

    private fun orton(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val p = param.coerceIn(0f, 1f)
        val blurred = blurredCopy(src, radiusFraction = 0.012f + p * 0.036f, minRadius = 2)
        val glowStrength = 0.34f + p * 0.36f
        val contrastLift = 0.14f + p * 0.14f
        val inv255 = 1f / 255f
        val out = IntArray(w * h)

        for (i in px.indices) {
            val c = px[i]
            val q = blurred[i]

            var sr = ((c shr 16) and 0xFF) * inv255
            var sg = ((c shr 8) and 0xFF) * inv255
            var sb = (c and 0xFF) * inv255

            // Subtle S-curve contrast lift on the sharp base keeps shadows rich.
            val lBase = sr * 0.299f + sg * 0.587f + sb * 0.114f
            val sCurve = lBase * lBase * (3f - 2f * lBase)
            val deltaL = (sCurve - lBase) * contrastLift
            sr = (sr + deltaL).coerceIn(0f, 1f)
            sg = (sg + deltaL).coerceIn(0f, 1f)
            sb = (sb + deltaL).coerceIn(0f, 1f)

            // Blurred highlight bloom with a gentle dreamy saturation lift.
            var br = ((q shr 16) and 0xFF) * inv255
            var bg = ((q shr 8) and 0xFF) * inv255
            var bb = (q and 0xFF) * inv255
            val lBlur = br * 0.299f + bg * 0.587f + bb * 0.114f
            val bloomGate = (lBlur * lBlur * 0.7f + lBlur * 0.3f).coerceIn(0f, 1f) * glowStrength
            val satBoost = 1.18f
            br = (lBlur + (br - lBlur) * satBoost).coerceIn(0f, 1f) * bloomGate
            bg = (lBlur + (bg - lBlur) * satBoost).coerceIn(0f, 1f) * bloomGate
            bb = (lBlur + (bb - lBlur) * satBoost).coerceIn(0f, 1f) * bloomGate

            // Screen blend: luminous highlights without muddy washout.
            val nr = 1f - (1f - sr) * (1f - br)
            val ng = 1f - (1f - sg) * (1f - bg)
            val nb = 1f - (1f - sb) * (1f - bb)

            out[i] = (c and 0xFF000000.toInt()) or
                ((nr.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                ((ng.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                (nb.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- light leak

    private fun lightLeak(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val p = param.coerceIn(0f, 1f)

        // Five 35mm analog film-gate leak styles; param smoothly morphs lobe
        // positions, spreads and warm spectral colours across styles.
        // Each lobe: [cx, cy, rx, ry, r, g, b, intensity]
        val presets = arrayOf(
            // 0: Warm amber-crimson left edge leak + soft upper flare
            floatArrayOf(
                0.02f, 0.42f, 0.34f, 0.65f, 1.00f, 0.32f, 0.08f, 0.78f,
                0.14f, 0.12f, 0.42f, 0.38f, 1.00f, 0.68f, 0.22f, 0.48f,
            ),
            // 1: Golden-orange right corner streak + warm rose bloom
            floatArrayOf(
                0.98f, 0.55f, 0.32f, 0.70f, 1.00f, 0.46f, 0.10f, 0.80f,
                0.82f, 0.86f, 0.44f, 0.36f, 0.96f, 0.24f, 0.36f, 0.46f,
            ),
            // 2: Dual-edge cinema leak (burnt orange left + magenta-gold bottom-right)
            floatArrayOf(
                0.04f, 0.72f, 0.36f, 0.55f, 1.00f, 0.36f, 0.06f, 0.72f,
                0.94f, 0.25f, 0.34f, 0.52f, 0.98f, 0.26f, 0.42f, 0.60f,
            ),
            // 3: Diagonal sunset prism wash (top-right golden + warm peach core)
            floatArrayOf(
                0.88f, 0.08f, 0.52f, 0.48f, 1.00f, 0.56f, 0.14f, 0.76f,
                0.62f, 0.28f, 0.44f, 0.44f, 1.00f, 0.28f, 0.18f, 0.42f,
            ),
            // 4: Nostalgic rose-copper top shutter edge leak
            floatArrayOf(
                0.45f, 0.00f, 0.68f, 0.32f, 1.00f, 0.38f, 0.18f, 0.74f,
                0.15f, 0.06f, 0.38f, 0.34f, 1.00f, 0.72f, 0.28f, 0.46f,
            ),
        )

        val scaled = p * (presets.size - 1)
        val i0 = scaled.toInt().coerceIn(0, presets.size - 1)
        val i1 = (i0 + 1).coerceAtMost(presets.size - 1)
        val f = scaled - i0
        val a0 = presets[i0]
        val a1 = presets[i1]
        val lobes = FloatArray(16) { idx -> a0[idx] + (a1[idx] - a0[idx]) * f }

        val cx1 = lobes[0]; val cy1 = lobes[1]; val invRx1 = 1f / lobes[2].coerceAtLeast(0.05f); val invRy1 = 1f / lobes[3].coerceAtLeast(0.05f)
        val r1 = lobes[4]; val g1 = lobes[5]; val b1 = lobes[6]; val k1 = lobes[7]
        val cx2 = lobes[8]; val cy2 = lobes[9]; val invRx2 = 1f / lobes[10].coerceAtLeast(0.05f); val invRy2 = 1f / lobes[11].coerceAtLeast(0.05f)
        val r2 = lobes[12]; val g2 = lobes[13]; val b2 = lobes[14]; val k2 = lobes[15]

        val invW = 1f / w.toFloat()
        val invH = 1f / h.toFloat()
        val inv255 = 1f / 255f
        val out = IntArray(w * h)

        for (y in 0 until h) {
            val ny = (y + 0.5f) * invH
            val dy1 = (ny - cy1) * invRy1
            val dy1Sq = dy1 * dy1
            val dy2 = (ny - cy2) * invRy2
            val dy2Sq = dy2 * dy2
            val row = y * w
            for (x in 0 until w) {
                val nx = (x + 0.5f) * invW
                val dx1 = (nx - cx1) * invRx1
                val d1Sq = dx1 * dx1 + dy1Sq
                val w1 = if (d1Sq < 6f) exp(-d1Sq * 1.35f) * k1 else 0f

                val dx2 = (nx - cx2) * invRx2
                val d2Sq = dx2 * dx2 + dy2Sq
                val w2 = if (d2Sq < 6f) exp(-d2Sq * 1.45f) * k2 else 0f

                val lr = (r1 * w1 + r2 * w2).coerceIn(0f, 1f)
                val lg = (g1 * w1 + g2 * w2).coerceIn(0f, 1f)
                val lb = (b1 * w1 + b2 * w2).coerceIn(0f, 1f)

                val idx = row + x
                val c = px[idx]
                if (lr <= 0.002f && lg <= 0.002f && lb <= 0.002f) {
                    out[idx] = c
                    continue
                }
                val sr = ((c shr 16) and 0xFF) * inv255
                val sg = ((c shr 8) and 0xFF) * inv255
                val sb = (c and 0xFF) * inv255

                // Screen blend preserves photo texture inside the warm film flare.
                val nr = sr + lr * (1f - sr)
                val ng = sg + lg * (1f - sg)
                val nb = sb + lb * (1f - sb)

                out[idx] = (c and 0xFF000000.toInt()) or
                    ((nr * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                    ((ng * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                    (nb * 255f + 0.5f).toInt().coerceIn(0, 255)
            }
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    // ---------------------------------------------------------------- tilt-shift

    private fun tiltShift(src: Bitmap, amount: Float, param: Float): Bitmap {
        if (amount <= 0.001f || src.width <= 0 || src.height <= 0) return src
        val (px, w, h) = rgba(src)
        val p = param.coerceIn(0f, 1f)

        // Focus band vertical centre glides smoothly across the frame (0.15..0.85).
        val focusY = 0.15f + p * 0.70f
        val sharpHalf = 0.085f
        val transition = 0.20f

        // Two-tier optical blur gives a creamy, progressive depth-of-field falloff.
        val midBlur = blurredCopy(src, radiusFraction = 0.009f, minRadius = 2)
        val farBlur = blurredCopy(src, radiusFraction = 0.026f, minRadius = 3)

        val invH = 1f / h.toFloat()
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val ny = (y + 0.5f) * invH
            val dist = abs(ny - focusY)
            // 0 inside the crisp focus band, ramping smoothly to 1 far outside it.
            val raw = ((dist - sharpHalf) / transition).coerceIn(0f, 1f)
            val blurAmt = raw * raw * (3f - 2f * raw)
            // Smooth miniature saturation boost: 1.12x in the sharp plane, gliding
            // seamlessly to 1.0x in the bokeh so no horizontal seam ever appears.
            val satBoost = 1f + 0.12f * (1f - blurAmt)
            val row = y * w

            if (blurAmt <= 0.002f) {
                for (x in 0 until w) {
                    val idx = row + x
                    val c = px[idx]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val avg = (r + g + b) * 0.33333334f
                    val nr = (avg + (r - avg) * satBoost).roundToInt().coerceIn(0, 255)
                    val ng = (avg + (g - avg) * satBoost).roundToInt().coerceIn(0, 255)
                    val nb = (avg + (b - avg) * satBoost).roundToInt().coerceIn(0, 255)
                    out[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
                }
            } else if (blurAmt < 0.5f) {
                val t = blurAmt * 2f
                for (x in 0 until w) {
                    val idx = row + x
                    val c = px[idx]
                    val m = midBlur[idx]
                    val cr = (c shr 16) and 0xFF
                    val cg = (c shr 8) and 0xFF
                    val cb = c and 0xFF
                    val r = cr + (((m shr 16) and 0xFF) - cr) * t
                    val g = cg + (((m shr 8) and 0xFF) - cg) * t
                    val b = cb + ((m and 0xFF) - cb) * t
                    val avg = (r + g + b) * 0.33333334f
                    val nr = (avg + (r - avg) * satBoost).roundToInt().coerceIn(0, 255)
                    val ng = (avg + (g - avg) * satBoost).roundToInt().coerceIn(0, 255)
                    val nb = (avg + (b - avg) * satBoost).roundToInt().coerceIn(0, 255)
                    out[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
                }
            } else {
                val t = (blurAmt - 0.5f) * 2f
                val applySat = satBoost > 1.001f
                for (x in 0 until w) {
                    val idx = row + x
                    val c = px[idx]
                    val m = midBlur[idx]
                    val f = farBlur[idx]
                    val mr = (m shr 16) and 0xFF
                    val mg = (m shr 8) and 0xFF
                    val mb = m and 0xFF
                    val r = mr + (((f shr 16) and 0xFF) - mr) * t
                    val g = mg + (((f shr 8) and 0xFF) - mg) * t
                    val b = mb + ((f and 0xFF) - mb) * t
                    val nr: Int
                    val ng: Int
                    val nb: Int
                    if (applySat) {
                        val avg = (r + g + b) * 0.33333334f
                        nr = (avg + (r - avg) * satBoost).roundToInt().coerceIn(0, 255)
                        ng = (avg + (g - avg) * satBoost).roundToInt().coerceIn(0, 255)
                        nb = (avg + (b - avg) * satBoost).roundToInt().coerceIn(0, 255)
                    } else {
                        nr = r.roundToInt().coerceIn(0, 255)
                        ng = g.roundToInt().coerceIn(0, 255)
                        nb = b.roundToInt().coerceIn(0, 255)
                    }
                    out[idx] = (c and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }
        return mix(src, toBitmap(out, w, h), amount)
    }

    /** Thumbnail for the effects carousel: applies at full strength so it reads. */
    fun preview(base: Bitmap, effect: Effect, param: Float): Bitmap {
        if (effect.id == "none") return base
        return runCatching { effect.apply(base, 1f, param) }.getOrDefault(base)
    }

    /** Distance from identity, used to keep [mix] monotonic. */
    internal fun strengthOf(v: Float): Float = abs(v).coerceIn(0f, 1f).pow(1f)
}
