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
        runCatching { loadUnsafe(context, uri, maxDim) }.getOrNull()
    }

    /** Throws on unreadable URIs; callers should use [load]. */
    private fun loadUnsafe(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching { loadWithImageDecoder(context, uri, maxDim) }.getOrNull()
            if (decoded != null) return decoded
        }
        return loadWithBitmapFactory(context, uri, maxDim)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun loadWithImageDecoder(context: Context, uri: Uri, maxDim: Int): Bitmap {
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
            if (w > maxDim || h > maxDim) {
                val scale = min(maxDim.toFloat() / w, maxDim.toFloat() / h)
                decoder.setTargetSize(
                    (w * scale).toInt().coerceAtLeast(1),
                    (h * scale).toInt().coerceAtLeast(1),
                )
            }
        }
        if (decoded.config == Bitmap.Config.ARGB_8888) return decoded
        val copy = decoded.copy(Bitmap.Config.ARGB_8888, false)
        decoded.recycle()
        return copy
    }

    private fun loadWithBitmapFactory(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        var w = bounds.outWidth
        var h = bounds.outHeight
        while (w / 2 >= maxDim || h / 2 >= maxDim) {
            sample *= 2
            w /= 2
            h /= 2
        }

        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        return applyExifOrientation(context, uri, decoded)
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
    ): Bitmap = try {
        renderInternal(src, state, lut, mask, customTypeface, withFinish, lutResolver)
    } catch (oom: OutOfMemoryError) {
        val halfW = (src.width / 2).coerceAtLeast(1)
        val halfH = (src.height / 2).coerceAtLeast(1)
        val half = Bitmap.createScaledBitmap(src, halfW, halfH, true)
        try {
            val small = renderInternal(half, state, lut, mask, customTypeface, withFinish, lutResolver)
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

    private fun renderInternal(
        src: Bitmap,
        state: EditState,
        lut: Lut? = null,
        mask: MaskData? = null,
        customTypeface: ((String?, Boolean) -> android.graphics.Typeface?)? = null,
        withFinish: Boolean = true,
        lutResolver: ((String) -> Lut?)? = null,
    ): Bitmap {
        if (src.width <= 0 || src.height <= 0) return src
        val preset = state.preset
        val adj = state.adjustments

        var work = Geometry.apply(src, state.transform)

        // Spot removal runs on the corrected frame, before any look is applied, so
        // the patches get graded along with the rest of the photo.
        if (state.spots.isNotEmpty()) {
            val healed = SpotRemoval.apply(work, state.spots)
            if (healed !== work) {
                if (work !== src) work.recycle()
                work = healed
            }
        }

        // Cube first: it is the base look, manual sliders refine on top of it.
        // Never recycle `src` here: with no geometry change `work === src` and the
        // caller (preview / export) still owns it.
        if (lut != null && state.lutIntensity > 0.004f) {
            val cubed = Lut.apply(work, lut, state.lutIntensity)
            if (work !== src) work.recycle()
            work = cubed
        }

        val matrix = buildMatrix(preset, adj, state.splitShadow, state.splitHighlight)
        val coloured = Bitmap.createBitmap(work.width, work.height, Bitmap.Config.ARGB_8888)
        Canvas(coloured).drawBitmap(
            work, 0f, 0f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            },
        )
        if (work !== src) work.recycle()
        work = coloured

        // Luminance-dependent tone controls + artistic effect.
        val toned = applyTone(work, adj.highlights, adj.shadows, adj.vibrance, adj.hueShift, adj.whites, adj.blacks, adj.dehaze)
        if (toned !== work) {
            if (work !== src) work.recycle()
            work = toned
        }

        // Tone curves run on the toned image, before the artistic effect.
        if (!state.curves.isIdentity) {
            val curved = state.curves.apply(work)
            if (curved !== work) {
                if (work !== src) work.recycle()
                work = curved
            }
        }

        // Selective HSL sits between curves and the artistic effect.
        if (!state.hsl.isIdentity) {
            val hued = state.hsl.apply(work)
            if (hued !== work) {
                if (work !== src) work.recycle()
                work = hued
            }
        }

        if (state.effectId != "none" && state.effectIntensity > 0.004f) {
            val effect = Effects.byId(state.effectId)
            // The effect always renders at full strength; the blend (masked or not)
            // decides how much of it survives.
            val full = effect.apply(work, 1f, state.effectParam)
            val applied = if (state.useMask && mask != null && mask.hasContent()) {
                blendWithMask(work, full, mask, state.effectIntensity)
            } else {
                blendWithMask(work, full, null, state.effectIntensity)
            }
            if (applied !== work) {
                if (work !== src) work.recycle()
                work = applied
            }
            if (full !== work && full !== applied && full !== src) full.recycle()
        }

        // Noise reduction sits immediately before sharpening: cleaning first is
        // the only order that makes sense, since sharpening amplifies whatever
        // noise is still there.
        if (adj.denoiseColour > 0.005f) {
            val cleaned = denoiseColour(work, adj.denoiseColour)
            if (cleaned !== work) {
                if (work !== src) work.recycle()
                work = cleaned
            }
        }
        if (adj.denoiseLuma > 0.005f) {
            val cleaned = denoiseLuma(work, adj.denoiseLuma)
            if (cleaned !== work) {
                if (work !== src) work.recycle()
                work = cleaned
            }
        }

        val detail = applyDetail(work, adj.sharpen, adj.texture, adj.clarity, adj.sharpenMask)
        if (detail !== work) {
            if (work !== src) work.recycle()
            work = detail
        }

        // ---- user layers, bottom of the stack first.
        // Everything above happened to the base photo. Layers composite on top in
        // order, so a caption below an effect layer gets graded with the image and
        // a caption above it stays clean.
        if (state.layers.isNotEmpty()) {
            for (layer in state.layers) {
                if (!layer.content.isAdjustment) continue
                val isBase = work === src
                work = when {
                    !layer.isRenderable -> work

                    layer.content == LayerContent.CUBE -> {
                        val cube = layer.lutKey?.let { key ->
                            lutResolver?.invoke(key)
                        }
                        if (cube == null) work else run {
                            val cubed = Lut.apply(work, cube, layer.strength)
                            if (!isBase && cubed !== work) work.recycle()
                            cubed
                        }
                    }

                    layer.content == LayerContent.COLOUR -> run {
                        val graded = applyColourLayer(work, layer.adjustments, layer.opacity)
                        if (!isBase && graded !== work) work.recycle()
                        graded
                    }

                    layer.content == LayerContent.EFFECT -> run {
                        val effect = Effects.byId(layer.effectId)
                        val full = effect.apply(work, 1f, layer.effectParam)
                        val applied = blendWithMask(work, full, null, layer.strength)
                        if (full !== applied && full !== work && full !== src) full.recycle()
                        if (!isBase && applied !== work) work.recycle()
                        applied
                    }

                    else -> work
                }
            }
        }

        if (!withFinish) return work

        val vignette = effectiveVignette(preset, adj)
        val grain = effectiveGrain(preset, adj)

        if (vignette > 0.001f) {
            if (!work.isMutable || work === src) {
                val copy = work.copy(Bitmap.Config.ARGB_8888, true)
                if (copy != null) {
                    if (work !== src) work.recycle()
                    work = copy
                }
            }
            if (work.isMutable) {
                drawVignette(work, vignette)
            }
        }

        if (grain > 0.001f) {
            // Done on the CPU on purpose. Drawing a mid-grey tile with
            // PorterDuff.MULTIPLY onto the bitmap zeroed the image out: the
            // xfermode blends against the tile's own alpha, so a semi
            // transparent grey multiplied the destination down to black.
            val grained = applyGrain(work, grain)
            if (grained !== work) {
                if (work !== src) work.recycle()
                work = grained
            }
        }

        // Content layers and the base overlays, in stack order. Kept out of the
        // expensive pass on purpose: dragging a caption must not rebuild the look.
        val composed = composeOverlays(work, state, customTypeface)
        if (composed !== work) {
            if (work !== src) work.recycle()
            work = composed
        }

        if (!state.border.isNone) {
            val framed = state.border.apply(work)
            if (framed !== work) {
                if (work !== src) work.recycle()
                work = framed
            }
        }

        return work
    }

    /**
     * Runs only the cheap tail of the pipeline (vignette, grain, overlays,
     * border) on a frame that already went through the expensive stages.
     *
     * This is what keeps the sliders live: dragging grain or vignette re-runs
     * ~15 ms of work instead of the whole pipeline.
     */
    fun applyFinish(
        src: Bitmap,
        state: EditState,
        customTypeface: ((String?, Boolean) -> android.graphics.Typeface?)? = null,
    ): Bitmap {
        if (src.width <= 0 || src.height <= 0) return src
        val preset = state.preset
        val adj = state.adjustments
        var work = src
        val vignette = effectiveVignette(preset, adj)
        val grain = effectiveGrain(preset, adj)

        if (vignette > 0.001f) {
            val copy = work.copy(Bitmap.Config.ARGB_8888, true)
            if (copy != null) {
                drawVignette(copy, vignette)
                work = copy
            }
        }

        if (grain > 0.001f) {
            val grained = applyGrain(work, grain)
            if (grained !== work && work !== src) work.recycle()
            work = grained
        }

        // Same stack as the full render, so the live frame matches the export.
        val composed = composeOverlays(work, state, customTypeface)
        if (composed !== work) {
            if (work !== src) work.recycle()
            work = composed
        }

        if (!state.border.isNone) {
            val framed = state.border.apply(work)
            if (framed !== work) {
                if (work !== src) work.recycle()
                work = framed
            }
        }

        return work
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

    private fun composeOverlays(
        work: Bitmap,
        state: EditState,
        customTypeface: ((String?, Boolean) -> android.graphics.Typeface?)?,
    ): Bitmap {
        if (state.overlays.isEmpty && state.layers.none { !it.content.isAdjustment && it.isRenderable }) {
            return work
        }
        val texts = ArrayList<TextLayer>()
        val stickers = ArrayList<StickerLayer>()
        if (!state.overlays.isEmpty) {
            texts.addAll(state.overlays.texts)
            stickers.addAll(state.overlays.stickers)
        }
        for (layer in state.layers) {
            if (layer.content.isAdjustment || !layer.isRenderable) continue
            val op = layer.opacity.coerceIn(0f, 1f)
            if (op <= 0.004f) continue
            when (layer.content) {
                LayerContent.TEXT -> layer.text?.let { t ->
                    texts.add(if (op < 0.999f) t.copy(opacity = t.opacity * op) else t)
                }
                LayerContent.STICKER -> layer.sticker?.let { s ->
                    stickers.add(if (op < 0.999f) s.copy(opacity = s.opacity * op) else s)
                }
                else -> {}
            }
        }
        val stacked = Overlays(texts = texts, stickers = stickers)
        return if (stacked.isEmpty) work else stacked.apply(work, customTypeface)
    }

    // ---- detail ----------------------------------------------------------

    /** Above this many pixels, sharpening runs on a downscaled copy. */
    private const val MAX_DETAIL_PIXELS = 2_000_000L


    /**
     * Apply a manual grade as a layer. Runs the matrix and tone stages only, and
     * cross-fades by [opacity] so a half-strength layer reads as a real blend.
     */
    private fun applyColourLayer(src: Bitmap, adj: Adjustments, opacity: Float): Bitmap {
        if (!adj.hasAnyChange() || opacity <= 0.004f) return src
        val matrix = buildMatrix(Preset("layer", "Layer"), adj, 0f, 0f)
        val graded = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(graded).drawBitmap(
            src, 0f, 0f,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            },
        )
        val toned = applyTone(graded, adj.highlights, adj.shadows, adj.vibrance, adj.hueShift, adj.whites, adj.blacks, adj.dehaze)
        if (toned !== graded) graded.recycle()
        return if (opacity >= 0.999f) toned else {
            val mixed = blendWithMask(src, toned, null, opacity)
            if (mixed !== toned) toned.recycle()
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
            // Wide 2-pass blur with midtone weighting and soft-clamped detail deltas
            // gives punchy local contrast while suppressing bright/dark edge halos.
            val softWide = smoothBlur(pixels, w, h, 4)
            accumulateClarity(result, pixels, softWide, w * h, clarity * 0.85f)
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

    /**
     * Film grain. Zero-mean additive per-channel noise around the original value,
     * with subtle independent chroma noise so the texture reads like film stock
     * rather than digital banding. 0 is clean, 1 is roughly ISO 3200.
     */
    private fun applyGrain(src: Bitmap, amount: Float): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return src
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)

        val amt = amount.coerceIn(0f, 1f)
        val swing = 48f * amt
        val tile = noiseTile(256)
        val tilePx = IntArray(256 * 256)
        tile.getPixels(tilePx, 0, 256, 0, 0, 256, 256)
        val scale = swing / 128f
        val scaleR = scale * 0.30f
        val scaleB = scale * 0.38f

        for (y in 0 until h) {
            val row = y * w
            val ty = ((y * 131) and 255) shl 8
            val xOff = (y * 37) and 255
            for (x in 0 until w) {
                val i = row + x
                val p = px[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF

                val n = tilePx[ty + ((x + xOff) and 255)]
                val base = ((n shr 16) and 0xFF) - 128     // zero-mean luma noise
                val chroma = ((n shr 8) and 0xFF) - 128    // independent zero-mean chroma noise

                val luma = (base * scale).roundToInt()
                val dr = (chroma * scaleR).roundToInt()
                val db = (-chroma * scaleB).roundToInt()

                val nr = (r + luma + dr).coerceIn(0, 255)
                val ng = (g + luma).coerceIn(0, 255)
                val nb = (b + luma + db).coerceIn(0, 255)
                px[i] = (p and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    /** Two-pass separable box blur: cleaner Gaussian-like tent kernel than a single box pass. */
    private fun smoothBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray {
        val r1 = (r * 0.72f).roundToInt().coerceAtLeast(1)
        val tmp = IntArray(w * h)
        val mid = IntArray(w * h)
        boxBlurPass(src, tmp, mid, w, h, r1)
        val out = IntArray(w * h)
        boxBlurPass(mid, tmp, out, w, h, r1)
        return out
    }

    /** Separable box blur, horizontal + vertical pass. */
    private fun boxBlur(src: IntArray, w: Int, h: Int, r: Int): IntArray {
        val tmp = IntArray(w * h)
        val out = IntArray(w * h)
        boxBlurPass(src, tmp, out, w, h, r)
        return out
    }

    private fun boxBlurPass(src: IntArray, tmp: IntArray, out: IntArray, w: Int, h: Int, r: Int) {
        val span = r * 2 + 1
        val half = span / 2

        for (y in 0 until h) {
            var sr = 0
            var sg = 0
            var sb = 0
            val row = y * w
            for (x in -r..r) {
                val xx = x.coerceIn(0, w - 1)
                val px = src[row + xx]
                sr += (px shr 16) and 0xFF
                sg += (px shr 8) and 0xFF
                sb += px and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = (0xFF shl 24) or
                    (((sr + half) / span) shl 16) or
                    (((sg + half) / span) shl 8) or
                    ((sb + half) / span)
                val addX = (x + r + 1).coerceAtMost(w - 1)
                val remX = (x - r).coerceAtLeast(0)
                val add = src[row + addX]
                val rem = src[row + remX]
                sr += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                sg += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                sb += (add and 0xFF) - (rem and 0xFF)
            }
        }

        for (x in 0 until w) {
            var sr = 0
            var sg = 0
            var sb = 0
            for (y in -r..r) {
                val yy = y.coerceIn(0, h - 1)
                val px = tmp[yy * w + x]
                sr += (px shr 16) and 0xFF
                sg += (px shr 8) and 0xFF
                sb += px and 0xFF
            }
            for (y in 0 until h) {
                out[y * w + x] = (0xFF shl 24) or
                    (((sr + half) / span) shl 16) or
                    (((sg + half) / span) shl 8) or
                    ((sb + half) / span)
                val addY = (y + r + 1).coerceAtMost(h - 1)
                val remY = (y - r).coerceAtLeast(0)
                val add = tmp[addY * w + x]
                val rem = tmp[remY * w + x]
                sr += ((add shr 16) and 0xFF) - ((rem shr 16) and 0xFF)
                sg += ((add shr 8) and 0xFF) - ((rem shr 8) and 0xFF)
                sb += (add and 0xFF) - (rem and 0xFF)
            }
        }
    }

    // ---- grain tile ------------------------------------------------------

    private var noiseCache: Bitmap? = null

    private fun noiseTile(size: Int): Bitmap {
        noiseCache?.let { if (!it.isRecycled && it.width == size) return it }
        val rnd = Random(1337)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val px = IntArray(size * size)
        // Store opaque 0xFF alpha so Android never premultiplies the channels,
        // with independent zero-mean bell-shaped noise centred at 128 in R and G.
        for (i in px.indices) {
            val lumaNoise = (rnd.nextInt(128) + rnd.nextInt(128)).coerceIn(0, 255)
            val chromaNoise = (rnd.nextInt(128) + rnd.nextInt(128)).coerceIn(0, 255)
            px[i] = (0xFF shl 24) or (lumaNoise shl 16) or (chromaNoise shl 8) or lumaNoise
        }
        bmp.setPixels(px, 0, size, 0, 0, size, size)
        noiseCache = bmp
        return bmp
    }

    // ---- export ----------------------------------------------------------

    suspend fun export(
        context: Context,
        bitmap: Bitmap,
        settings: ExportSettings = ExportSettings(),
    ): Boolean = exportUri(context, bitmap, settings) != null

    /** Same as [export] but returns the saved uri, for share intents. */
    suspend fun exportUri(
        context: Context,
        bitmap: Bitmap,
        settings: ExportSettings = ExportSettings(),
    ): Uri? = withContext(Dispatchers.IO) {
        val fitted = settings.fit(bitmap)
        val name = "Flow_${System.currentTimeMillis()}.${settings.format.ext}"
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
     * Square preview tile for the filter carousel: the user's own photo with one
     * cube applied. Cheap because it runs on a ~72px source.
     */
    fun filterThumb(base: Bitmap, lut: Lut?, intensity: Float = 1f): Bitmap {
        val size = 96
        val src = if (base.width >= base.height) {
            val h = (size.toFloat() * base.height / base.width).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(base, size, h, true)
        } else {
            val w = (size.toFloat() * base.width / base.height).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(base, w, size, true)
        }
        // square-crop centre
        val side = minOf(src.width, src.height)
        val sq = Bitmap.createBitmap(
            src,
            (src.width - side) / 2,
            (src.height - side) / 2,
            side,
            side,
        )
        if (src !== base) src.recycle()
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
    ): Bitmap {
        if (kotlin.math.abs(highlights) < 0.004f &&
            kotlin.math.abs(shadows) < 0.004f &&
            kotlin.math.abs(vibrance) < 0.004f &&
            kotlin.math.abs(hueShift) < 0.004f &&
            kotlin.math.abs(whites) < 0.004f &&
            kotlin.math.abs(blacks) < 0.004f &&
            kotlin.math.abs(dehaze) < 0.004f
        ) {
            return src
        }

        // Dehaze is a whole-image estimate, so it runs once before the loop.
        val veiled = if (kotlin.math.abs(dehaze) >= 0.004f) dehaze(src, dehaze) else src
        val w = veiled.width
        val h = veiled.height
        val px = IntArray(w * h)
        veiled.getPixels(px, 0, w, 0, 0, w, h)
        if (veiled !== src) veiled.recycle()
        val out = IntArray(w * h)

        for (i in px.indices) {
            val p = px[i]
            var r = ((p shr 16) and 0xFF).toFloat() / 255f
            var g = ((p shr 8) and 0xFF).toFloat() / 255f
            var b = (p and 0xFF).toFloat() / 255f

            var l = r * 0.299f + g * 0.587f + b * 0.114f

            // Whites and blacks move the *ends* of the tone ramp rather than
            // lifting whole regions: white scales everything above the midpoint
            // toward clipping, black pulls the bottom toward zero. Highlights and
            // shadows below recover detail inside those regions instead.
            if (whites != 0f) {
                // Smoothly target the upper tone ramp so shadows stay untouched.
                val t = ((l - 0.25f) / 0.75f).coerceIn(0f, 1f)
                val wgt = t * t * (3f - 2f * t)
                val shift = whites * wgt * 0.42f
                r += shift
                g += shift
                b += shift
            }
            if (blacks != 0f) {
                // negative lifts the black point (washed out), positive crushes it
                val lift = -blacks * 0.22f
                r += lift
                g += lift
                b += lift
                if (blacks > 0f) {
                    // a touch of extra contrast only where the pixel is dark
                    val grip = (1f - l).coerceIn(0f, 1f) * blacks * 0.35f
                    r -= grip * r
                    g -= grip * g
                    b -= grip * b
                }
            }

            // shadows lift the low end, highlights recover the top end
            if (shadows != 0f) {
                val wgt = (1f - l).coerceIn(0f, 1f)
                val k = shadows * wgt * 0.45f
                r += k
                g += k
                b += k
            }
            if (highlights != 0f) {
                val wgt = l.coerceIn(0f, 1f)
                val k = highlights * wgt * 0.45f
                r += k
                g += k
                b += k
            }

            // vibrance: boost muted colours, leave saturated ones alone
            if (vibrance != 0f) {
                val mx = maxOf(r, g, b)
                val mn = minOf(r, g, b)
                val sat = mx - mn
                val boost = vibrance * (1f - sat) * 1.1f
                val avg = (r + g + b) / 3f
                r += (r - avg) * boost
                g += (g - avg) * boost
                b += (b - avg) * boost
            }

            // hue rotation around the luma axis
            if (hueShift != 0f) {
                val ang = hueShift * Math.PI.toFloat() * 2f
                val cs = kotlin.math.cos(ang)
                val sn = kotlin.math.sin(ang)
                val nr = (0.299f + 0.701f * cs + 0.168f * sn) * r +
                    (0.587f - 0.587f * cs + 0.330f * sn) * g +
                    (0.114f - 0.114f * cs - 0.497f * sn) * b
                val ng = (0.299f - 0.299f * cs - 0.328f * sn) * r +
                    (0.587f + 0.413f * cs + 0.035f * sn) * g +
                    (0.114f - 0.114f * cs + 0.292f * sn) * b
                val nb = (0.299f - 0.300f * cs + 1.250f * sn) * r +
                    (0.587f - 0.588f * cs - 1.050f * sn) * g +
                    (0.114f + 0.886f * cs - 0.203f * sn) * b
                r = nr
                g = ng
                b = nb
            }

            out[i] = (p and 0xFF000000.toInt()) or
                ((r.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 16) or
                ((g.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255) shl 8) or
                (b.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)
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
