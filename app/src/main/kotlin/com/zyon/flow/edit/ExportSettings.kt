/**
 * Flow — export settings.
 *
 * Until now the app wrote a single fixed JPEG at 95. Format, quality and output
 * size are the three things people actually reach for after an edit, so they get a
 * real screen instead of a guess.
 */

package com.zyon.flow.edit

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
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
    /** When true, strip camera EXIF metadata from exported files. */
    val stripExif: Boolean = false,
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

/** Named export preset bundling format/quality/size/EXIF and an optional crop aspect. */
data class ExportProfile(
    val id: String,
    val name: String,
    val settings: ExportSettings,
    val aspect: CropRatio? = null,
    val builtIn: Boolean = false,
) {
    /** Compact technical summary shown on chips (e.g. "JPEG 90% · 1080 px · 4:5 · No EXIF"). */
    fun summary(): String {
        val fmt = if (settings.format.usesQuality) {
            "${settings.format.label} ${settings.quality}%"
        } else {
            settings.format.label
        }
        val parts = mutableListOf(fmt, settings.size.label)
        aspect?.takeIf { it != CropRatio.ORIGINAL }?.let { parts += it.label }
        if (settings.stripExif) parts += "No EXIF"
        return parts.joinToString(" · ")
    }
}

/** Built-in and user-saved [ExportProfile] presets backed by SharedPreferences JSON. */
object ExportProfileStore {

    private const val PREFS = "flow_export_profiles"
    private const val KEY = "custom_profiles"

    val BUILT_IN: List<ExportProfile> = listOf(
        ExportProfile(
            id = "builtin_original",
            name = "Original · Full",
            settings = ExportSettings(
                format = ExportFormat.JPEG,
                quality = 95,
                size = ExportSize.ORIGINAL,
                stripExif = false,
            ),
            aspect = null,
            builtIn = true,
        ),
        ExportProfile(
            id = "builtin_instagram_45",
            name = "Instagram 4:5",
            settings = ExportSettings(
                format = ExportFormat.JPEG,
                quality = 90,
                size = ExportSize.PX_1080,
                stripExif = true,
            ),
            aspect = CropRatio.PORTRAIT,
            builtIn = true,
        ),
        ExportProfile(
            id = "builtin_web_webp",
            name = "Web · WebP",
            settings = ExportSettings(
                format = ExportFormat.WEBP,
                quality = 85,
                size = ExportSize.PX_2048,
                stripExif = true,
            ),
            aspect = null,
            builtIn = true,
        ),
    )

    /** Built-in profiles followed by user-saved custom profiles. */
    fun list(context: Context): List<ExportProfile> = BUILT_IN + loadCustom(context)

    fun loadCustom(context: Context): List<ExportProfile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        return decodeList(raw)
    }

    /** Save a new custom export profile and return it. */
    fun saveCustom(
        context: Context,
        name: String,
        settings: ExportSettings,
        aspect: CropRatio? = null,
    ): ExportProfile {
        val cleanName = name.trim().ifBlank { settings.format.label }
        val profile = ExportProfile(
            id = "custom_${System.currentTimeMillis()}",
            name = cleanName,
            settings = settings.copy(quality = settings.quality.coerceIn(70, 100)),
            aspect = aspect,
            builtIn = false,
        )
        save(context, profile)
        return profile
    }

    /** Upsert a custom profile (ignoring built-in IDs) and return the full profile list. */
    fun save(context: Context, profile: ExportProfile): List<ExportProfile> {
        if (profile.builtIn || BUILT_IN.any { it.id == profile.id }) return list(context)
        val clean = profile.copy(
            name = profile.name.trim().ifBlank { profile.settings.format.label },
            settings = profile.settings.copy(quality = profile.settings.quality.coerceIn(70, 100)),
            builtIn = false,
        )
        val next = loadCustom(context).filterNot { it.id == clean.id } + clean
        persistCustom(context, next)
        return BUILT_IN + next
    }

    /** Delete a custom profile by ID (built-in profiles cannot be deleted). */
    fun delete(context: Context, id: String): List<ExportProfile> {
        if (BUILT_IN.any { it.id == id }) return list(context)
        val next = loadCustom(context).filterNot { it.id == id }
        persistCustom(context, next)
        return BUILT_IN + next
    }

    private fun persistCustom(context: Context, profiles: List<ExportProfile>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, encodeList(profiles))
            .apply()
    }

    // ---- pure JSON serialization (JVM-testable) ----

    fun toJson(profile: ExportProfile): JSONObject = JSONObject().apply {
        put("id", profile.id)
        put("name", profile.name)
        put("format", profile.settings.format.name)
        put("quality", profile.settings.quality.coerceIn(70, 100))
        put("size", profile.settings.size.name)
        put("stripExif", profile.settings.stripExif)
        put("aspect", profile.aspect?.name ?: JSONObject.NULL)
        put("builtIn", profile.builtIn)
    }

    fun fromJson(obj: JSONObject): ExportProfile? = runCatching {
        val id = obj.optString("id", "").trim()
        val name = obj.optString("name", "").trim()
        if (id.isEmpty() || name.isEmpty()) return@runCatching null
        val format = runCatching {
            ExportFormat.valueOf(obj.optString("format", ExportFormat.JPEG.name))
        }.getOrDefault(ExportFormat.JPEG)
        val quality = obj.optInt("quality", 95).coerceIn(70, 100)
        val size = runCatching {
            ExportSize.valueOf(obj.optString("size", ExportSize.ORIGINAL.name))
        }.getOrDefault(ExportSize.ORIGINAL)
        val stripExif = obj.optBoolean("stripExif", false)
        val aspect = if (obj.isNull("aspect")) {
            null
        } else {
            val rawAspect = obj.optString("aspect", "").trim()
            if (rawAspect.isEmpty()) null else runCatching { CropRatio.valueOf(rawAspect) }.getOrNull()
        }
        ExportProfile(
            id = id,
            name = name,
            settings = ExportSettings(
                format = format,
                quality = quality,
                size = size,
                stripExif = stripExif,
            ),
            aspect = aspect,
            builtIn = obj.optBoolean("builtIn", false),
        )
    }.getOrNull()

    fun encodeList(profiles: List<ExportProfile>): String = JSONArray().apply {
        profiles.forEach { put(toJson(it)) }
    }.toString()

    fun decodeList(json: String?): List<ExportProfile> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { fromJson(it)?.copy(builtIn = false) }
            }
        }.getOrDefault(emptyList())
    }
}
