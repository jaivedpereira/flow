/**
 * Flow — spot removal.
 *
 * A spot is a soft circular patch copied from a nearby area. Deliberately not an
 * AI inpainting model: the honest version of this tool is a clone stamp, and it
 * fixes dust, blemishes and stray hairs without pretending to understand the
 * scene.
 *
 * Coordinates are normalised so a patch survives any export resolution.
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class Spot(
    val id: Long,
    /** Centre of the area to repair, 0..1 of width/height. */
    val x: Float,
    val y: Float,
    /** Radius as a fraction of the shorter edge. */
    val radius: Float = 0.045f,
    /** Where the replacement pixels come from, relative to the centre. */
    val offsetX: Float = 0f,
    val offsetY: Float = -0.10f,
)

object SpotRemoval {

    private var counter = 1L

    fun newSpot(x: Float, y: Float, radius: Float): Spot =
        Spot(id = System.nanoTime() + counter++, x = x, y = y, radius = radius)

    /**
     * Copy each patch in place, with a cosine falloff at the rim so there is no
     * visible circle. Samples are read from [src] and written to a copy, so
     * overlapping spots do not feed on each other.
     */
    fun apply(src: Bitmap, spots: List<Spot>): Bitmap {
        if (spots.isEmpty() || src.width <= 0 || src.height <= 0) return src
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val out = px.copyOf()

        val short = minOf(w, h).toFloat()

        for (spot in spots) {
            val cx = spot.x * w
            val cy = spot.y * h
            val r = (spot.radius * short).coerceAtLeast(2f)
            val offX = spot.offsetX * w
            val offY = spot.offsetY * h
            val r2 = r * r

            val x0 = kotlin.math.floor((cx - r).toDouble()).toInt().coerceAtLeast(0)
            val x1 = kotlin.math.ceil((cx + r).toDouble()).toInt().coerceAtMost(w - 1)
            val y0 = kotlin.math.floor((cy - r).toDouble()).toInt().coerceAtLeast(0)
            val y1 = kotlin.math.ceil((cy + r).toDouble()).toInt().coerceAtMost(h - 1)

            for (y in y0..y1) {
                val dy = (y + 0.5f) - cy
                val dy2 = dy * dy
                for (x in x0..x1) {
                    val dx = (x + 0.5f) - cx
                    val d2 = dx * dx + dy2
                    if (d2 >= r2) continue

                    // Raised-cosine (Hann) falloff: C1 smooth at both centre and rim
                    // so patches blend seamlessly without a visible ring.
                    val d = sqrt(d2)
                    val a = (0.5f * (1f + kotlin.math.cos((d / r) * Math.PI.toFloat()))).coerceIn(0f, 1f)

                    val tx = (x + offX).roundToInt().coerceIn(0, w - 1)
                    val ty = (y + offY).roundToInt().coerceIn(0, h - 1)

                    val from = px[ty * w + tx]
                    val to = out[y * w + x]

                    val fr = (from shr 16) and 0xFF
                    val fg = (from shr 8) and 0xFF
                    val fb = from and 0xFF
                    val tr = (to shr 16) and 0xFF
                    val tg = (to shr 8) and 0xFF
                    val tb = to and 0xFF

                    val nr = (tr + (fr - tr) * a).roundToInt().coerceIn(0, 255)
                    val ng = (tg + (fg - tg) * a).roundToInt().coerceIn(0, 255)
                    val nb = (tb + (fb - tb) * a).roundToInt().coerceIn(0, 255)

                    out[y * w + x] = (to and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
                }
            }
        }

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        return bmp
    }
}
