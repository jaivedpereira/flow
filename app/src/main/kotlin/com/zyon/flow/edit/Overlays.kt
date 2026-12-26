/**
 * Flow — text and sticker overlays.
 *
 * Overlays are drawn last, after the border, so captions sit on top of the
 * frame. Positions are normalised so a look survives any export resolution.
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.max

enum class FrameStyle(val id: String, val label: String) {
    NONE("none", "None"),
    CLEAN("clean", "Clean"),
    EXIF_LIGHT("exif_light", "EXIF Light"),
    EXIF_DARK("exif_dark", "EXIF Dark"),
    FILM_STRIP("film_strip", "Film"),
    ;

    companion object {
        fun fromId(id: String?): FrameStyle {
            if (id.isNullOrBlank()) return CLEAN
            return entries.firstOrNull { it.id.equals(id, ignoreCase = true) }
                ?: entries.firstOrNull { it.name.equals(id, ignoreCase = true) }
                ?: CLEAN
        }
    }
}

data class ExifInfo(
    val camera: String = "",
    val lens: String = "",
    val settings: String = "",
    val date: String = "",
) {
    val isEmpty: Boolean
        get() = camera.isBlank() && lens.isBlank() && settings.isBlank() && date.isBlank()
}

enum class TextStyle(val label: String) {
    SERIF("Serif"),
    SANS("Sans"),
    MONO("Mono"),
    ;

    val family: Typeface?
        get() = when (this) {
            SERIF -> Typeface.SERIF
            SANS -> Typeface.SANS_SERIF
            MONO -> Typeface.MONOSPACE
        }
}

data class TextLayer(
    val id: Long,
    val text: String = "FLOW",
    val x: Float = 0.5f,          // normalised centre
    val y: Float = 0.85f,
    val size: Float = 0.08f,      // fraction of the shorter edge
    val color: Int = 0xFFFFFFFF.toInt(),
    val style: TextStyle = TextStyle.SANS,
    /** File name inside files/fonts; when set it overrides [style]. */
    val fontFile: String? = null,
    val bold: Boolean = true,
    val letterSpacing: Float = 0.15f,
    val shadow: Boolean = true,
    val rotation: Float = 0f,
    val visible: Boolean = true,
    val opacity: Float = 1f,
) {
    fun isBlank(): Boolean = text.isBlank() || !visible || opacity <= 0.004f
}

data class StickerLayer(
    val id: Long,
    val emoji: String,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val size: Float = 0.14f,
    val rotation: Float = 0f,
    val visible: Boolean = true,
    val opacity: Float = 1f,
)

/** Everything drawn above the photo. */
data class Overlays(
    val texts: List<TextLayer> = emptyList(),
    val stickers: List<StickerLayer> = emptyList(),
) {
    val isEmpty: Boolean
        get() = texts.none { !it.isBlank() } && stickers.none { it.visible && it.opacity > 0.004f }

    /**
     * @param customTypeface resolves a stored font file name to a Typeface.
     *   Null keeps the built-in families, which is what batch/exports fall back to.
     */
    fun apply(
        src: Bitmap,
        customTypeface: ((String?, Boolean) -> Typeface?)? = null,
    ): Bitmap {
        if (isEmpty || src.width <= 0 || src.height <= 0) return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawBitmap(src, 0f, 0f, null)

        val short = minOf(src.width, src.height).toFloat()

        stickers.filter { it.visible && it.opacity > 0.004f && it.size > 0f }.forEach { s ->
            val alpha = (s.opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = (s.size * short).coerceAtLeast(1f)
                textAlign = Paint.Align.CENTER
                this.alpha = alpha
            }
            canvas.save()
            canvas.rotate(s.rotation, s.x * src.width, s.y * src.height)
            // emoji baseline sits below the visual centre; nudge by a third of the size
            canvas.drawText(
                s.emoji,
                s.x * src.width,
                s.y * src.height + paint.textSize * 0.33f,
                paint,
            )
            canvas.restore()
        }

        texts.filter { !it.isBlank() && it.size > 0f }.forEach { t ->
            val op = t.opacity.coerceIn(0f, 1f)
            val baseAlpha = Color.alpha(t.color)
            val finalAlpha = (baseAlpha * op).toInt().coerceIn(0, 255)
            val textPx = (t.size * short).coerceAtLeast(1f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(finalAlpha, Color.red(t.color), Color.green(t.color), Color.blue(t.color))
                textSize = textPx
                textAlign = Paint.Align.CENTER
                typeface = customTypeface?.invoke(t.fontFile, t.bold)
                    ?: Typeface.create(
                        t.style.family,
                        if (t.bold) Typeface.BOLD else Typeface.NORMAL,
                    )
                letterSpacing = t.letterSpacing
                if (t.shadow) {
                    setShadowLayer(
                        max(2f, textPx * 0.06f),
                        0f,
                        textPx * 0.02f,
                        Color.argb((150 * op).toInt().coerceIn(0, 255), 0, 0, 0),
                    )
                }
            }
            val cx = t.x * src.width
            val cy = t.y * src.height
            val lines = t.text.split('\n')
            canvas.save()
            canvas.rotate(t.rotation, cx, cy)
            if (lines.size == 1) {
                canvas.drawText(t.text, cx, cy, paint)
            } else {
                val lineHeight = paint.fontSpacing
                val totalOffset = (lines.size - 1) * lineHeight * 0.5f
                lines.forEachIndexed { idx, line ->
                    canvas.drawText(line, cx, cy - totalOffset + idx * lineHeight, paint)
                }
            }
            canvas.restore()
        }

        return out
    }

    /** Render onto a transparent bitmap so callers can composite with any [LayerBlendMode]. */
    fun renderTransparent(
        width: Int,
        height: Int,
        customTypeface: ((String?, Boolean) -> Typeface?)? = null,
    ): Bitmap {
        val blank = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        if (isEmpty) return blank
        val out = apply(blank, customTypeface)
        if (out !== blank) blank.recycle()
        return out
    }

    fun nextTextId(): Long = (texts.maxOfOrNull { it.id } ?: 0L) + 1
    fun nextStickerId(): Long = (stickers.maxOfOrNull { it.id } ?: 0L) + 1
}

/** Curated stickers: film-era marks that match the app's look. */
val StickerPalette: List<String> = listOf(
    "✕", "◯", "◇", "★", "✦", "▲", "❖", "◆",
    "→", "⟵", "↗", "⇄", "†", "§", "¶", "※",
    "▣", "▤", "◭", "◮", "❉", "❋", "✱", "✲",
    "①②③", "№", "™", "©", "®", "°", "‰", "∞",
)

/** Small helper so the UI can show a readable position. */
fun TextLayer.positionLabel(): String =
    "${(x * 100).toInt()}%, ${(y * 100).toInt()}%"
