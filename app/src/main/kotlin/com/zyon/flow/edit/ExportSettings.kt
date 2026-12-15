/**
 * Flow — export settings.
 *
 * Until now the app wrote a single fixed JPEG at 95. Format, quality and output
 * size are the three things people actually reach for after an edit, so they get a
 * real screen instead of a guess.
 */

package com.zyon.flow.edit

import android.os.Build
import java.util.Locale
import kotlin.math.abs

enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    JPEG("JPEG", "jpg", "image/jpeg"),
    PNG("PNG", "png", "image/png"),
    WEBP("WebP", "webp", "image/webp"),
    ;

    val compressFormat: android.graphics.Bitmap.CompressFormat
        get() = when (this) {
            JPEG -> android.graphics.Bitmap.CompressFormat.JPEG
            PNG -> android.graphics.Bitmap.CompressFormat.PNG
            WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                android.graphics.Bitmap.CompressFormat.WEBP
            }
        }

    /** PNG is lossless, so the quality slider is meaningless for it. */
    val usesQuality: Boolean get() = this != PNG
}

enum class ExportSize(val label: String, val maxDim: Int?) {
    ORIGINAL("Original", null),
    PX_3000("3000 px", 3000),
    PX_2048("2048 px", 2048),
    PX_1080("1080 px", 1080),
}

data class ExportSettings(
    val format: ExportFormat = ExportFormat.JPEG,
    /** 70..100. Ignored for PNG. */
    val quality: Int = 95,
    val size: ExportSize = ExportSize.ORIGINAL,
) {
    /**
     * Scale a bitmap down to the requested long edge. Returns the input when no
     * scaling is needed, so the caller can compare identity before recycling.
     */
    fun fit(src: android.graphics.Bitmap): android.graphics.Bitmap {
        val limit = size.maxDim ?: return src
        val longEdge = maxOf(src.width, src.height)
        if (longEdge <= limit) return src
        val scale = limit.toFloat() / longEdge
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return android.graphics.Bitmap.createScaledBitmap(src, w, h, true)
    }

    /** Output width and height after applying [size] to a source image. */
    fun outputDimensions(sourceWidth: Int, sourceHeight: Int): Pair<Int, Int> {
        if (sourceWidth <= 0 || sourceHeight <= 0) return 0 to 0
        val srcLong = maxOf(sourceWidth, sourceHeight)
        val longEdge = (size.maxDim ?: srcLong).coerceAtMost(srcLong)
        val scale = longEdge.toFloat() / srcLong
        val w = (sourceWidth * scale).toInt().coerceAtLeast(1)
        val h = (sourceHeight * scale).toInt().coerceAtLeast(1)
        return w to h
    }

    /** Rough estimate shown under the button, so the choice has a cost attached. */
    fun estimatedMb(width: Int, height: Int): Float {
        if (width <= 0 || height <= 0) return 0f
        val px = width.toLong() * height.toLong()
        return when (format) {
            ExportFormat.PNG -> (px * 3.1f) / 1_000_000f
            ExportFormat.WEBP -> (px * (quality / 100f) * 0.55f) / 1_000_000f
            ExportFormat.JPEG -> (px * (quality / 100f) * 0.85f) / 1_000_000f
        }
    }

    /** Human-readable estimated file size ("~2.4 MB" or "~420 KB"). */
    fun estimatedSizeLabel(width: Int, height: Int): String {
        val mb = estimatedMb(width, height)
        if (mb <= 0f) return "—"
        return if (mb < 1f) {
            "~${(mb * 1000f).toInt().coerceAtLeast(1)} KB"
        } else {
            "~" + String.format(Locale.US, "%.1f MB", mb)
        }
    }

    companion object {
        private val COMMON_RATIOS = listOf(
            "1:1" to 1f,
            "4:3" to 4f / 3f,
            "3:4" to 3f / 4f,
            "3:2" to 3f / 2f,
            "2:3" to 2f / 3f,
            "4:5" to 4f / 5f,
            "5:4" to 5f / 4f,
            "16:9" to 16f / 9f,
            "9:16" to 9f / 16f,
            "21:9" to 21f / 9f,
        )

        /** Friendly aspect ratio label (e.g. "4:3", "16:9", "1:1"). */
        fun aspectLabel(width: Int, height: Int): String {
            if (width <= 0 || height <= 0) return "—"
            val r = width.toFloat() / height.toFloat()
            val match = COMMON_RATIOS.minByOrNull { abs(it.second - r) }
            if (match != null && abs(match.second - r) / match.second < 0.03f) {
                return match.first
            }
            val g = gcd(width, height)
            val rw = width / g
            val rh = height / g
            return if (rw <= 25 && rh <= 25) {
                "$rw:$rh"
            } else {
                String.format(Locale.US, "%.2f:1", r)
            }
        }

        private fun gcd(a: Int, b: Int): Int {
            var x = a
            var y = b
            while (y != 0) {
                val t = x % y
                x = y
                y = t
            }
            return x.coerceAtLeast(1)
        }
    }
}
