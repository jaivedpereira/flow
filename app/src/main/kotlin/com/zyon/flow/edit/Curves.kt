/**
 * Flow — tone curves and borders.
 *
 * Curves use monotone cubic interpolation (Fritsch–Carlson) so the curve never
 * overshoots between control points, which is what keeps skin tones from
 * banding. Each channel gets its own 256-entry lookup table.
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.roundToInt

data class CurvePoint(val x: Float, val y: Float)

data class Curve(
    val points: List<CurvePoint> = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f)),
) {
    /** 256-entry LUT built with monotone cubic interpolation. */
    fun lut(): IntArray {
        // Drop points that sit on top of each other: a zero-width segment makes
        // the slope undefined and used to produce a divide-by-huge value.
        val raw = points.filter { it.x.isFinite() && it.y.isFinite() }.sortedBy { it.x }
        val pts = ArrayList<CurvePoint>(raw.size)
        for (p in raw) {
            val q = CurvePoint(p.x.coerceIn(0f, 1f), p.y.coerceIn(0f, 1f))
            if (pts.isEmpty() || q.x - pts.last().x >= 1e-4f) pts.add(q)
        }
        val out = IntArray(256)
        if (pts.size < 2) {
            for (i in 0..255) out[i] = i
            return out
        }
        val n = pts.size
        val xs = FloatArray(n) { pts[it].x.coerceIn(0f, 1f) }
        val ys = FloatArray(n) { pts[it].y.coerceIn(0f, 1f) }

        // slopes
        val d = FloatArray(n - 1)
        for (i in 0 until n - 1) {
            val dx = (xs[i + 1] - xs[i]).coerceAtLeast(1e-5f)
            d[i] = (ys[i + 1] - ys[i]) / dx
        }
        val m = FloatArray(n)
        m[0] = d[0]
        m[n - 1] = d[n - 2]
        for (i in 1 until n - 1) {
            if (d[i - 1] * d[i] <= 0f) {
                m[i] = 0f          // local extremum: flatten to avoid overshoot
            } else {
                m[i] = (d[i - 1] + d[i]) / 2f
            }
        }
        // Fritsch–Carlson limiter
        for (i in 0 until n - 1) {
            if (d[i] == 0f) {
                m[i] = 0f
                m[i + 1] = 0f
                continue
            }
            val a = m[i] / d[i]
            val b = m[i + 1] / d[i]
            val s = a * a + b * b
            if (s > 9f) {
                val t = 3f / kotlin.math.sqrt(s)
                m[i] = t * a * d[i]
                m[i + 1] = t * b * d[i]
            }
        }

        for (i in 0..255) {
            val x = i / 255f
            var seg = 0
            while (seg < n - 2 && x > xs[seg + 1]) seg++
            val h = (xs[seg + 1] - xs[seg]).coerceAtLeast(1e-5f)
            val t = ((x - xs[seg]) / h).coerceIn(0f, 1f)
            val t2 = t * t
            val t3 = t2 * t
            val h00 = 2 * t3 - 3 * t2 + 1
            val h10 = t3 - 2 * t2 + t
            val h01 = -2 * t3 + 3 * t2
            val h11 = t3 - t2
            val y = h00 * ys[seg] + h10 * h * m[seg] + h01 * ys[seg + 1] + h11 * h * m[seg + 1]
            out[i] = kotlin.math.round(y.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
        }
        return out
    }

    val isIdentity: Boolean
        get() = points.size < 2 || (
            points.size == 2 &&
                points[0].x == 0f && points[0].y == 0f &&
                points[1].x == 1f && points[1].y == 1f
            )
}

data class Curves(
    val master: Curve = Curve(),
    val red: Curve = Curve(),
    val green: Curve = Curve(),
    val blue: Curve = Curve(),
) {
    val isIdentity: Boolean
        get() = master.isIdentity && red.isIdentity && green.isIdentity && blue.isIdentity

    fun apply(src: Bitmap): Bitmap {
        if (isIdentity || src.width <= 0 || src.height <= 0) return src
        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        val mLut = master.lut()
        val rLut = red.lut()
        val gLut = green.lut()
        val bLut = blue.lut()
        val out = IntArray(w * h)

        for (i in px.indices) {
            val p = px[i]
            var r = mLut[(p shr 16) and 0xFF]
            var g = mLut[(p shr 8) and 0xFF]
            var b = mLut[p and 0xFF]
            r = rLut[r]
            g = gLut[g]
            b = bLut[b]
            out[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }

        val res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        res.setPixels(out, 0, w, 0, 0, w, h)
        return res
    }
}

/** Frame drawn over or around the photo. Width is a fraction of the shorter edge. */
data class Border(
    val width: Float = 0f,        // 0..0.10
    val color: Int = 0xFFFFFFFF.toInt(),
    val rounded: Float = 0f,      // corner radius as fraction of short edge
    val frameStyle: FrameStyle = FrameStyle.CLEAN,
    val showLutName: Boolean = false,
) {
    val isNone: Boolean
        get() = when (frameStyle) {
            FrameStyle.NONE -> true
            FrameStyle.CLEAN -> width <= 0.001f
            FrameStyle.EXIF_LIGHT, FrameStyle.EXIF_DARK, FrameStyle.FILM_STRIP -> false
        }

    fun apply(
        src: Bitmap,
        exifInfo: ExifInfo? = null,
        lutName: String? = null,
    ): Bitmap {
        if (isNone || src.width <= 0 || src.height <= 0) return src
        return when (frameStyle) {
            FrameStyle.NONE -> src
            FrameStyle.CLEAN -> applyCleanBorder(src)
            FrameStyle.EXIF_LIGHT -> applyEditorialFrame(src, exifInfo, lutName, dark = false)
            FrameStyle.EXIF_DARK -> applyEditorialFrame(src, exifInfo, lutName, dark = true)
            FrameStyle.FILM_STRIP -> applyFilmStripFrame(src, exifInfo, lutName)
        }
    }

    private fun applyCleanBorder(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(src, 0f, 0f, null)

        val short = minOf(w, h).toFloat()
        val t = (width.coerceIn(0f, 0.10f) * short).coerceAtMost(short * 0.45f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = this@Border.color
        }
        val inner = RectF(t, t, w - t, h - t)
        val path = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
            if (rounded > 0.001f) {
                val maxR = minOf(inner.width(), inner.height()) * 0.5f
                val r = (rounded.coerceIn(0f, 0.4f) * short).coerceIn(0f, maxR.coerceAtLeast(0f))
                addRoundRect(inner, r, r, Path.Direction.CW)
            } else {
                addRect(inner, Path.Direction.CW)
            }
        }
        canvas.drawPath(path, paint)
        return out
    }

    private fun applyEditorialFrame(
        src: Bitmap,
        exifInfo: ExifInfo?,
        lutName: String?,
        dark: Boolean,
    ): Bitmap {
        val w = src.width
        val h = src.height
        val short = minOf(w, h).toFloat()
        val pad = (short * (0.045f + width.coerceIn(0f, 0.10f) * 0.55f)).roundToInt().coerceAtLeast(12)
        val bottomH = (short * 0.145f).roundToInt().coerceAtLeast((pad * 2.2f).roundToInt())
        val outW = w + pad * 2
        val outH = h + pad + bottomH

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val bg = if (dark) 0xFF141416.toInt() else 0xFFFAFAFA.toInt()
        val primary = if (dark) 0xFFF2F0EC.toInt() else 0xFF18181A.toInt()
        val secondary = if (dark) 0xFF9A9894.toInt() else 0xFF6E6D6A.toInt()
        val meta = if (dark) 0xFFCFCBC3.toInt() else 0xFF333336.toInt()
        val hairline = if (dark) 0x24FFFFFF else 0x16000000
        val badgeBg = if (dark) 0x22FFFFFF else 0x12000000
        val accentRed = 0xFFD0382C.toInt()

        canvas.drawColor(bg)

        val photoRect = RectF(pad.toFloat(), pad.toFloat(), (pad + w).toFloat(), (pad + h).toFloat())
        val cornerR = if (rounded > 0.001f) {
            (rounded.coerceIn(0f, 0.4f) * short).coerceAtMost(short * 0.25f)
        } else {
            0f
        }
        canvas.save()
        if (cornerR > 0.5f) {
            val clipPath = Path().apply { addRoundRect(photoRect, cornerR, cornerR, Path.Direction.CW) }
            canvas.clipPath(clipPath)
        }
        canvas.drawBitmap(src, pad.toFloat(), pad.toFloat(), null)
        canvas.restore()

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (short * 0.0015f).coerceIn(1f, 3f)
            color = hairline
        }
        if (cornerR > 0.5f) {
            canvas.drawRoundRect(photoRect, cornerR, cornerR, borderPaint)
        } else {
            canvas.drawRect(photoRect, borderPaint)
        }

        val stripTop = (pad + h).toFloat()
        val midY = stripTop + bottomH * 0.5f
        val leftX = pad.toFloat()
        val rightX = (outW - pad).toFloat()
        val availW = (rightX - leftX).coerceAtLeast(1f)

        val titlePx = (bottomH * 0.22f).coerceIn(10f, 72f)
        val subPx = (bottomH * 0.16f).coerceIn(8f, 52f)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primary
            textSize = titlePx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.04f
            textAlign = Paint.Align.LEFT
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondary
            textSize = subPx
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            letterSpacing = 0.03f
            textAlign = Paint.Align.LEFT
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = meta
            textSize = subPx * 1.06f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = secondary
            textSize = subPx * 0.92f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }

        val camera = exifInfo?.camera?.trim().orEmpty()
        val lens = exifInfo?.lens?.trim().orEmpty()
        val settings = exifInfo?.settings?.trim().orEmpty()
        val date = exifInfo?.date?.trim().orEmpty()
        val badgeText = if (showLutName && !lutName.isNullOrBlank()) lutName.trim().uppercase() else ""

        val hasRightMeta = settings.isNotBlank() || date.isNotBlank()
        val leftMaxW = if (hasRightMeta) availW * 0.52f else availW * 0.68f
        val rightMaxW = availW * 0.48f

        val primaryLabel = camera.ifBlank { if (exifInfo == null || exifInfo.isEmpty) "FLOW" else "" }
        val lineGap = titlePx * 0.42f

        if (primaryLabel.isNotBlank()) {
            var drawX = leftX
            val titleY = if (lens.isNotBlank()) midY - lineGap * 0.45f else midY + titlePx * 0.34f
            if (camera.isNotBlank()) {
                val dotR = (titlePx * 0.19f).coerceAtLeast(2f)
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = accentRed
                }
                canvas.drawCircle(drawX + dotR, titleY - titlePx * 0.34f, dotR, dotPaint)
                drawX += dotR * 2f + titlePx * 0.35f
            }
            val fittedTitle = ellipsizeText(primaryLabel, titlePaint, (leftMaxW - (drawX - leftX)).coerceAtLeast(24f))
            canvas.drawText(fittedTitle, drawX, titleY, titlePaint)
            if (lens.isNotBlank()) {
                val fittedLens = ellipsizeText(lens, subPaint, leftMaxW)
                canvas.drawText(fittedLens, leftX, titleY + subPx * 1.32f, subPaint)
            }
        }

        if (hasRightMeta) {
            val topY = if (settings.isNotBlank() && date.isNotBlank()) {
                midY - lineGap * 0.35f
            } else {
                midY + subPx * 0.35f
            }
            if (settings.isNotBlank()) {
                val fittedSettings = ellipsizeText(settings, metaPaint, rightMaxW)
                canvas.drawText(fittedSettings, rightX, topY, metaPaint)
            }
            if (date.isNotBlank()) {
                val dateY = if (settings.isNotBlank()) topY + subPx * 1.32f else topY
                val fittedDate = ellipsizeText(date, datePaint, rightMaxW)
                canvas.drawText(fittedDate, rightX, dateY, datePaint)
            }
        }

        if (badgeText.isNotBlank()) {
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = primary
                textSize = (subPx * 0.88f).coerceAtLeast(8f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                letterSpacing = 0.08f
                textAlign = Paint.Align.CENTER
            }
            val padH = badgePaint.textSize * 0.72f
            val padV = badgePaint.textSize * 0.42f
            val maxBadgeW = if (hasRightMeta) availW * 0.24f else availW * 0.34f
            val fittedBadge = ellipsizeText(badgeText, badgePaint, (maxBadgeW - padH * 2f).coerceAtLeast(16f))
            val textW = badgePaint.measureText(fittedBadge)
            val pillW = textW + padH * 2f
            val pillH = badgePaint.textSize + padV * 2f
            val pillRight = if (hasRightMeta) {
                val leftEdge = leftX + leftMaxW
                val rightEdge = rightX - rightMaxW
                val centerX = if (rightEdge - leftEdge >= pillW + padH) {
                    (leftEdge + rightEdge) * 0.5f
                } else {
                    leftX + availW * 0.5f
                }
                centerX + pillW * 0.5f
            } else {
                rightX
            }
            val pillRect = RectF(
                pillRight - pillW,
                midY - pillH * 0.5f,
                pillRight,
                midY + pillH * 0.5f,
            )
            // Only draw centered badge if it will not collide with metadata text.
            val safeToDraw = !hasRightMeta || (pillRect.width() < availW * 0.28f && availW > pillW * 3.6f)
            if (safeToDraw) {
                val pillBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = badgeBg
                }
                canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, pillBgPaint)
                canvas.drawText(
                    fittedBadge,
                    pillRect.centerX(),
                    pillRect.centerY() + badgePaint.textSize * 0.34f,
                    badgePaint,
                )
            }
        }

        return out
    }

    private fun applyFilmStripFrame(
        src: Bitmap,
        exifInfo: ExifInfo?,
        lutName: String?,
    ): Bitmap {
        val w = src.width
        val h = src.height
        val short = minOf(w, h).toFloat()
        val sidePad = (short * (0.032f + width.coerceIn(0f, 0.10f) * 0.35f)).roundToInt().coerceAtLeast(8)
        val railH = (short * 0.115f).roundToInt().coerceAtLeast(24)
        val outW = w + sidePad * 2
        val outH = h + railH * 2

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(0xFF0E0D0C.toInt())

        // Exposed negative frame
        val frameRect = RectF(sidePad.toFloat(), railH.toFloat(), (sidePad + w).toFloat(), (railH + h).toFloat())
        canvas.drawBitmap(src, sidePad.toFloat(), railH.toFloat(), null)
        val gatePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (short * 0.0018f).coerceIn(1f, 3f)
            color = 0xFF2B2825.toInt()
        }
        canvas.drawRect(frameRect, gatePaint)

        // 35mm sprocket perforations on top & bottom rails
        val holeH = railH * 0.33f
        val holeW = holeH * 1.45f
        val holeR = holeH * 0.22f
        val pitch = holeW * 1.95f
        val count = ((outW - sidePad * 2f) / pitch).toInt().coerceAtLeast(3)
        val totalSpan = (count - 1) * pitch + holeW
        val startX = (outW - totalSpan) * 0.5f
        val topHoleY = railH * 0.30f - holeH * 0.5f
        val botHoleY = outH - railH * 0.30f - holeH * 0.5f

        val holeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFF282522.toInt()
        }
        val holeRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (short * 0.0012f).coerceIn(1f, 2f)
            color = 0xFF3E3934.toInt()
        }
        for (i in 0 until count) {
            val hx = startX + i * pitch
            val topR = RectF(hx, topHoleY, hx + holeW, topHoleY + holeH)
            val botR = RectF(hx, botHoleY, hx + holeW, botHoleY + holeH)
            canvas.drawRoundRect(topR, holeR, holeR, holeFill)
            canvas.drawRoundRect(topR, holeR, holeR, holeRim)
            canvas.drawRoundRect(botR, holeR, holeR, holeFill)
            canvas.drawRoundRect(botR, holeR, holeR, holeRim)
        }

        // Warm amber film-edge markings
        val stampPx = (railH * 0.21f).coerceIn(8f, 44f)
        val amberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE89D42.toInt()
            textSize = stampPx
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val amberDimPaint = Paint(amberPaint).apply {
            color = 0xFFD08636.toInt()
            textSize = stampPx * 0.90f
        }

        val leftX = sidePad.toFloat()
        val rightX = (outW - sidePad).toFloat()
        val topTextY = railH * 0.78f
        val botTextY = (railH + h) + railH * 0.36f

        amberPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("▶ 36A", leftX, topTextY, amberPaint)

        val stockLabel = if (showLutName && !lutName.isNullOrBlank()) {
            lutName.trim().uppercase()
        } else {
            "FLOW 400"
        }
        amberPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(ellipsizeText(stockLabel, amberPaint, (rightX - leftX) * 0.65f), rightX, topTextY, amberPaint)

        val camStamp = exifInfo?.camera?.trim().orEmpty().uppercase().ifBlank { "35MM" }
        amberDimPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(ellipsizeText(camStamp, amberDimPaint, (rightX - leftX) * 0.46f), leftX, botTextY, amberDimPaint)

        val rightParts = listOfNotNull(
            exifInfo?.settings?.trim()?.takeIf { it.isNotBlank() },
            exifInfo?.date?.trim()?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        if (rightParts.isNotBlank()) {
            amberDimPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(ellipsizeText(rightParts, amberDimPaint, (rightX - leftX) * 0.52f), rightX, botTextY, amberDimPaint)
        }

        return out
    }

    private fun ellipsizeText(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || maxWidth <= 0f || paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length - 1
        while (end > 1 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
            end--
        }
        return text.substring(0, end.coerceAtLeast(1)) + ellipsis
    }

    companion object {
        val Palette = intArrayOf(
            0xFFFFFFFF.toInt(),
            0xFF000000.toInt(),
            0xFFEDE7DC.toInt(),
            0xFFE8C39E.toInt(),
            0xFFB5523B.toInt(),
            0xFF3B5B7A.toInt(),
            0xFF4E6151.toInt(),
            0xFF8E6C88.toInt(),
        )
    }
}
