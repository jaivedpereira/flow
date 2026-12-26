/**
 * Flow — bitmap pipeline: load, geometry, colour, detail, vignette, grain, export.
 *
 * Order matters:
 *   1. geometry (crop / rotate / straighten)  — changes the frame
 *   2. colour matrix + split tone              — per pixel
 *   3. sharpen / clarity (unsharp mask)         — spatial, needs the new frame
 *   4. vignette                                 — spatial lighting
 *   5. grain                                    — film texture on top
 */

package com.zyon.flow.edit

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/** Per-channel 256-bin RGB + Rec.601 luminance histogram. */
data class RgbHistogram(
    val r: IntArray,
    val g: IntArray,
    val b: IntArray,
    val luma: IntArray,
) {
    val maxLuma: Int get() = luma.maxOrNull()?.coerceAtLeast(1) ?: 1
    val maxRgb: Int get() = maxOf(
        r.maxOrNull() ?: 0,
        g.maxOrNull() ?: 0,
        b.maxOrNull() ?: 0,
    ).coerceAtLeast(1)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RgbHistogram) return false
        return r.contentEquals(other.r) &&
            g.contentEquals(other.g) &&
            b.contentEquals(other.b) &&
            luma.contentEquals(other.luma)
    }

    override fun hashCode(): Int {
        var result = r.contentHashCode()
        result = 31 * result + g.contentHashCode()
        result = 31 * result + b.contentHashCode()
        result = 31 * result + luma.contentHashCode()
        return result
    }
}

object ImageOps {

    suspend fun load(context: Context, uri: Uri, maxDim: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            loadUnsafe(context, uri) { w, h -> fitLongEdge(w, h, maxDim) }
        }.getOrNull()
    }

    /**
     * Decode a photo for center-cropped thumbnails so the **short** edge reaches
     * [minShortEdge] (never upscaling past the source) while keeping the longest
     * edge at or below [maxLongEdge] to bound memory on panoramic images.
     */
    suspend fun loadForCrop(
        context: Context,
        uri: Uri,
        minShortEdge: Int,
        maxLongEdge: Int,
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            loadUnsafe(context, uri) { w, h -> cropTargetSize(w, h, minShortEdge, maxLongEdge) }
        }.getOrNull()
    }

    /** Target dimensions that fit the longest edge within [maxDim] without upscaling. */
    internal fun fitLongEdge(srcW: Int, srcH: Int, maxDim: Int): Pair<Int, Int> {
        if (srcW <= 0 || srcH <= 0 || maxDim <= 0) {
            return srcW.coerceAtLeast(1) to srcH.coerceAtLeast(1)
        }
        val longSide = maxOf(srcW, srcH)
        if (longSide <= maxDim) return srcW to srcH
        val scale = maxDim.toFloat() / longSide
        return (srcW * scale).roundToInt().coerceIn(1, srcW) to
            (srcH * scale).roundToInt().coerceIn(1, srcH)
    }

    /**
     * Target dimensions for `ContentScale.Crop` tiles: aims for the short edge
     * to be at least [minShortEdge], never upscales past `(srcW, srcH)`, and
     * caps the longest edge at [maxLongEdge].
     */
    internal fun cropTargetSize(
        srcW: Int,
        srcH: Int,
        minShortEdge: Int,
        maxLongEdge: Int,
    ): Pair<Int, Int> {
        if (srcW <= 0 || srcH <= 0) {
            return srcW.coerceAtLeast(1) to srcH.coerceAtLeast(1)
        }
        val safeMinShort = minShortEdge.coerceAtLeast(1)
        val safeMaxLong = maxLongEdge.coerceAtLeast(safeMinShort)
        val shortSide = min(srcW, srcH)
        val longSide = maxOf(srcW, srcH)
        val scale = minOf(
            1f,
            safeMinShort.toFloat() / shortSide,
            safeMaxLong.toFloat() / longSide,
        )
        if (scale >= 1f) return srcW to srcH
        return (srcW * scale).roundToInt().coerceIn(1, srcW) to
            (srcH * scale).roundToInt().coerceIn(1, srcH)
    }

    /** Largest power-of-two `inSampleSize` that never under-decodes either target axis. */
    internal fun computeSampleSize(srcW: Int, srcH: Int, targetW: Int, targetH: Int): Int {
        if (srcW <= 0 || srcH <= 0 || targetW <= 0 || targetH <= 0) return 1
        var sample = 1
        var w = srcW
        var h = srcH
        while (w / 2 >= targetW && h / 2 >= targetH) {
            sample *= 2
            w /= 2
            h /= 2
        }
        return sample
    }

    /** Throws on unreadable URIs; callers should use [load] or [loadForCrop]. */
    private fun loadUnsafe(
        context: Context,
        uri: Uri,
        targetSize: (Int, Int) -> Pair<Int, Int>,
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching { loadWithImageDecoder(context, uri, targetSize) }.getOrNull()
            if (decoded != null) return decoded
        }
        return loadWithBitmapFactory(context, uri, targetSize)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun loadWithImageDecoder(
        context: Context,
        uri: Uri,
        targetSize: (Int, Int) -> Pair<Int, Int>,
    ): Bitmap {
        val source = if (uri.scheme == "file" && uri.path != null) {
            ImageDecoder.createSource(File(uri.path!!))
        } else {
            ImageDecoder.createSource(context.contentResolver, uri)
        }
        val decoded = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            // Software allocator is required because the CPU pipeline calls getPixels().
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val w = info.size.width
            val h = info.size.height
            val (tw, th) = targetSize(w, h)
            if (tw < w || th < h) {
                decoder.setTargetSize(tw.coerceAtLeast(1), th.coerceAtLeast(1))
            }
        }
        if (decoded.config == Bitmap.Config.ARGB_8888) return decoded
        val copy = decoded.copy(Bitmap.Config.ARGB_8888, false)
        decoded.recycle()
        return copy
    }

    private fun loadWithBitmapFactory(
        context: Context,
        uri: Uri,
        targetSize: (Int, Int) -> Pair<Int, Int>,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val (targetW, targetH) = targetSize(bounds.outWidth, bounds.outHeight)
        val sample = computeSampleSize(bounds.outWidth, bounds.outHeight, targetW, targetH)

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        val oriented = applyExifOrientation(context, uri, decoded)
        val (exactW, exactH) = targetSize(oriented.width, oriented.height)
        if (oriented.width > exactW || oriented.height > exactH) {
            val scaled = Bitmap.createScaledBitmap(oriented, exactW, exactH, true)
            if (scaled !== oriented) oriented.recycle()
            return scaled
        }
        return oriented
    }

    private fun applyExifOrientation(context: Context, uri: Uri, src: Bitmap): Bitmap {
        val orientation = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return src
        }

        return try {
            val oriented = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
            if (oriented !== src) src.recycle()
            oriented
        } catch (t: Throwable) {
            src
        }
    }

    /**
     * Produce an editor preview frame that stays sharp under tight crops or
     * straighten angles: when [fullSrc] is available and [transform] is non-identity,
     * crop/transform from [fullSrc] first and fit the result to [maxDim] (never upscaling).
     */
    fun cropPreview(
        fullSrc: Bitmap?,
        previewSrc: Bitmap,
        transform: Transform,
        maxDim: Int,
    ): Bitmap {
        if (transform.isIdentity) return previewSrc
        val source = fullSrc ?: previewSrc
        if (source.width <= 0 || source.height <= 0) return previewSrc
        val cropped = Geometry.apply(source, transform)
        val (tw, th) = fitLongEdge(cropped.width, cropped.height, maxDim)
        if (tw >= cropped.width && th >= cropped.height) return cropped
        val scaled = Bitmap.createScaledBitmap(cropped, tw, th, true)
        if (scaled !== cropped && cropped !== source) cropped.recycle()
        return scaled
    }

    /**
     * Read camera & exposure metadata for EXIF frames. Always returns an empty
     * [ExifInfo] safely if the source has no EXIF or cannot be read.
     */
    fun readExif(context: Context, uri: Uri): ExifInfo = runCatching {
        val exif = if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            ExifInterface(uri.path!!)
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream)
            }
        } ?: return ExifInfo()

        val iso = exif.getAttribute("PhotographicSensitivity")
            ?.takeIf { it.isNotBlank() }
            ?: exif.getAttribute("ISOSpeedRatings")
        formatExifInfo(
            make = exif.getAttribute(ExifInterface.TAG_MAKE),
            model = exif.getAttribute(ExifInterface.TAG_MODEL),
            lensModel = exif.getAttribute("LensModel"),
            focalLength = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH),
            focalLength35 = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM),
            fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER),
            exposureTime = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME),
            iso = iso,
            dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
        )
    }.getOrDefault(ExifInfo())

    /** Pure-Kotlin EXIF formatter shared by [readExif] and JVM unit tests. */
    internal fun formatExifInfo(
        make: String? = null,
        model: String? = null,
        lensModel: String? = null,
        focalLength: String? = null,
        focalLength35: String? = null,
        fNumber: String? = null,
        exposureTime: String? = null,
        iso: String? = null,
        dateTimeOriginal: String? = null,
    ): ExifInfo {
        val cleanMake = make?.trim().orEmpty()
        val cleanModel = model?.trim().orEmpty()
        val camera = when {
            cleanMake.isBlank() -> cleanModel
            cleanModel.isBlank() -> cleanMake
            cleanModel.startsWith(cleanMake, ignoreCase = true) -> cleanModel
            else -> "$cleanMake $cleanModel"
        }

        val lens = lensModel?.trim().orEmpty()

        val focalVal = parseExifNumber(focalLength35)?.takeIf { it > 0.0 }
            ?: parseExifNumber(focalLength)?.takeIf { it > 0.0 }
        val focalStr = focalVal?.let { v ->
            val rounded = v.roundToInt()
            if (abs(v - rounded) < 0.05) "${rounded}mm" else String.format(Locale.US, "%.1fmm", v)
        }

        val fVal = parseExifNumber(fNumber)?.takeIf { it > 0.0 }
        val apertureStr = fVal?.let { v ->
            val rounded = v.roundToInt()
            if (abs(v - rounded) < 0.05) "f/$rounded" else String.format(Locale.US, "f/%.1f", v)
        }

        val expVal = parseExifNumber(exposureTime)?.takeIf { it > 0.0 }
        val shutterStr = expVal?.let { t ->
            if (t < 0.5) {
                val denom = (1.0 / t).roundToInt().coerceAtLeast(1)
                "1/${denom}s"
            } else {
                val rounded = t.roundToInt()
                if (abs(t - rounded) < 0.05) "${rounded}s" else String.format(Locale.US, "%.1fs", t)
            }
        }

        val isoInt = iso?.trim()
            ?.split(',', ' ', ';')
            ?.firstOrNull { it.isNotBlank() }
            ?.toIntOrNull()
            ?.takeIf { it > 0 }
        val isoStr = isoInt?.let { "ISO $it" }

        val settings = listOfNotNull(focalStr, apertureStr, shutterStr, isoStr).joinToString(" · ")
        val date = formatExifDate(dateTimeOriginal)

        return ExifInfo(
            camera = camera,
            lens = lens,
            settings = settings,
            date = date,
        )
    }

    internal fun parseExifNumber(raw: String?): Double? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val slash = s.indexOf('/')
        if (slash > 0) {
            val num = s.substring(0, slash).trim().toDoubleOrNull() ?: return null
            val den = s.substring(slash + 1).trim().toDoubleOrNull() ?: return null
            if (den == 0.0) return null
            return num / den
        }
        return s.toDoubleOrNull()
    }

    private fun formatExifDate(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.length < 10) return ""
        val y = s.substring(0, 4)
        val m = s.substring(5, 7)
        val d = s.substring(8, 10)
        if (!y.all { it.isDigit() } || !m.all { it.isDigit() } || !d.all { it.isDigit() }) return ""
        return "$y.$m.$d"
    }

    /**
     * Full pipeline. Returns a new bitmap owned by the caller.
     *
     * The pipeline holds several full-frame buffers at once (unsharp masking
     * alone needs three), so a large source can exhaust the heap. Instead of
     * letting the process die, retry once at half resolution and scale back up.
     */
    fun render(
        src: Bitmap,
        state: EditState,
        lut: Lut? = null,
        mask: MaskData? = null,
        customTypeface: ((String?, Boolean) -> android.graphics.Typeface?)? = null,
        withFinish: Boolean = true,
        /** Resolves a cube key for layer CUBE entries. */
        lutResolver: ((String) -> Lut?)? = null,
        exifInfo: ExifInfo? = null,
        layerMasks: Map<Long, MaskData> = emptyMap(),
        skipGeometry: Boolean = false,
    ): Bitmap = try {
        renderInternal(
            src = src,
            state = state,
            lut = lut,
            mask = mask,
            customTypeface = customTypeface,
            withFinish = withFinish,
            lutResolver = lutResolver,
            exifInfo = exifInfo,
            layerMasks = layerMasks,
            skipGeometry = skipGeometry,
        )
    } catch (oom: OutOfMemoryError) {
        val halfW = (src.width / 2).coerceAtLeast(1)
        val halfH = (src.height / 2).coerceAtLeast(1)
        val half = Bitmap.createScaledBitmap(src, halfW, halfH, true)
        try {
            val small = renderInternal(
                src = half,
                state = state,
                lut = lut,
                mask = mask,
                customTypeface = customTypeface,
                withFinish = withFinish,
                lutResolver = lutResolver,
                exifInfo = exifInfo,
                layerMasks = layerMasks,
                skipGeometry = skipGeometry,
            )
            // Preserve aspect ratio if geometry (rotation/crop) changed dimensions.
            val targetW = (small.width.toLong() * src.width / half.width).toInt().coerceAtLeast(1)
            val targetH = (small.height.toLong() * src.height / half.height).toInt().coerceAtLeast(1)
            val up = Bitmap.createScaledBitmap(small, targetW, targetH, true)
            if (small !== up && small !== half) small.recycle()
            up
        } catch (second: OutOfMemoryError) {
            src
        } finally {
            if (half !== src) half.recycle()
        }
    }

    /** Convenience entry point for the expensive look stages without the finish tail. */
    fun applyLook(
        src: Bitmap,
        state: EditState,
        lut: Lut? = null,
        mask: MaskData? = null,
        customTypeface: ((String?, Boolean) -> android.graphics.Typeface?)? = null,
        lutResolver: ((String) -> Lut?)? = null,
        layerMasks: Map<Long, MaskData> = emptyMap(),
        skipGeometry: Boolean = false,
    ): Bitmap = render(
        src = src,
        state = state,
        lut = lut,
        mask = mask,
        customTypeface = customTypeface,
        withFinish = false,
        lutResolver = lutResolver,
        layerMasks = layerMasks,
        skipGeometry = skipGeometry,
    )

    private fun snapshotLayerMasks(layerMasks: Map<Long, MaskData>): Map<Long, MaskData> {
        if (layerMasks.isEmpty()) return emptyMap()
        val out = HashMap<Long, MaskData>(layerMasks.size)
        for ((id, m) in layerMasks) {
            if (m.hasContent()) out[id] = m.snapshot()
        }
        return out
    }

    private fun renderInternal(
        src: Bitmap,
        state: EditState,
        lut: Lut? = null,
        mask: MaskData? = null,
        customTypeface: ((String?, Boolean) -> android.graphics.Typeface?)? = null,
        withFinish: Boolean = true,
        lutResolver: ((String) -> Lut?)? = null,
        exifInfo: ExifInfo? = null,
        layerMasks: Map<Long, MaskData> = emptyMap(),
        skipGeometry: Boolean = false,
    ): Bitmap {
        if (src.width <= 0 || src.height <= 0) return src
        val preset = state.preset
        val adj = state.adjustments
        val safeMask = if (state.useMask && mask != null && mask.hasContent()) mask.snapshot() else null
        val safeLayerMasks = snapshotLayerMasks(layerMasks)
        val maskAdjustments = safeMask != null && state.maskTarget != MaskTarget.EFFECT
        val maskEffect = safeMask != null && state.maskTarget != MaskTarget.ADJUSTMENTS

        var work = if (skipGeometry) src else Geometry.apply(src, state.transform)

        // Spot removal runs on the corrected frame, before any look is applied, so
        // the patches get graded along with the rest of the photo.
        if (state.spots.isNotEmpty()) {
            val healed = SpotRemoval.apply(work, state.spots)
            if (healed !== work) {
                if (work !== src) work.recycle()
                work = healed
            }
        }

        // Keep an ungraded reference when the mask restricts base colour/tone adjustments.
        val preGrade = if (maskAdjustments) work else null

        // Cube first: it is the base look, manual sliders refine on top of it.
        // Never recycle `src` or `preGrade` here while still referenced.
        if (lut != null && state.lutIntensity > 0.004f) {
            val cubed = Lut.apply(work, lut, state.lutIntensity)
            if (work !== src && work !== preGrade) work.recycle()
            work = cubed
        }

        val matrixValues = buildColorMatrixValues(preset, adj)
        if (!isIdentityColorMatrix(matrixValues)) {
            val coloured = Bitmap.createBitmap(work.width, work.height, Bitmap.Config.ARGB_8888)
            Canvas(coloured).drawBitmap(
                work, 0f, 0f,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(android.graphics.ColorMatrix(matrixValues))
                },
            )
            if (work !== src && work !== preGrade) work.recycle()
            work = coloured
        }

        // Luminance-dependent tone controls + real split tone + 3-way colour grading.
        val toned = applyTone(
            src = work,
            highlights = adj.highlights,
            shadows = adj.shadows,
            vibrance = adj.vibrance,
            hueShift = adj.hueShift,
            whites = adj.whites,
            blacks = adj.blacks,
            dehaze = adj.dehaze,
            splitShadow = state.splitShadow,
            splitHighlight = state.splitHighlight,
            colorGrading = state.colorGrading,
        )
        if (toned !== work) {
            if (work !== src && work !== preGrade) work.recycle()
            work = toned
        }

        // Tone curves run on the toned image, before the artistic effect.
        if (!state.curves.isIdentity) {
            val curved = state.curves.apply(work)
            if (curved !== work) {
                if (work !== src && work !== preGrade) work.recycle()
                work = curved
            }
        }

        // Selective HSL sits between curves and the artistic effect.
        if (!state.hsl.isIdentity) {
            val hued = state.hsl.apply(work)
            if (hued !== work) {
                if (work !== src && work !== preGrade) work.recycle()
                work = hued
            }
        }

        // Noise reduction sits immediately before sharpening: cleaning first is
        // the only order that makes sense, since sharpening amplifies whatever
        // noise is still there.
        if (adj.denoiseColour > 0.005f) {
            val cleaned = denoiseColour(work, adj.denoiseColour)
            if (cleaned !== work) {
                if (work !== src && work !== preGrade) work.recycle()
                work = cleaned
            }
        }
        if (adj.denoiseLuma > 0.005f) {
            val cleaned = denoiseLuma(work, adj.denoiseLuma)
            if (cleaned !== work) {
                if (work !== src && work !== preGrade) work.recycle()
                work = cleaned
            }
        }

        val detail = applyDetail(work, adj.sharpen, adj.texture, adj.clarity, adj.sharpenMask)
        if (detail !== work) {
            if (work !== src && work !== preGrade) work.recycle()
            work = detail
        }

        if (preGrade != null) {
            if (work !== preGrade) {
                val maskedGrade = blendWithMask(preGrade, work, safeMask, 1f)
                if (work !== src && work !== maskedGrade) work.recycle()
                if (preGrade !== src && preGrade !== maskedGrade) preGrade.recycle()
                work = maskedGrade
            }
        }

        if (state.effectId != "none" && state.effectIntensity > 0.004f) {
            val effect = Effects.byId(state.effectId)
            // The effect always renders at full strength; the blend (masked or not)
            // decides how much of it survives.
            val full = effect.apply(work, 1f, state.effectParam)
            val applied = blendWithMask(
                base = work,
                target = full,
                mask = if (maskEffect) safeMask else null,
                amount = state.effectIntensity,
            )
            if (applied !== work) {
                if (work !== src) work.recycle()
                work = applied
            }
            if (full !== work && full !== applied && full !== src) full.recycle()
        }

        // ---- user layers, bottom of the stack first.
        // Layers up to and including the highest adjustment layer composite in
        // exact stack order here, so a caption below an effect or cube layer really
        // gets graded with the photo. Content layers strictly above all adjustment
        // layers defer to the cheap finish tail so dragging them stays real-time.
        val lastAdjIndex = state.layers.indexOfLast { it.content.isAdjustment && it.isRenderable }
        if (lastAdjIndex >= 0) {
            for (idx in 0..lastAdjIndex) {
                val layer = state.layers[idx]
                if (!layer.isRenderable) continue
                work = applySingleLayer(
                    work = work,
                    protectedSrc = src,
                    layer = layer,
                    customTypeface = customTypeface,
                    lutResolver = lutResolver,
                    layerMask = safeLayerMasks[layer.id],
                )
            }
        }

        if (!withFinish) return work

        return applyFinishTail(
            initial = work,
            protectedSrc = src,
            state = state,
            customTypeface = customTypeface,
            startLayerIndex = lastAdjIndex + 1,
            exifInfo = exifInfo,
            layerMasks = safeLayerMasks,
        )
    }

    /**
     * Runs only the cheap tail of the pipeline (vignette, grain, top content
     * layers, base overlays, border/EXIF frame) on a frame that already went
     * through the expensive stages.
     */
    fun applyFinish(
        src: Bitmap,
        state: EditState,
        customTypeface: ((String?, Boolean) -> android.graphics.Typeface?)? = null,
        exifInfo: ExifInfo? = null,
        layerMasks: Map<Long, MaskData> = emptyMap(),
    ): Bitmap {
        if (src.width <= 0 || src.height <= 0) return src
        val lastAdjIndex = state.layers.indexOfLast { it.content.isAdjustment && it.isRenderable }
        return applyFinishTail(
            initial = src,
            protectedSrc = src,
            state = state,
            customTypeface = customTypeface,
            startLayerIndex = lastAdjIndex + 1,
            exifInfo = exifInfo,
            layerMasks = snapshotLayerMasks(layerMasks),
        )
    }

    private fun resolveLutBadgeName(state: EditState): String? {
        state.customLutName?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
        state.lutKey?.trim()?.takeIf { it.isNotBlank() }?.let { return it.uppercase(Locale.US) }
        state.layers.firstOrNull { it.content == LayerContent.CUBE && it.isRenderable }?.let { layer ->
            (layer.lutName ?: layer.lutKey)?.trim()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        if (state.presetId != "original") return state.preset.name
        return null
    }

    private fun applyFinishTail(
        initial: Bitmap,
        protectedSrc: Bitmap,
        state: EditState,
        customTypeface: ((String?, Boolean) -> android.graphics.Typeface?)?,
        startLayerIndex: Int,
        exifInfo: ExifInfo? = null,
        layerMasks: Map<Long, MaskData> = emptyMap(),
    ): Bitmap {
        val preset = state.preset
        val adj = state.adjustments
        var work = initial
        val vignette = effectiveVignette(preset, adj)
        val grain = effectiveGrain(preset, adj)

        if (vignette > 0.001f) {
            if (!work.isMutable || work === protectedSrc) {
                val copy = work.copy(Bitmap.Config.ARGB_8888, true)
                if (copy != null) {
                    if (work !== protectedSrc) work.recycle()
                    work = copy
                }
            }
            if (work.isMutable) {
                drawVignette(work, vignette)
            }
        }

        if (grain > 0.001f) {
            val grained = applyGrain(
                src = work,
                amount = grain,
                grainSize = adj.grainSize,
                grainRoughness = adj.grainRoughness,
                grainColor = adj.grainColor,
                grainShadows = adj.grainShadows,
            )
            if (grained !== work) {
                if (work !== protectedSrc) work.recycle()
                work = grained
            }
        }

        // Base overlays first, then content layers above the last adjustment layer,
        // respecting each layer's blend mode, opacity and per-layer mask.
        if (!state.overlays.isEmpty) {
            val baseOv = state.overlays.apply(work, customTypeface)
            if (baseOv !== work) {
                if (work !== protectedSrc) work.recycle()
                work = baseOv
            }
        }
        if (startLayerIndex in state.layers.indices) {
            for (idx in startLayerIndex until state.layers.size) {
                val layer = state.layers[idx]
                if (!layer.isRenderable || layer.content.isAdjustment) continue
                work = applySingleLayer(
                    work = work,
                    protectedSrc = protectedSrc,
                    layer = layer,
                    customTypeface = customTypeface,
                    lutResolver = null,
                    layerMask = layerMasks[layer.id],
                )
            }
        }

        if (!state.border.isNone) {
            val lutBadge = if (state.border.showLutName) resolveLutBadgeName(state) else null
            val framed = state.border.apply(work, exifInfo = exifInfo, lutName = lutBadge)
            if (framed !== work) {
                if (work !== protectedSrc) work.recycle()
                work = framed
            }
        }

        return work
    }

    /** Apply a single renderable layer (adjustment or content) with its blend mode, opacity and optional mask. */
    private fun applySingleLayer(
        work: Bitmap,
        protectedSrc: Bitmap,
        layer: PhotoLayer,
        customTypeface: ((String?, Boolean) -> android.graphics.Typeface?)?,
        lutResolver: ((String) -> Lut?)?,
        layerMask: MaskData? = null,
    ): Bitmap {
        val op = layer.opacity.coerceIn(0f, 1f)
        if (op <= 0.004f) return work
        val isBase = work === protectedSrc

        return when (layer.content) {
            LayerContent.CUBE -> {
                val cube = layer.lutKey?.let { lutResolver?.invoke(it) } ?: return work
                if (layer.blendMode.isNormal && layerMask == null) {
                    val cubed = Lut.apply(work, cube, layer.strength)
                    if (!isBase && cubed !== work) work.recycle()
                    cubed
                } else {
                    val full = Lut.apply(work, cube, 1f)
                    val mixed = blendWithMask(work, full, layerMask, layer.strength, layer.blendMode)
                    if (full !== mixed && full !== work && full !== protectedSrc) full.recycle()
                    if (!isBase && mixed !== work) work.recycle()
                    mixed
                }
            }

            LayerContent.COLOUR -> {
                val graded = applyColourLayer(work, layer.adjustments, op, layer.blendMode, layerMask)
                if (!isBase && graded !== work) work.recycle()
                graded
            }

            LayerContent.EFFECT -> {
                val effect = Effects.byId(layer.effectId)
                val full = effect.apply(work, 1f, layer.effectParam)
                val applied = blendWithMask(work, full, layerMask, layer.strength, layer.blendMode)
                if (full !== applied && full !== work && full !== protectedSrc) full.recycle()
                if (!isBase && applied !== work) work.recycle()
                applied
            }

            LayerContent.TEXT -> {
                val t = layer.text ?: return work
                if (t.isBlank()) return work
                if (layer.blendMode.isNormal && layerMask == null) {
                    val scaled = if (op < 0.999f) t.copy(opacity = t.opacity * op) else t
                    val drawn = Overlays(texts = listOf(scaled)).apply(work, customTypeface)
                    if (!isBase && drawn !== work) work.recycle()
                    drawn
                } else {
                    val ov = Overlays(texts = listOf(t)).renderTransparent(work.width, work.height, customTypeface)
                    val mixed = blendAlphaOverlay(work, ov, layer.blendMode, op, layerMask)
                    ov.recycle()
                    if (!isBase && mixed !== work) work.recycle()
                    mixed
                }
            }

            LayerContent.STICKER -> {
                val s = layer.sticker ?: return work
                if (!s.visible) return work
                if (layer.blendMode.isNormal && layerMask == null) {
                    val scaled = if (op < 0.999f) s.copy(opacity = s.opacity * op) else s
                    val drawn = Overlays(stickers = listOf(scaled)).apply(work, customTypeface)
                    if (!isBase && drawn !== work) work.recycle()
                    drawn
                } else {
                    val ov = Overlays(stickers = listOf(s)).renderTransparent(work.width, work.height, customTypeface)
                    val mixed = blendAlphaOverlay(work, ov, layer.blendMode, op, layerMask)
                    ov.recycle()
                    if (!isBase && mixed !== work) work.recycle()
                    mixed
                }
            }

            LayerContent.EMPTY -> work
        }
    }

    private fun drawVignette(target: Bitmap, vignette: Float) {
        val radius = (target.width.coerceAtLeast(target.height) * 0.78f).coerceAtLeast(1f)
        val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                target.width / 2f, target.height / 2f, radius,
                intArrayOf(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.argb((vignette.coerceIn(0f, 1f) * 210).toInt(), 0, 0, 0),
                ),
                floatArrayOf(0.45f, 0.72f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        Canvas(target).drawRect(0f, 0f, target.width.toFloat(), target.height.toFloat(), shade)
    }

    // ---- detail ----------------------------------------------------------

    /** Above this many pixels, sharpening runs on a downscaled copy. */
    private const val MAX_DETAIL_PIXELS = 2_000_000L

    /**
     * Apply a manual grade as a layer: matrix, tone, detail, vignette and grain,
     * blended over [src] using [blendMode], [opacity] and optional [layerMask].
     */
    private fun applyColourLayer(
        src: Bitmap,
        adj: Adjustments,
        opacity: Float,
        blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
        layerMask: MaskData? = null,
    ): Bitmap {
        if (!adj.hasAnyChange() || opacity <= 0.004f) return src
        var work = src
        val matrixValues = buildColorMatrixValues(Preset("layer", "Layer"), adj)
        if (!isIdentityColorMatrix(matrixValues)) {
            val graded = Bitmap.createBitmap(work.width, work.height, Bitmap.Config.ARGB_8888)
            Canvas(graded).drawBitmap(
                work, 0f, 0f,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(android.graphics.ColorMatrix(matrixValues))
                },
            )
            work = graded
        }
        val toned = applyTone(work, adj.highlights, adj.shadows, adj.vibrance, adj.hueShift, adj.whites, adj.blacks, adj.dehaze)
        if (toned !== work) {
            if (work !== src) work.recycle()
            work = toned
        }
        val detail = applyDetail(work, adj.sharpen, adj.texture, adj.clarity, adj.sharpenMask)
        if (detail !== work) {
            if (work !== src) work.recycle()
            work = detail
        }
        val vig = (adj.vignette * 0.8f).coerceIn(0f, 1f)
        if (vig > 0.001f) {
            if (!work.isMutable || work === src) {
                val copy = work.copy(Bitmap.Config.ARGB_8888, true)
                if (copy != null) {
                    if (work !== src) work.recycle()
                    work = copy
                }
            }
            if (work.isMutable) drawVignette(work, vig)
        }
        val gr = (adj.grain * 0.8f).coerceIn(0f, 1f)
        if (gr > 0.001f) {
            val grained = applyGrain(
                src = work,
                amount = gr,
                grainSize = adj.grainSize,
                grainRoughness = adj.grainRoughness,
                grainColor = adj.grainColor,
                grainShadows = adj.grainShadows,
            )
            if (grained !== work) {
                if (work !== src) work.recycle()
                work = grained
            }
        }
        if (work === src) return src
        return if (layerMask == null && blendMode.isNormal && opacity >= 0.999f) work else {
            val mixed = blendWithMask(src, work, layerMask, opacity, blendMode)
            if (mixed !== work) work.recycle()
            mixed
        }
    }

    private fun applyDetail(
        src: Bitmap,
        sharpen: Float,
        texture: Float,
        clarity: Float,
        sharpenMask: Float = 0f,
    ): Bitmap {
        if (src.width <= 0 || src.height <= 0) return src
        if (sharpen < 0.005f && kotlin.math.abs(texture) < 0.005f && kotlin.math.abs(clarity) < 0.005f) return src
        // Unsharp masking needs pixels + result + blur scratch: three full-frame
        // IntArrays. Past ~2 MP that costs more than the effect is worth, so run
        // it on a downscaled copy and scale the result back up.
        val totalPixels = src.width.toLong() * src.height.toLong()
        if (totalPixels > MAX_DETAIL_PIXELS) {
            val scale = kotlin.math.sqrt(MAX_DETAIL_PIXELS.toDouble() / totalPixels).toFloat()
            val small = Bitmap.createScaledBitmap(
                src,
                (src.width * scale).toInt().coerceAtLeast(1),
                (src.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            val blurred = applyDetail(small, sharpen, texture, clarity, sharpenMask)
            val back = Bitmap.createScaledBitmap(blurred, src.width, src.height, true)
            if (blurred !== small) blurred.recycle()
            if (small !== src) small.recycle()
            return back
        }

        // Accumulate each band's high-pass delta additively onto [result] from the
        // clean [pixels] base so sharpen, texture, and clarity compose cleanly
        // without overwriting each other or amplifying each other's ringing.
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        val result = pixels.copyOf()

        if (sharpen >= 0.005f) {
            val soft = boxBlur(pixels, w, h, 1)
            if (sharpenMask >= 0.005f) {
                accumulateUnsharpMasked(result, pixels, soft, w, h, sharpen * 1.15f, sharpenMask)
            } else {
                accumulateUnsharp(result, pixels, soft, w * h, sharpen * 1.15f)
            }
        }
        if (kotlin.math.abs(texture) >= 0.005f) {
            // 2-pass blur produces a clean Gaussian-like tent kernel for medium detail
            // (skin, foliage, fabric) without blocky box ringing.
            val softMid = smoothBlur(pixels, w, h, 2)
            accumulateUnsharp(result, pixels, softMid, w * h, texture * 0.58f)
        }
        if (kotlin.math.abs(clarity) >= 0.005f) {
            // Scale-proportional wide smooth blur so clarity reads identically on
            // preview and full export with midtone weighting and soft-clamped deltas.
            val clarityRadius = (minOf(w, h) * 0.0085f).roundToInt().coerceIn(4, 14)
            val softWide = smoothBlur(pixels, w, h, clarityRadius)
            accumulateClarity(result, pixels, softWide, w * h, clarity * 0.90f)
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(result, 0, w, 0, 0, w, h)
        return out
    }

    /**
     * Additive unsharp pass attenuated where the neighbourhood is flat.
     *
     * Smooth areas are exactly where sharpening turns noise into visible grain, so
     * the gain is scaled by the local range: strong edges keep full amount, quiet
     * patches get very little.
     */
    private fun accumulateUnsharpMasked(
        out: IntArray,
        base: IntArray,
        soft: IntArray,
        w: Int,
        h: Int,
        amount: Float,
        maskStrength: Float,
    ) {
        val m = maskStrength.coerceIn(0f, 1f)
        for (y in 0 until h) {
            val ym1 = (y - 1).coerceAtLeast(0)
            val yp1 = (y + 1).coerceAtMost(h - 1)
            val row = y * w
            val rowUp = ym1 * w
            val rowDn = yp1 * w
            for (x in 0 until w) {
                val i = row + x
                val c = base[i]
                val l0 = ((c shr 16) and 0xFF) * 0.299f +
                    ((c shr 8) and 0xFF) * 0.587f + (c and 0xFF) * 0.114f
                var lo = l0
                var hi = l0

                val xm1 = (x - 1).coerceAtLeast(0)
                val xp1 = (x + 1).coerceAtMost(w - 1)
                val q0 = base[row + xm1]
                val q1 = base[row + xp1]
                val q2 = base[rowUp + x]
                val q3 = base[rowDn + x]

                val l1 = ((q0 shr 16) and 0xFF) * 0.299f + ((q0 shr 8) and 0xFF) * 0.587f + (q0 and 0xFF) * 0.114f
                if (l1 < lo) lo = l1 else if (l1 > hi) hi = l1
                val l2 = ((q1 shr 16) and 0xFF) * 0.299f + ((q1 shr 8) and 0xFF) * 0.587f + (q1 and 0xFF) * 0.114f
                if (l2 < lo) lo = l2 else if (l2 > hi) hi = l2
                val l3 = ((q2 shr 16) and 0xFF) * 0.299f + ((q2 shr 8) and 0xFF) * 0.587f + (q2 and 0xFF) * 0.114f
                if (l3 < lo) lo = l3 else if (l3 > hi) hi = l3
                val l4 = ((q3 shr 16) and 0xFF) * 0.299f + ((q3 shr 8) and 0xFF) * 0.587f + (q3 and 0xFF) * 0.114f
                if (l4 < lo) lo = l4 else if (l4 > hi) hi = l4

                val range = hi - lo
                // 0 at a flat patch, 1 once the edge is strong
                val edge = (range / 26f).coerceIn(0f, 1f)
                val gate = 1f - m * (1f - edge)

                val cur = out[i]
                val s = soft[i]
                val a = amount * gate
                val br = (c shr 16) and 0xFF
                val bg = (c shr 8) and 0xFF
                val bb = c and 0xFF
                val sr = (s shr 16) and 0xFF
                val sg = (s shr 8) and 0xFF
                val sb = s and 0xFF
                val nr = (((cur shr 16) and 0xFF) + (br - sr) * a).roundToInt().coerceIn(0, 255)
                val ng = (((cur shr 8) and 0xFF) + (bg - sg) * a).roundToInt().coerceIn(0, 255)
                val nb = ((cur and 0xFF) + (bb - sb) * a).roundToInt().coerceIn(0, 255)
                out[i] = (cur and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }

    /** Additive unsharp pass: out += amount * (base - soft), per channel. */
    private fun accumulateUnsharp(out: IntArray, base: IntArray, soft: IntArray, n: Int, amount: Float) {
        var i = 0
        while (i < n) {
            val cur = out[i]
            val b = base[i]
            val s = soft[i]
            val ar = (b shr 16) and 0xFF
            val ag = (b shr 8) and 0xFF
            val ab = b and 0xFF
            val sr = (s shr 16) and 0xFF
            val sg = (s shr 8) and 0xFF
            val sb = s and 0xFF
            val r = (((cur shr 16) and 0xFF) + (ar - sr) * amount).roundToInt().coerceIn(0, 255)
            val g = (((cur shr 8) and 0xFF) + (ag - sg) * amount).roundToInt().coerceIn(0, 255)
            val bl = ((cur and 0xFF) + (ab - sb) * amount).roundToInt().coerceIn(0, 255)
            out[i] = (cur and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
            i++
        }
    }

    /**
     * Halo-controlled midtone clarity: weights local contrast highest in midtones
     * and soft-limits extreme high-pass spikes so bright skies against dark
     * silhouettes stay clean without glowing halos.
     */
    private fun accumulateClarity(out: IntArray, base: IntArray, soft: IntArray, n: Int, amount: Float) {
        val inv255 = 1f / 255f
        val maxSpike = 42f
        var i = 0
        while (i < n) {
            val cur = out[i]
            val b = base[i]
            val s = soft[i]
            val br = (b shr 16) and 0xFF
            val bg = (b shr 8) and 0xFF
            val bb = b and 0xFF
            val sr = (s shr 16) and 0xFF
            val sg = (s shr 8) and 0xFF
            val sb = s and 0xFF

            val l = (br * 0.299f + bg * 0.587f + bb * 0.114f) * inv255
            // Midtone bell: peaks at 1.0 in midtones, eases down to 0.30 at pure black/white.
            val midWeight = 0.30f + 0.70f * (4f * l * (1f - l))
            val gain = amount * midWeight

            // Soft-limit per-channel high-pass delta: d / (1 + |d| / maxSpike)
            val drRaw = (br - sr).toFloat()
            val dgRaw = (bg - sg).toFloat()
            val dbRaw = (bb - sb).toFloat()
            val dr = drRaw / (1f + kotlin.math.abs(drRaw) / maxSpike)
            val dg = dgRaw / (1f + kotlin.math.abs(dgRaw) / maxSpike)
            val db = dbRaw / (1f + kotlin.math.abs(dbRaw) / maxSpike)

            val r = (((cur shr 16) and 0xFF) + dr * gain).roundToInt().coerceIn(0, 255)
            val g = (((cur shr 8) and 0xFF) + dg * gain).roundToInt().coerceIn(0, 255)
            val bl = ((cur and 0xFF) + db * gain).roundToInt().coerceIn(0, 255)
            out[i] = (cur and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
            i++
        }
    }

    /** Multi-pixel grain cluster scale in pixels (`1.0..3.0px`). */
    internal fun grainClusterScale(grainSize: Float): Float =
        1f + grainSize.coerceIn(0f, 1f) * 2f

    /**
     * Tonal weighting for analog film grain: at `grainShadows = 0` grain is
     * uniform across tones; as `grainShadows -> 1` highlights stay clean while
     * shadows and midtones keep full film texture.
     */
    internal fun grainShadowWeight(luma01: Float, grainShadows: Float): Float {
        val l = luma01.coerceIn(0f, 1f)
        val s = grainShadows.coerceIn(0f, 1f)
        val shadowProfile = (1f - l * l * 0.85f).coerceIn(0.15f, 1f)
        return (1f - s) + s * shadowProfile
    }

    /**
     * Pure-Kotlin advanced analog film grain pass operating in-place on ARGB pixels.
     *
     * - [grainSize] (`0..1`): multi-pixel grain cluster scale (`1..3px`) via 2D bilinear sampling.
     * - [grainRoughness] (`0..1`): blends smooth Gaussian-like grain vs clumped high-variance texture.
     * - [grainColor] (`0..1`): blends monochrome silver-halide (`0`) vs per-channel RGB chroma noise (`1`).
     * - [grainShadows] (`0..1`): weights grain toward shadows/midtones with cleaner highlights.
     */
    internal fun applyGrainToPixels(
        px: IntArray,
        w: Int,
        h: Int,
        amount: Float,
        grainSize: Float = 0.5f,
        grainRoughness: Float = 0.5f,
        grainColor: Float = 0f,
        grainShadows: Float = 0.5f,
    ) {
        val amt = amount.coerceIn(0f, 1f)
        if (amt <= 0.001f || w <= 0 || h <= 0) return

        val tile = grainTile()
        val scale = grainClusterScale(grainSize)
        val invScale = 1f / scale
        val rough = grainRoughness.coerceIn(0f, 1f)
        val invRough = 1f - rough
        val colorAmt = grainColor.coerceIn(0f, 1f)
        val shadowsAmt = grainShadows.coerceIn(0f, 1f)
        val baseSwing = 54f * amt
        val inv255 = 1f / 255f
        val useBilinear = scale > 1.02f

        for (y in 0 until h) {
            val row = y * w
            val sy = y * invScale
            val y0 = floor(sy).toInt() and 255
            val y1 = (y0 + 1) and 255
            val fy = sy - floor(sy)
            val ty0 = y0 shl 8
            val ty1 = y1 shl 8
            val fineTy = ((y * 131) and 255) shl 8
            val fineXOff = (y * 37) and 255

            for (x in 0 until w) {
                val i = row + x
                val p = px[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF

                val nLuma: Float
                val nClump: Float
                val nCr: Float
                val nCb: Float

                if (!useBilinear) {
                    val idx = fineTy + ((x + fineXOff) and 255)
                    nLuma = tile.luma[idx]
                    nClump = tile.clump[idx]
                    nCr = tile.chromaR[idx]
                    nCb = tile.chromaB[idx]
                } else {
                    val sx = x * invScale
                    val x0 = floor(sx).toInt() and 255
                    val x1 = (x0 + 1) and 255
                    val fx = sx - floor(sx)
                    val i00 = ty0 + x0
                    val i10 = ty0 + x1
                    val i01 = ty1 + x0
                    val i11 = ty1 + x1
                    val w00 = (1f - fx) * (1f - fy)
                    val w10 = fx * (1f - fy)
                    val w01 = (1f - fx) * fy
                    val w11 = fx * fy
                    nLuma = tile.luma[i00] * w00 + tile.luma[i10] * w10 + tile.luma[i01] * w01 + tile.luma[i11] * w11
                    nClump = tile.clump[i00] * w00 + tile.clump[i10] * w10 + tile.clump[i01] * w01 + tile.clump[i11] * w11
                    nCr = tile.chromaR[i00] * w00 + tile.chromaR[i10] * w10 + tile.chromaR[i01] * w01 + tile.chromaR[i11] * w11
                    nCb = tile.chromaB[i00] * w00 + tile.chromaB[i10] * w10 + tile.chromaB[i01] * w01 + tile.chromaB[i11] * w11
                }

                // Smooth Gaussian-like vs clumped high-variance silver halide.
                val smoothSample = nLuma * 0.72f
                val clumpedSample = (nLuma * 0.90f + nClump * 0.95f) * (1f + 0.45f * abs(nClump))
                val lumaSample = smoothSample * invRough + clumpedSample * rough

                val luma01 = (r * 0.299f + g * 0.587f + b * 0.114f) * inv255
                val amp = baseSwing * grainShadowWeight(luma01, shadowsAmt)
                val lumaDelta = lumaSample * amp

                val nr: Int
                val ng: Int
                val nb: Int
                if (colorAmt <= 0.001f) {
                    val d = lumaDelta.roundToInt()
                    nr = (r + d).coerceIn(0, 255)
                    ng = (g + d).coerceIn(0, 255)
                    nb = (b + d).coerceIn(0, 255)
                } else {
                    val cAmp = amp * colorAmt * 0.72f
                    val cr = nCr * cAmp
                    val cb = nCb * cAmp
                    val cg = -(cr + cb) * 0.5f
                    nr = (r + (lumaDelta + cr).roundToInt()).coerceIn(0, 255)
                    ng = (g + (lumaDelta + cg).roundToInt()).coerceIn(0, 255)
                    nb = (b + (lumaDelta + cb).roundToInt()).coerceIn(0, 255)
                }
                px[i] = (p and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
            }
        }
    }

    /**
     * Analog film grain bitmap wrapper around [applyGrainToPixels].
     */
    private fun applyGrain(
        src: Bitmap,
        amount: Float,
        grainSize: Float = 0.5f,
        grainRoughness: Float = 0.5f,
        grainColor: Float = 0f,
        grainShadows: Float = 0.5f,
    ): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return src
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        applyGrainToPixels(px, w, h, amount, grainSize, grainRoughness, grainColor, grainShadows)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** Two-pass separable box blur shared with [Effects] (reuses scratch buffer). */
    private fun smoothBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray =
        Effects.blur2Pass(src, w, h, r)

    /** Separable box blur, horizontal + vertical pass. */
    private fun boxBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray =
        Effects.blur(src, w, h, r)

    // ---- grain tile ------------------------------------------------------

    private class GrainTile(
        val luma: FloatArray,
        val clump: FloatArray,
        val chromaR: FloatArray,
        val chromaB: FloatArray,
    )

    @Volatile
    private var grainTileCache: GrainTile? = null

    private fun grainTile(): GrainTile {
        grainTileCache?.let { return it }
        return synchronized(this) {
            grainTileCache?.let { return@synchronized it }
            val size = 256
            val n = size * size
            val rnd = Random(1337)
            val luma = FloatArray(n)
            val rawClump = FloatArray(n)
            val chromaR = FloatArray(n)
            val chromaB = FloatArray(n)

            fun gaussianApprox(): Float =
                ((rnd.nextFloat() + rnd.nextFloat() + rnd.nextFloat()) / 1.5f) - 1f

            for (i in 0 until n) {
                luma[i] = gaussianApprox()
                rawClump[i] = gaussianApprox()
                chromaR[i] = gaussianApprox()
                chromaB[i] = gaussianApprox()
            }

            // Seamless 3x3 wrap blur on rawClump creates organic silver-halide grain clumps.
            val clump = FloatArray(n)
            for (y in 0 until size) {
                val ym = ((y - 1) and 255) shl 8
                val y0 = y shl 8
                val yp = ((y + 1) and 255) shl 8
                for (x in 0 until size) {
                    val xm = (x - 1) and 255
                    val xp = (x + 1) and 255
                    val sum = rawClump[ym + xm] + rawClump[ym + x] + rawClump[ym + xp] +
                        rawClump[y0 + xm] + rawClump[y0 + x] * 2f + rawClump[y0 + xp] +
                        rawClump[yp + xm] + rawClump[yp + x] + rawClump[yp + xp]
                    // Normalize so blurred clump retains ~unit peak amplitude.
                    clump[y0 + x] = (sum * 0.22f).coerceIn(-1.2f, 1.2f)
                }
            }

            GrainTile(luma = luma, clump = clump, chromaR = chromaR, chromaB = chromaB)
                .also { grainTileCache = it }
        }
    }

    // ---- export ----------------------------------------------------------

    /**
     * Safe camera EXIF tags preserved on JPEG export when `stripExif == false`.
     * Deliberately excludes `Orientation` (pixels are already upright) and all GPS tags.
     */
    internal val SAFE_EXIF_TAGS: List<String> = listOf(
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        "LensModel",
        ExifInterface.TAG_FOCAL_LENGTH,
        ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
        ExifInterface.TAG_F_NUMBER,
        ExifInterface.TAG_EXPOSURE_TIME,
        "PhotographicSensitivity",
        "ISOSpeedRatings",
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_WHITE_BALANCE,
    )

    private fun readSafeExifTags(context: Context, sourceUri: Uri): Map<String, String> = runCatching {
        val srcExif = if (sourceUri.scheme == "file" && !sourceUri.path.isNullOrBlank()) {
            ExifInterface(sourceUri.path!!)
        } else {
            context.contentResolver.openInputStream(sourceUri)?.use { ExifInterface(it) }
        } ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (tag in SAFE_EXIF_TAGS) {
            val value = srcExif.getAttribute(tag)
            if (!value.isNullOrBlank()) out[tag] = value
        }
        out
    }.getOrDefault(emptyMap())

    suspend fun export(
        context: Context,
        bitmap: Bitmap,
        settings: ExportSettings = ExportSettings(),
        sourceUri: Uri? = null,
        stripExif: Boolean = settings.stripExif,
    ): Boolean = exportUri(context, bitmap, settings, sourceUri, stripExif) != null

    /** Same as [export] but returns the saved uri, for share intents. */
    suspend fun exportUri(
        context: Context,
        bitmap: Bitmap,
        settings: ExportSettings = ExportSettings(),
        sourceUri: Uri? = null,
        stripExif: Boolean = settings.stripExif,
    ): Uri? = withContext(Dispatchers.IO) {
        val fitted = settings.fit(bitmap)
        val name = "Flow_${System.currentTimeMillis()}.${settings.format.ext}"
        val safeTags = if (!stripExif && sourceUri != null && settings.format == ExportFormat.JPEG) {
            readSafeExifTags(context, sourceUri)
        } else {
            emptyMap()
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, settings.format.mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Flow")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext null
                try {
                    val ok = resolver.openOutputStream(uri)?.use { stream ->
                        fitted.compress(settings.format.compressFormat, settings.quality, stream)
                    } ?: false
                    if (!ok) {
                        runCatching { resolver.delete(uri, null, null) }
                        return@withContext null
                    }
                    if (safeTags.isNotEmpty()) {
                        runCatching {
                            resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                                val dstExif = ExifInterface(pfd.fileDescriptor)
                                safeTags.forEach { (tag, value) -> dstExif.setAttribute(tag, value) }
                                dstExif.saveAttributes()
                            }
                        }
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri
                } catch (t: Throwable) {
                    runCatching { resolver.delete(uri, null, null) }
                    null
                }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "Flow",
                )
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, name)
                FileOutputStream(file).use { stream ->
                    fitted.compress(settings.format.compressFormat, settings.quality, stream)
                }
                if (safeTags.isNotEmpty()) {
                    runCatching {
                        val dstExif = ExifInterface(file.absolutePath)
                        safeTags.forEach { (tag, value) -> dstExif.setAttribute(tag, value) }
                        dstExif.saveAttributes()
                    }
                }
                @Suppress("DEPRECATION")
                Uri.fromFile(file)
            }
        } catch (t: Throwable) {
            null
        } finally {
            if (fitted !== bitmap) fitted.recycle()
        }
    }

    fun sampleForHistogram(src: Bitmap, maxDim: Int = 320): Bitmap {
        if (src.width <= 0 || src.height <= 0 || maxDim <= 0) return src
        val scale = min(maxDim.toFloat() / src.width, maxDim.toFloat() / src.height)
        if (scale >= 1f) return src
        return Bitmap.createScaledBitmap(
            src,
            (src.width * scale).toInt().coerceAtLeast(1),
            (src.height * scale).toInt().coerceAtLeast(1),
            true,
        )
    }

    /** Fast single-pass 256-bin R, G, B and Rec.601 luminance histogram from ARGB pixels. */
    fun rgbHistogramOf(pixels: IntArray): RgbHistogram {
        val rBins = IntArray(256)
        val gBins = IntArray(256)
        val bBins = IntArray(256)
        val lBins = IntArray(256)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            rBins[r]++
            gBins[g]++
            bBins[b]++
            val l = (r * 77 + g * 150 + b * 29) shr 8
            lBins[l]++
        }
        return RgbHistogram(r = rBins, g = gBins, b = bBins, luma = lBins)
    }

    /** Convenience overload that downsamples [src] safely and recycles the sample bitmap. */
    fun rgbHistogramOf(src: Bitmap, maxDim: Int = 320): RgbHistogram {
        if (src.width <= 0 || src.height <= 0) {
            return RgbHistogram(IntArray(256), IntArray(256), IntArray(256), IntArray(256))
        }
        val sample = sampleForHistogram(src, maxDim)
        val px = IntArray(sample.width * sample.height)
        try {
            sample.getPixels(px, 0, sample.width, 0, 0, sample.width, sample.height)
        } finally {
            if (sample !== src) sample.recycle()
        }
        return rgbHistogramOf(px)
    }

    /**
     * Square preview tile for the filter/effect carousel: center-crops the photo
     * and scales its short edge to [size] (never upscaling past the source) before
     * applying [lut].
     */
    fun filterThumb(base: Bitmap, lut: Lut?, intensity: Float = 1f, size: Int = 192): Bitmap {
        if (base.width <= 0 || base.height <= 0) return base
        val shortSide = min(base.width, base.height)
        val outSide = min(shortSide, size.coerceAtLeast(1))
        val left = (base.width - shortSide) / 2
        val top = (base.height - shortSide) / 2
        val sq = Bitmap.createBitmap(outSide, outSide, Bitmap.Config.ARGB_8888)
        Canvas(sq).drawBitmap(
            base,
            android.graphics.Rect(left, top, left + shortSide, top + shortSide),
            android.graphics.Rect(0, 0, outSide, outSide),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
        )
        if (lut == null) return sq
        val out = Lut.apply(sq, lut, intensity)
        if (out !== sq) sq.recycle()
        return out
    }
    /**
     * Highlights / shadows / vibrance / hue shift.
     * These need per-pixel luminance so they cannot be folded into a matrix.
     */

    /**
     * Dark channel prior dehaze.
     *
     * Haze puts a near-constant veil between the camera and the subject. In a
     * clean photo almost every patch has at least one very dark channel; in a
     * hazy one the minimum channel is lifted. Measuring that lift gives the veil
     * and where it is thickest, which is then subtracted out.
     *
     * I = J * t + A * (1 - t)   ->   J = (I - A) / t + A
     */
    private fun dehaze(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return src
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        // Compute the dark channel and its 99.9th-percentile atmospheric light in
        // O(N) time with a 256-bin histogram (zero large sort buffers).
        val darkHist = IntArray(256)
        var sumDark = 0L
        for (i in px.indices) {
            val p = px[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val m = minOf(r, minOf(g, b))
            darkHist[m]++
            sumDark += m
        }
        val n = px.size.coerceAtLeast(1)
        val meanDark = (sumDark.toFloat() / n) / 255f

        val targetIdx = (n * 0.999f).toInt().coerceIn(1, n)
        var acc = 0
        var atmBin = 255
        for (bin in 0..255) {
            acc += darkHist[bin]
            if (acc >= targetIdx) {
                atmBin = bin
                break
            }
        }
        val atm = (atmBin / 255f).coerceIn(0.35f, 1f)

        // omega controls how much veil is removed; keep it below 1 so some depth
        // survives instead of the image going flat and grey.
        val omega = 0.72f * amount.coerceIn(-1f, 1f)
        val inv255 = 1f / 255f
        val invAtm = 1f / atm
        val out = IntArray(w * h)

        for (i in px.indices) {
            val p = px[i]
            val ri = (p shr 16) and 0xFF
            val gi = (p shr 8) and 0xFF
            val bi = p and 0xFF
            val r = ri * inv255
            val g = gi * inv255
            val b = bi * inv255
            val darkVal = minOf(ri, minOf(gi, bi)) * inv255

            // transmission, floored so a very veiled patch cannot explode
            val t = (1f - omega * (darkVal * invAtm)).coerceIn(0.22f, 1f)

            var nr = (r - atm) / t + atm
            var ng = (g - atm) / t + atm
            var nb = (b - atm) / t + atm

            // negative dehaze adds atmospheric haze consistently even on dark frames
            if (amount < 0f) {
                val k = ((-amount).coerceIn(0f, 1f) * (0.32f + meanDark * 0.55f)).coerceIn(0f, 0.72f)
                nr = nr * (1f - k) + atm * k
                ng = ng * (1f - k) + atm * k
                nb = nb * (1f - k) + atm * k
            }

            out[i] = (p and 0xFF000000.toInt()) or
                ((nr.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                ((ng.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                (nb.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
        }

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        return bmp
    }

    /**
     * Colour noise reduction. A 3x3 median on the chroma differences (Cr, Cb) only:
     * luma is rebuilt from the original pixel so edge detail is untouched. Capped
     * to [MAX_DETAIL_PIXELS] so 3000px+ exports never stall or OOM.
     */
    private fun denoiseColour(src: Bitmap, strength: Float): Bitmap {
        if (strength < 0.005f || src.width <= 0 || src.height <= 0) return src
        val totalPixels = src.width.toLong() * src.height.toLong()
        if (totalPixels > MAX_DETAIL_PIXELS) {
            val scale = kotlin.math.sqrt(MAX_DETAIL_PIXELS.toDouble() / totalPixels).toFloat()
            val small = Bitmap.createScaledBitmap(
                src,
                (src.width * scale).toInt().coerceAtLeast(1),
                (src.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            val cleaned = denoiseColour(small, strength)
            val back = Bitmap.createScaledBitmap(cleaned, src.width, src.height, true)
            if (cleaned !== small) cleaned.recycle()
            if (small !== src) small.recycle()
            return back
        }

        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)

        val k = strength.coerceIn(0f, 1f)
        val crs = FloatArray(9)
        val cbs = FloatArray(9)

        for (y in 0 until h) {
            val ym1 = (y - 1).coerceAtLeast(0)
            val yp1 = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val i = y * w + x
                val p = px[i]
                var n = 0
                for (dy in -1..1) {
                    val yy = when (dy) {
                        -1 -> ym1
                        0 -> y
                        else -> yp1
                    }
                    val row = yy * w
                    for (dx in -1..1) {
                        val xx = (x + dx).coerceIn(0, w - 1)
                        val q = px[row + xx]
                        val qr = (q shr 16) and 0xFF
                        val qg = (q shr 8) and 0xFF
                        val qb = q and 0xFF
                        val ql = qr * 0.299f + qg * 0.587f + qb * 0.114f
                        crs[n] = qr - ql
                        cbs[n] = qb - ql
                        n++
                    }
                }
                java.util.Arrays.sort(crs, 0, n)
                java.util.Arrays.sort(cbs, 0, n)
                val medCr = crs[4]
                val medCb = cbs[4]

                val r0 = (p shr 16) and 0xFF
                val g0 = (p shr 8) and 0xFF
                val b0 = p and 0xFF
                val l0 = r0 * 0.299f + g0 * 0.587f + b0 * 0.114f
                val cr0 = r0 - l0
                val cb0 = b0 - l0
                val cr = cr0 + (medCr - cr0) * k
                val cb = cb0 + (medCb - cb0) * k

                // Reconstruct RGB preserving l0 exactly: 0.299*R + 0.587*G + 0.114*B = l0.
                val nr = l0 + cr
                val nb = l0 + cb
                val ng = l0 - (0.299f * cr + 0.114f * cb) / 0.587f

                out[i] = (p and 0xFF000000.toInt()) or
                    (nr.roundToInt().coerceIn(0, 255) shl 16) or
                    (ng.roundToInt().coerceIn(0, 255) shl 8) or
                    nb.roundToInt().coerceIn(0, 255)
            }
        }

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        return bmp
    }

    /**
     * Luminance noise reduction: a gentle 3x3 edge-preserving bilateral average.
     * Capped to [MAX_DETAIL_PIXELS] and backed by a 256-entry Gaussian weight LUT
     * so 3000px+ exports never stall or OOM.
     */
    private fun denoiseLuma(src: Bitmap, strength: Float): Bitmap {
        if (strength < 0.005f || src.width <= 0 || src.height <= 0) return src
        val totalPixels = src.width.toLong() * src.height.toLong()
        if (totalPixels > MAX_DETAIL_PIXELS) {
            val scale = kotlin.math.sqrt(MAX_DETAIL_PIXELS.toDouble() / totalPixels).toFloat()
            val small = Bitmap.createScaledBitmap(
                src,
                (src.width * scale).toInt().coerceAtLeast(1),
                (src.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            val cleaned = denoiseLuma(small, strength)
            val back = Bitmap.createScaledBitmap(cleaned, src.width, src.height, true)
            if (cleaned !== small) cleaned.recycle()
            if (small !== src) small.recycle()
            return back
        }

        val w = src.width
        val h = src.height
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        val k = strength.coerceIn(0f, 1f)
        // higher strength tolerates a bigger difference before it refuses to blend
        val tol = 10f + 46f * k
        val invTwoTolSq = 1f / (2f * tol * tol)
        val weightLut = FloatArray(256) { d ->
            kotlin.math.exp(-(d * d) * invTwoTolSq)
        }

        for (y in 0 until h) {
            val ym1 = (y - 1).coerceAtLeast(0)
            val yp1 = (y + 1).coerceAtMost(h - 1)
            for (x in 0 until w) {
                val i = y * w + x
                val p = px[i]
                val r0 = (p shr 16) and 0xFF
                val g0 = (p shr 8) and 0xFF
                val b0 = p and 0xFF
                var sr = 0f
                var sg = 0f
                var sb = 0f
                var sw = 0f
                for (dy in -1..1) {
                    val yy = when (dy) {
                        -1 -> ym1
                        0 -> y
                        else -> yp1
                    }
                    val row = yy * w
                    for (dx in -1..1) {
                        val xx = (x + dx).coerceIn(0, w - 1)
                        val q = px[row + xx]
                        val qr = (q shr 16) and 0xFF
                        val qg = (q shr 8) and 0xFF
                        val qb = q and 0xFF
                        val d = (kotlin.math.abs(qr - r0) + kotlin.math.abs(qg - g0) +
                            kotlin.math.abs(qb - b0)) / 3
                        val weight = weightLut[d]
                        sr += qr * weight
                        sg += qg * weight
                        sb += qb * weight
                        sw += weight
                    }
                }
                if (sw <= 0f) {
                    out[i] = p
                } else {
                    val invSw = 1f / sw
                    val nr = r0 + (sr * invSw - r0) * k
                    val ng = g0 + (sg * invSw - g0) * k
                    val nb = b0 + (sb * invSw - b0) * k
                    out[i] = (p and 0xFF000000.toInt()) or
                        (nr.roundToInt().coerceIn(0, 255) shl 16) or
                        (ng.roundToInt().coerceIn(0, 255) shl 8) or
                        nb.roundToInt().coerceIn(0, 255)
                }
            }
        }

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        return bmp
    }

    fun applyTone(
        src: Bitmap,
        highlights: Float,
        shadows: Float,
        vibrance: Float,
        hueShift: Float,
        whites: Float = 0f,
        blacks: Float = 0f,
        dehaze: Float = 0f,
        splitShadow: Float = 0f,
        splitHighlight: Float = 0f,
        colorGrading: ColorGrading = ColorGrading(),
    ): Bitmap {
        val hasTone = kotlin.math.abs(highlights) >= 0.004f ||
            kotlin.math.abs(shadows) >= 0.004f ||
            kotlin.math.abs(vibrance) >= 0.004f ||
            kotlin.math.abs(hueShift) >= 0.004f ||
            kotlin.math.abs(whites) >= 0.004f ||
            kotlin.math.abs(blacks) >= 0.004f ||
            kotlin.math.abs(splitShadow) >= 0.004f ||
            kotlin.math.abs(splitHighlight) >= 0.004f ||
            !colorGrading.isIdentity
        val hasDehaze = kotlin.math.abs(dehaze) >= 0.004f
        if (!hasTone && !hasDehaze) return src

        // Dehaze is a whole-image estimate, so it runs once before the pixel loop.
        val veiled = if (hasDehaze) dehaze(src, dehaze) else src
        if (!hasTone) return veiled

        val w = veiled.width
        val h = veiled.height
        val px = IntArray(w * h)
        veiled.getPixels(px, 0, w, 0, 0, w, h)
        if (veiled !== src) veiled.recycle()
        val out = IntArray(w * h)

        val (hueCos, hueSin) = BlendMath.hueCosSin(hueShift)
        val preparedGrading = if (colorGrading.isIdentity) null else colorGrading.prepared()
        val inv255 = 1f / 255f
        val rgb = FloatArray(3)

        for (i in px.indices) {
            val p = px[i]
            BlendMath.applyToneRgb(
                rIn = ((p shr 16) and 0xFF) * inv255,
                gIn = ((p shr 8) and 0xFF) * inv255,
                bIn = (p and 0xFF) * inv255,
                highlights = highlights,
                shadows = shadows,
                vibrance = vibrance,
                hueShift = hueShift,
                hueCos = hueCos,
                hueSin = hueSin,
                whites = whites,
                blacks = blacks,
                splitShadow = splitShadow,
                splitHighlight = splitHighlight,
                grading = preparedGrading,
                out = rgb,
            )
            out[i] = (p and 0xFF000000.toInt()) or
                ((rgb[0] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                ((rgb[1] * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                (rgb[2] * 255f + 0.5f).toInt().coerceIn(0, 255)
        }
        val res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        res.setPixels(out, 0, w, 0, 0, w, h)
        return res
    }

    /**
     * Cheap 0..1 cross-fade between the untouched photo and a fully-processed
     * render. Used so the intensity slider stays real-time: the expensive work
     * happens once, dragging only re-runs this lerp.
     */
    fun blend(base: Bitmap, target: Bitmap, amount: Float): Bitmap {
        if (amount >= 0.999f) return target
        if (amount <= 0.001f) return base
        if (base.width != target.width || base.height != target.height) return target
        if (base.width <= 0 || base.height <= 0) return base

        val w = base.width
        val h = base.height
        val a = IntArray(w * h)
        val b = IntArray(w * h)
        base.getPixels(a, 0, w, 0, 0, w, h)
        target.getPixels(b, 0, w, 0, 0, w, h)
        val out = IntArray(w * h)
        val inv = 1f - amount
        for (i in out.indices) {
            val pa = a[i]
            val pb = b[i]
            val r = (((pa shr 16) and 0xFF) * inv + ((pb shr 16) and 0xFF) * amount + 0.5f).toInt().coerceIn(0, 255)
            val g = (((pa shr 8) and 0xFF) * inv + ((pb shr 8) and 0xFF) * amount + 0.5f).toInt().coerceIn(0, 255)
            val bl = ((pa and 0xFF) * inv + (pb and 0xFF) * amount + 0.5f).toInt().coerceIn(0, 255)
            out[i] = (pa and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or bl
        }
        val res = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        res.setPixels(out, 0, w, 0, 0, w, h)
        return res
    }
}
