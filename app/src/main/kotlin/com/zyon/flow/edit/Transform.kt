/**
 * Flow — geometry and full edit state.
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint

/** Non-destructive geometry: rotation quarter-turns, mirror, straighten angle, crop aspect. */
data class Transform(
    val rotation: Int = 0,        // 0, 90, 180, 270
    val flipH: Boolean = false,
    val straighten: Float = 0f,   // -15..15 degrees
    val aspect: Float? = null,    // width/height ratio, null = original
    /** Leans the top edge in or out. Corrects a building shot looking up. */
    val perspectiveV: Float = 0f, // -1..1
    /** Leans the left edge in or out. */
    val perspectiveH: Float = 0f, // -1..1
) {
    val isIdentity: Boolean
        get() = (rotation % 360 == 0) &&
            !flipH &&
            kotlin.math.abs(straighten) < 1e-4f &&
            aspect == null &&
            kotlin.math.abs(perspectiveV) < 1e-4f &&
            kotlin.math.abs(perspectiveH) < 1e-4f
}

/** Everything that defines the current look. */
data class EditState(
    val presetId: String = "original",
    /** Cube key from LutPack; when set it replaces the built-in preset. */
    val lutKey: String? = null,
    /** 0..1 blend of the cube against the untouched photo. */
    val lutIntensity: Float = 1f,
    /** Artistic effect id from Effects.All. */
    val effectId: String = "none",
    /** 0..1 blend of the effect. */
    val effectIntensity: Float = 1f,
    /** Effect-specific knob, 0..1. */
    val effectParam: Float = 0.5f,
    /** Tone curves (master + per channel). */
    val curves: Curves = Curves(),
    /** Selective hue / saturation / luminance per colour band. */
    val hsl: Hsl = Hsl(),
    /** Frame drawn over the photo. */
    val border: Border = Border(),
    /** When true the mask restricts effects, adjustments, or both (see [maskTarget]). */
    val useMask: Boolean = false,
    /** Which pipeline stages receive the active mask. */
    val maskTarget: MaskTarget = MaskTarget.EFFECT,
    /** How the mask was produced: brush, linear gradient or radial spotlight. */
    val maskShape: MaskShape = MaskShape.BRUSH,
    /** Control points for the gradient shapes. */
    val maskGeometry: MaskGeometry = MaskGeometry(),
    /** When true, a new gradient adds to the painted mask instead of replacing it. */
    val maskAdditive: Boolean = false,
    /** Text captions and stickers drawn above the photo. */
    val overlays: Overlays = Overlays(),
    /** Blemish patches, applied after geometry and before the look. */
    val spots: List<Spot> = emptyList(),
    /** User layers, bottom of the stack first. Rendered after the base look. */
    val layers: List<PhotoLayer> = emptyList(),
    /** Which layer the editing panels act on. Null edits the base look. */
    val selectedLayerId: Long? = null,
    /** A .cube the user imported this session; takes precedence over lutKey. */
    val customLut: Lut? = null,
    /** Display name of the imported cube. */
    val customLutName: String? = null,
    val adjustments: Adjustments = Adjustments(),
    val transform: Transform = Transform(),
    val splitShadow: Float = 0f,   // -1..1 teal/orange wash in shadows
    val splitHighlight: Float = 0f, // -1..1 warm/cool wash in highlights
    /** 3-way tonal colour wheels (shadows / midtones / highlights + balance). */
    val colorGrading: ColorGrading = ColorGrading(),
) {
    /** True when nothing has been changed yet; drives the revert button. */
    val isPristine: Boolean get() = this == EditState()
    val preset: Preset get() = presetById(presetId)
}

enum class CropRatio(val label: String, val ratio: Float?) {
    ORIGINAL("ORIG", null),
    SQUARE("1:1", 1f),
    PORTRAIT("4:5", 4f / 5f),
    STORY("9:16", 9f / 16f),
    LANDSCAPE("16:9", 16f / 9f),
    CLASSIC("3:2", 3f / 2f),
}

object Geometry {

    /** Apply rotation, mirror, straighten and crop in one pass. */
    fun apply(src: Bitmap, t: Transform): Bitmap {
        if (src.width <= 0 || src.height <= 0) return src
        var out = src

        if (t.rotation % 360 != 0 || t.flipH || t.straighten != 0f) {
            val m = Matrix()
            if (t.flipH) m.postScale(-1f, 1f)
            m.postRotate(t.rotation.toFloat() + t.straighten)
            val rotated = Bitmap.createBitmap(out, 0, 0, out.width, out.height, m, true)
            // Straighten leaves transparent corners; compute the exact largest
            // same-aspect rectangle inscribed inside the rotated frame.
            val quarterSwap = (kotlin.math.abs(t.rotation) % 180) == 90
            val origW = if (quarterSwap) out.height else out.width
            val origH = if (quarterSwap) out.width else out.height
            out = if (t.straighten != 0f) {
                val trimmed = trimRotatedCorners(rotated, origW, origH, t.straighten)
                if (trimmed !== rotated && rotated !== src) rotated.recycle()
                trimmed
            } else {
                rotated
            }
        }

        // Perspective before the crop, so the crop frames the corrected image.
        if (t.perspectiveV != 0f || t.perspectiveH != 0f) {
            val warped = applyPerspective(out, t.perspectiveV, t.perspectiveH)
            if (warped !== out && out !== src) out.recycle()
            out = warped
        }

        val ratio = t.aspect
        if (ratio != null && ratio > 0f) {
            val cropped = cropToAspect(out, ratio)
            if (cropped !== out && out !== src) out.recycle()
            out = cropped
        }
        return out
    }

    /**
     * Keystone correction with a four-point homography.
     *
     * [v] leans the top/bottom edges inward to fix converging verticals (shooting
     * a building from below or above). [h] leans the left/right edges inward to
     * fix horizontal perspective (shooting a wall from an angle).
     *
     * Sampling an inscribed trapezoid inside the source bounds onto the full
     * output rectangle avoids transparent corner wedges and bounding-box blowup.
     */
    private fun applyPerspective(src: Bitmap, v: Float, h: Float): Bitmap {
        val w = src.width.toFloat()
        val hh = src.height.toFloat()
        if (w < 2f || hh < 2f) return src

        val vc = v.coerceIn(-1f, 1f) * 0.25f
        val hc = h.coerceIn(-1f, 1f) * 0.25f

        val topInset = if (vc > 0f) w * vc else 0f
        val botInset = if (vc < 0f) w * -vc else 0f
        val leftInset = if (hc > 0f) hh * hc else 0f
        val rightInset = if (hc < 0f) hh * -hc else 0f

        // Source quad sits strictly inside [0, w] x [0, hh], mapped to the full
        // destination frame so no transparent triangles ever appear.
        val srcPts = floatArrayOf(
            topInset, leftInset,
            w - topInset, rightInset,
            w - botInset, hh - rightInset,
            botInset, hh - leftInset,
        )
        val dstPts = floatArrayOf(
            0f, 0f,
            w, 0f,
            w, hh,
            0f, hh,
        )

        val m = Matrix()
        val ok = m.setPolyToPoly(srcPts, 0, dstPts, 0, 4)
        if (!ok) return src
        return try {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawBitmap(src, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            out
        } catch (t: Throwable) {
            src
        }
    }

    /**
     * Crop the transparent border produced by a small rotation.
     *
     * Given the pre-rotation dimensions ([origW], [origH]) and straighten angle,
     * the largest centered axis-aligned rectangle of the same aspect ratio that
     * stays completely inside the rotated photo has scale:
     *   s = min(origW / (origW*cos + origH*sin), origH / (origH*cos + origW*sin))
     */
    private fun trimRotatedCorners(src: Bitmap, origW: Int, origH: Int, degrees: Float): Bitmap {
        val rad = Math.toRadians(degrees.toDouble())
        val cos = kotlin.math.abs(kotlin.math.cos(rad)).toFloat()
        val sin = kotlin.math.abs(kotlin.math.sin(rad)).toFloat()
        val w0 = origW.toFloat().coerceAtLeast(1f)
        val h0 = origH.toFloat().coerceAtLeast(1f)
        val rotW = w0 * cos + h0 * sin
        val rotH = h0 * cos + w0 * sin
        val scale = kotlin.math.min(w0 / rotW, h0 / rotH).coerceIn(0.01f, 1f)

        val cw = (w0 * scale).toInt().coerceIn(1, src.width)
        val ch = (h0 * scale).toInt().coerceIn(1, src.height)
        val x = ((src.width - cw) / 2).coerceIn(0, src.width - cw)
        val y = ((src.height - ch) / 2).coerceIn(0, src.height - ch)
        if (x == 0 && y == 0 && cw == src.width && ch == src.height) return src
        return Bitmap.createBitmap(src, x, y, cw, ch)
    }

    fun cropToAspect(src: Bitmap, ratio: Float): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0 || ratio <= 0f) return src
        var cw = w
        var ch = h
        if (w.toFloat() / h > ratio) {
            cw = (h * ratio).toInt().coerceIn(1, w)
        } else {
            ch = (w / ratio).toInt().coerceIn(1, h)
        }
        val x = ((w - cw) / 2).coerceIn(0, w - cw)
        val y = ((h - ch) / 2).coerceIn(0, h - ch)
        if (x == 0 && y == 0 && cw == w && ch == h) return src
        return Bitmap.createBitmap(src, x, y, cw, ch)
    }
}
