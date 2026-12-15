/**
 * Flow — 3D LUT engine.
 *
 * A LUT is a size^3 cube of RGB triples. Files (.cube / .xray text) list them as
 * "r g b" floats, red varying fastest. We sample with trilinear interpolation so
 * a 17^3 cube reads smooth at full resolution.
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import java.io.InputStream

class Lut(
    val size: Int,
    /** size^3 * 3 floats, ordered r fastest, then g, then b. */
    val data: FloatArray,
) {
    init {
        require(size >= 2) { "LUT size must be >= 2" }
        require(data.size >= size * size * size * 3) { "LUT data too small" }
    }

    /**
     * Trilinear sample. Inputs are 0..1; output is 0..1 per channel.
     */
    fun sample(r: Float, g: Float, b: Float): FloatArray {
        val out = FloatArray(3)
        sampleInto(r, g, b, out)
        return out
    }

    /** Allocation-free trilinear sample into a caller-owned 3-float buffer. */
    fun sampleInto(r: Float, g: Float, b: Float, out: FloatArray) {
        val s = size
        val maxIdx = s - 1
        val fr = r.coerceIn(0f, 1f) * maxIdx
        val fg = g.coerceIn(0f, 1f) * maxIdx
        val fb = b.coerceIn(0f, 1f) * maxIdx

        val r0 = fr.toInt().coerceAtMost(maxIdx)
        val g0 = fg.toInt().coerceAtMost(maxIdx)
        val b0 = fb.toInt().coerceAtMost(maxIdx)
        val r1 = if (r0 < maxIdx) r0 + 1 else maxIdx
        val g1 = if (g0 < maxIdx) g0 + 1 else maxIdx
        val b1 = if (b0 < maxIdx) b0 + 1 else maxIdx

        val dr = fr - r0
        val dg = fg - g0
        val db = fb - b0

        val b0Row = b0 * s
        val b1Row = b1 * s
        val i000 = ((b0Row + g0) * s + r0) * 3
        val i100 = ((b0Row + g0) * s + r1) * 3
        val i010 = ((b0Row + g1) * s + r0) * 3
        val i110 = ((b0Row + g1) * s + r1) * 3
        val i001 = ((b1Row + g0) * s + r0) * 3
        val i101 = ((b1Row + g0) * s + r1) * 3
        val i011 = ((b1Row + g1) * s + r0) * 3
        val i111 = ((b1Row + g1) * s + r1) * 3

        val d = data
        for (c in 0..2) {
            val c000 = d[i000 + c]
            val c100 = d[i100 + c]
            val c010 = d[i010 + c]
            val c110 = d[i110 + c]
            val c001 = d[i001 + c]
            val c101 = d[i101 + c]
            val c011 = d[i011 + c]
            val c111 = d[i111 + c]

            val c00 = c000 + (c100 - c000) * dr
            val c10 = c010 + (c110 - c010) * dr
            val c01 = c001 + (c101 - c001) * dr
            val c11 = c011 + (c111 - c011) * dr

            val c0 = c00 + (c10 - c00) * dg
            val c1 = c01 + (c11 - c01) * dg

            out[c] = c0 + (c1 - c0) * db
        }
    }

    companion object {
        /** Parse the plain text cube format: one "r g b" triple per line, 0..1. */
        fun fromText(stream: InputStream): Lut? {
            val values = ArrayList<Float>(17 * 17 * 17 * 3)
            stream.bufferedReader().useLines { lines ->
                lines.forEach { line ->
                    val t = line.trim()
                    if (t.isEmpty() || t.startsWith("#")) return@forEach
                    val parts = t.split(' ', '\t').filter { it.isNotEmpty() }
                    if (parts.size < 3) return@forEach
                    for (i in 0..2) {
                        val f = parts[i].toFloatOrNull()
                        if (f == null || !f.isFinite()) return null
                        values.add(f)
                    }
                }
            }
            val n = values.size / 3
            val size = Math.round(Math.cbrt(n.toDouble())).toInt()
            if (size < 2 || size * size * size != n) return null
            return Lut(size, values.toFloatArray())
        }

        /** Apply the LUT to a whole bitmap (CPU, trilinear). */
        fun apply(src: Bitmap, lut: Lut, strength: Float = 1f): Bitmap {
            if (strength <= 0.001f || src.width <= 0 || src.height <= 0) return src
            val w = src.width
            val h = src.height
            val px = IntArray(w * h)
            src.getPixels(px, 0, w, 0, 0, w, h)

            val s = strength.coerceIn(0f, 1f)
            val sampleBuf = FloatArray(3)
            val inv255 = 1f / 255f
            for (i in px.indices) {
                val v = px[i]
                // Android bitmaps are ARGB ints: red lives in bits 16..23.
                val r = ((v shr 16) and 0xFF) * inv255
                val g = ((v shr 8) and 0xFF) * inv255
                val b = (v and 0xFF) * inv255
                lut.sampleInto(r, g, b, sampleBuf)
                val nr = r + (sampleBuf[0].coerceIn(0f, 1f) - r) * s
                val ng = g + (sampleBuf[1].coerceIn(0f, 1f) - g) * s
                val nb = b + (sampleBuf[2].coerceIn(0f, 1f) - b) * s
                px[i] = (v and 0xFF000000.toInt()) or
                    ((nr * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                    ((ng * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                    (nb * 255f + 0.5f).toInt().coerceIn(0, 255)
            }

            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(px, 0, w, 0, 0, w, h)
            return out
        }

        /**
         * Mathematically compose multiple LUTs (each with its own 0..1 strength) into
         * a single 3D LUT cube. Sampling the resulting cube reproduces applying each
         * cube sequentially at its exact intensity.
         */
        fun combine(layers: List<Pair<Lut, Float>>, size: Int = 17): Lut? {
            val active = layers.filter { it.second > 0.001f }
            if (active.isEmpty()) return null
            val safeSize = size.coerceAtLeast(2)
            val data = FloatArray(safeSize * safeSize * safeSize * 3)
            val maxIdx = (safeSize - 1).toFloat()
            val sampleBuf = FloatArray(3)
            var ptr = 0
            for (bi in 0 until safeSize) {
                val b0 = bi / maxIdx
                for (gi in 0 until safeSize) {
                    val g0 = gi / maxIdx
                    for (ri in 0 until safeSize) {
                        var r = ri / maxIdx
                        var g = g0
                        var b = b0
                        for ((lut, strength) in active) {
                            val s = strength.coerceIn(0f, 1f)
                            lut.sampleInto(r, g, b, sampleBuf)
                            r = (r + (sampleBuf[0].coerceIn(0f, 1f) - r) * s).coerceIn(0f, 1f)
                            g = (g + (sampleBuf[1].coerceIn(0f, 1f) - g) * s).coerceIn(0f, 1f)
                            b = (b + (sampleBuf[2].coerceIn(0f, 1f) - b) * s).coerceIn(0f, 1f)
                        }
                        data[ptr++] = r
                        data[ptr++] = g
                        data[ptr++] = b
                    }
                }
            }
            return Lut(safeSize, data)
        }
    }
}
