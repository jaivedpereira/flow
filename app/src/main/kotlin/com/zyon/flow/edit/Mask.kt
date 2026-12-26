/**
 * Flow — brush mask: apply an effect only where the user paints.
 *
 * The mask is a low-resolution float grid (192×144) sampled bilinearly at full
 * resolution, so painting stays cheap and the render pass stays predictable.
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.floor

class MaskData(
    val width: Int = 192,
    val height: Int = 144,
) {
    val values = FloatArray(width * height)

    var isEmpty: Boolean = true
        private set

    /** Used by MaskStore when restoring a mask from disk. */
    fun setHasContent(has: Boolean) {
        isEmpty = !has
    }

    fun clear() {
        java.util.Arrays.fill(values, 0f)
        isEmpty = true
    }

    fun invert() {
        for (i in values.indices) values[i] = 1f - values[i]
        isEmpty = values.all { it <= 0.001f }
    }

    fun hasContent(): Boolean = !isEmpty

    /** Paint a soft round dab. Coordinates are normalised 0..1. */
    fun paint(cx: Float, cy: Float, radius: Float, hardness: Float = 0.55f, erase: Boolean = false) {
        val px = cx * width
        val py = cy * height
        val r = (radius * minOf(width, height)).coerceAtLeast(1.5f)
        val y0 = floor(py - r).toInt().coerceAtLeast(0)
        val y1 = floor(py + r).toInt().coerceAtMost(height - 1)
        val x0 = floor(px - r).toInt().coerceAtLeast(0)
        val x1 = floor(px + r).toInt().coerceAtMost(width - 1)
        val hardEdge = r * hardness.coerceIn(0.05f, 0.99f)

        for (y in y0..y1) {
            for (x in x0..x1) {
                val dx = x + 0.5f - px
                val dy = y + 0.5f - py
                val d = kotlin.math.sqrt(dx * dx + dy * dy)
                if (d > r) continue
                val falloff = if (d <= hardEdge) {
                    1f
                } else {
                    val t = (d - hardEdge) / (r - hardEdge).coerceAtLeast(0.001f)
                    (1f - t).coerceIn(0f, 1f)
                }
                val i = y * width + x
                values[i] = if (erase) {
                    (values[i] - falloff).coerceIn(0f, 1f)
                } else {
                    maxOf(values[i], falloff)
                }
            }
        }
        isEmpty = values.all { it <= 0.001f }
    }

    /** Connect two dabs so fast drags do not leave gaps. */
    fun stroke(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        radius: Float,
        erase: Boolean = false,
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
        val stepSize = (radius * 0.4f).coerceAtLeast(0.002f)
        val steps = (dist / stepSize).toInt().coerceIn(1, 64)
        for (s in 0..steps) {
            val t = s.toFloat() / steps
            paint(x0 + dx * t, y0 + dy * t, radius, erase = erase)
        }
    }

    /** Bilinear sample at normalised coordinates. */
    fun sample(nx: Float, ny: Float): Float {
        val fx = (nx.coerceIn(0f, 0.9999f) * width) - 0.5f
        val fy = (ny.coerceIn(0f, 0.9999f) * height) - 0.5f
        val x0 = floor(fx).toInt().coerceIn(0, width - 1)
        val y0 = floor(fy).toInt().coerceIn(0, height - 1)
        val x1 = (x0 + 1).coerceAtMost(width - 1)
        val y1 = (y0 + 1).coerceAtMost(height - 1)
        val tx = (fx - x0).coerceIn(0f, 1f)
        val ty = (fy - y0).coerceIn(0f, 1f)
        val a = values[y0 * width + x0]
        val b = values[y0 * width + x1]
        val c = values[y1 * width + x0]
        val d = values[y1 * width + x1]
        val top = a + (b - a) * tx
        val bot = c + (d - c) * tx
        return top + (bot - top) * ty
    }

    /** Translucent overlay so the user can see what is painted. */
    fun overlay(tint: Int = 0xFF7BB0FF.toInt()): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val px = IntArray(width * height)
        val r = (tint shr 16) and 0xFF
        val g = (tint shr 8) and 0xFF
        val b = tint and 0xFF
        for (i in px.indices) {
            val a = (values[i] * 150f).toInt().coerceIn(0, 255)
            px[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
        bmp.setPixels(px, 0, width, 0, 0, width, height)
        return bmp
    }

    fun copyInto(other: MaskData) {
        val n = minOf(values.size, other.values.size)
        for (i in 0 until n) other.values[i] = values[i]
        other.isEmpty = isEmpty
    }

    /** Immutable snapshot safe to hand to background render passes. */
    fun snapshot(): MaskData {
        val copy = MaskData(width, height)
        System.arraycopy(values, 0, copy.values, 0, values.size)
        copy.isEmpty = isEmpty
        return copy
    }
}

/**
 * Per-pixel blend between [base] and [target] where the weight is
 * `amount * mask` — this is what makes an effect or grade land only where painted.
 */
fun blendWithMask(
    base: Bitmap,
    target: Bitmap,
    mask: MaskData?,
    amount: Float,
    mode: LayerBlendMode = LayerBlendMode.NORMAL,
): Bitmap {
    if (base.width != target.width || base.height != target.height) return target
    if (base.width <= 0 || base.height <= 0) return base
    val amt = amount.coerceIn(0f, 1f)
    if (amt <= 0.001f) return base
    if (mask == null && mode.isNormal && amt >= 0.999f) return target
    val w = base.width
    val h = base.height
    val a = IntArray(w * h)
    val b = IntArray(w * h)
    base.getPixels(a, 0, w, 0, 0, w, h)
    target.getPixels(b, 0, w, 0, 0, w, h)
    val out = IntArray(w * h)
    val inv255 = 1f / 255f
    val rgb = FloatArray(3)

    if (mask == null) {
        if (mode.isNormal) {
            for (i in out.indices) {
                val pa = a[i]
                val pb = b[i]
                val ar = (pa shr 16) and 0xFF
                val ag = (pa shr 8) and 0xFF
                val ab = pa and 0xFF
                val br = (pb shr 16) and 0xFF
                val bg = (pb shr 8) and 0xFF
                val bb = pb and 0xFF
                val r = (ar + (br - ar) * amt + 0.5f).toInt().coerceIn(0, 255)
                val g = (ag + (bg - ag) * amt + 0.5f).toInt().coerceIn(0, 255)
                val bl = (ab + (bb - ab) * amt + 0.5f).toInt().coerceIn(0, 255)
                out[i] = (pa and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
            }
        } else {
            for (i in out.indices) {
                val pa = a[i]
                val pb = b[i]
                BlendMath.blendRgb(
                    ((pa shr 16) and 0xFF) * inv255,
                    ((pa shr 8) and 0xFF) * inv255,
                    (pa and 0xFF) * inv255,
                    ((pb shr 16) and 0xFF) * inv255,
                    ((pb shr 8) and 0xFF) * inv255,
                    (pb and 0xFF) * inv255,
                    mode,
                    amt,
                    rgb,
                )
                out[i] = (pa and 0xFF000000.toInt()) or
                    ((rgb[0] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                    ((rgb[1] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                    (rgb[2] * 255f + 0.5f).toInt().coerceIn(0, 255)
            }
        }
    } else {
        for (y in 0 until h) {
            val ny = (y + 0.5f) / h
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                val wgt = (mask.sample((x + 0.5f) / w, ny) * amt).coerceIn(0f, 1f)
                if (wgt <= 0.002f) {
                    out[i] = a[i]
                    continue
                }
                val pa = a[i]
                val pb = b[i]
                if (mode.isNormal) {
                    val ar = (pa shr 16) and 0xFF
                    val ag = (pa shr 8) and 0xFF
                    val ab = pa and 0xFF
                    val br = (pb shr 16) and 0xFF
                    val bg = (pb shr 8) and 0xFF
                    val bb = pb and 0xFF
                    val r = (ar + (br - ar) * wgt + 0.5f).toInt().coerceIn(0, 255)
                    val g = (ag + (bg - ag) * wgt + 0.5f).toInt().coerceIn(0, 255)
                    val bl = (ab + (bb - ab) * wgt + 0.5f).toInt().coerceIn(0, 255)
                    out[i] = (pa and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
                } else {
                    BlendMath.blendRgb(
                        ((pa shr 16) and 0xFF) * inv255,
                        ((pa shr 8) and 0xFF) * inv255,
                        (pa and 0xFF) * inv255,
                        ((pb shr 16) and 0xFF) * inv255,
                        ((pb shr 8) and 0xFF) * inv255,
                        (pb and 0xFF) * inv255,
                        mode,
                        wgt,
                        rgb,
                    )
                    out[i] = (pa and 0xFF000000.toInt()) or
                        ((rgb[0] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                        ((rgb[1] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                        (rgb[2] * 255f + 0.5f).toInt().coerceIn(0, 255)
                }
            }
        }
    }

    val res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    res.setPixels(out, 0, w, 0, 0, w, h)
    return res
}

/** Composite an ARGB overlay (text/sticker drawn onto transparent) over [base] using [mode] and optional [mask]. */
fun blendAlphaOverlay(
    base: Bitmap,
    overlay: Bitmap,
    mode: LayerBlendMode,
    opacity: Float = 1f,
    mask: MaskData? = null,
): Bitmap {
    if (base.width != overlay.width || base.height != overlay.height) return base
    val op = opacity.coerceIn(0f, 1f)
    if (op <= 0.001f) return base
    val w = base.width
    val h = base.height
    val a = IntArray(w * h)
    val b = IntArray(w * h)
    base.getPixels(a, 0, w, 0, 0, w, h)
    overlay.getPixels(b, 0, w, 0, 0, w, h)
    val inv255 = 1f / 255f
    val rgb = FloatArray(3)

    if (mask == null) {
        for (i in a.indices) {
            val pb = b[i]
            val srcA = ((pb ushr 24) and 0xFF) * inv255 * op
            if (srcA <= 0.002f) continue
            val pa = a[i]
            BlendMath.blendRgb(
                ((pa shr 16) and 0xFF) * inv255,
                ((pa shr 8) and 0xFF) * inv255,
                (pa and 0xFF) * inv255,
                ((pb shr 16) and 0xFF) * inv255,
                ((pb shr 8) and 0xFF) * inv255,
                (pb and 0xFF) * inv255,
                mode,
                srcA,
                rgb,
            )
            a[i] = (pa and 0xFF000000.toInt()) or
                ((rgb[0] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                ((rgb[1] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                (rgb[2] * 255f + 0.5f).toInt().coerceIn(0, 255)
        }
    } else {
        for (y in 0 until h) {
            val ny = (y + 0.5f) / h
            val row = y * w
            for (x in 0 until w) {
                val i = row + x
                val pb = b[i]
                val rawA = ((pb ushr 24) and 0xFF) * inv255 * op
                if (rawA <= 0.002f) continue
                val srcA = (rawA * mask.sample((x + 0.5f) / w, ny)).coerceIn(0f, 1f)
                if (srcA <= 0.002f) continue
                val pa = a[i]
                BlendMath.blendRgb(
                    ((pa shr 16) and 0xFF) * inv255,
                    ((pa shr 8) and 0xFF) * inv255,
                    (pa and 0xFF) * inv255,
                    ((pb shr 16) and 0xFF) * inv255,
                    ((pb shr 8) and 0xFF) * inv255,
                    (pb and 0xFF) * inv255,
                    mode,
                    srcA,
                    rgb,
                )
                a[i] = (pa and 0xFF000000.toInt()) or
                    ((rgb[0] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                    ((rgb[1] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                    (rgb[2] * 255f + 0.5f).toInt().coerceIn(0, 255)
            }
        }
    }

    val res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    res.setPixels(a, 0, w, 0, 0, w, h)
    return res
}

/** Render the mask to a bitmap the user can see while painting. */
fun maskOverlayBitmap(mask: MaskData): Bitmap = mask.overlay()

/** Keep the mask out of R8's reach in debug builds. */
internal val MaskNoop = Paint().apply { color = Color.TRANSPARENT }
