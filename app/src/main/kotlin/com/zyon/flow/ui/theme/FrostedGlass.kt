/**
 * Flow — smoked frosted glass dialog and modal sheet surface.
 *
 * Pairs with Flow's Liquid Glass engine: deep smoked darkroom translucency,
 * an optional whisper-subtle blurred backdrop glow when [backdrop] is provided,
 * a luminous top specular hairline, and high-contrast text legibility.
 */

package com.zyon.flow.ui.theme

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Frost intensity for [FrostedPanel] backdrop bleed. */
enum class Frost {
    LIGHT,
    MEDIUM,
    HEAVY,
}

private val FrostedFillBrush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to Color(0xFF25262B).copy(alpha = 0.90f),
        0.16f to FlowSurface.copy(alpha = 0.91f),
        1.0f to FlowCanvas.copy(alpha = 0.95f),
    ),
)

private val FrostedRimBrush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to FlowGlassRimTop.copy(alpha = 0.30f),
        0.42f to FlowLine.copy(alpha = 0.14f),
        1.0f to FlowGlassRimBottom.copy(alpha = 0.16f),
    ),
)

private val FrostedShadowAmbient = Color.Black.copy(alpha = 0.72f)
private val FrostedShadowSpot = Color.Black.copy(alpha = 0.86f)

/**
 * Downscale, blur, upscale.
 *
 * A full-frame gaussian is expensive; on a 1/8 copy it is free, and scaling back
 * with bilinear filtering hides the difference. Three box passes approximate a
 * gaussian closely enough that nobody can tell.
 */
fun frostBitmap(src: Bitmap, radius: Int = 3, downscale: Int = 8): Bitmap {
    val sw = (src.width / downscale).coerceAtLeast(1)
    val sh = (src.height / downscale).coerceAtLeast(1)
    val small = Bitmap.createScaledBitmap(src, sw, sh, true)

    val px = IntArray(sw * sh)
    small.getPixels(px, 0, sw, 0, 0, sw, sh)
    var work = px

    repeat(3) {
        work = boxPass(work, sw, sh, radius)
    }

    val blurred = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
    blurred.setPixels(work, 0, sw, 0, 0, sw, sh)
    val up = Bitmap.createScaledBitmap(blurred, src.width, src.height, true)
    if (blurred !== up) blurred.recycle()
    if (small !== src) small.recycle()
    return up
}

private fun boxPass(src: IntArray, w: Int, h: Int, r: Int): IntArray {
    val tmp = IntArray(src.size)
    val out = IntArray(src.size)
    val span = r * 2 + 1

    for (y in 0 until h) {
        val row = y * w
        var sr = 0
        var sg = 0
        var sb = 0
        for (x in -r..r) {
            val p = src[row + x.coerceIn(0, w - 1)]
            sr += (p shr 16) and 0xFF
            sg += (p shr 8) and 0xFF
            sb += p and 0xFF
        }
        for (x in 0 until w) {
            tmp[row + x] = (0xFF shl 24) or
                ((sr / span) shl 16) or ((sg / span) shl 8) or (sb / span)
            val add = src[row + (x + r + 1).coerceIn(0, w - 1)]
            val sub = src[row + (x - r).coerceIn(0, w - 1)]
            sr += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
            sg += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
            sb += (add and 0xFF) - (sub and 0xFF)
        }
    }

    for (x in 0 until w) {
        var sr = 0
        var sg = 0
        var sb = 0
        for (y in -r..r) {
            val p = tmp[y.coerceIn(0, h - 1) * w + x]
            sr += (p shr 16) and 0xFF
            sg += (p shr 8) and 0xFF
            sb += p and 0xFF
        }
        for (y in 0 until h) {
            out[y * w + x] = (0xFF shl 24) or
                ((sr / span) shl 16) or ((sg / span) shl 8) or (sb / span)
            val add = tmp[(y + r + 1).coerceIn(0, h - 1) * w + x]
            val sub = tmp[(y - r).coerceIn(0, h - 1) * w + x]
            sr += ((add shr 16) and 0xFF) - ((sub shr 16) and 0xFF)
            sg += ((add shr 8) and 0xFF) - ((sub shr 8) and 0xFF)
            sb += (add and 0xFF) - (sub and 0xFF)
        }
    }
    return out
}

private fun frostThumbBitmap(src: Bitmap, radius: Int, maxDim: Int = 96): Bitmap {
    val longEdge = maxOf(src.width, src.height).coerceAtLeast(1)
    val scale = (maxDim.toFloat() / longEdge.toFloat()).coerceAtMost(1f)
    val sw = (src.width * scale).toInt().coerceAtLeast(1)
    val sh = (src.height * scale).toInt().coerceAtLeast(1)
    val small = Bitmap.createScaledBitmap(src, sw, sh, true)

    val px = IntArray(sw * sh)
    small.getPixels(px, 0, sw, 0, 0, sw, sh)
    var work = px
    repeat(3) {
        work = boxPass(work, sw, sh, radius)
    }

    val blurred = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
    blurred.setPixels(work, 0, sw, 0, 0, sw, sh)
    if (small !== src) small.recycle()
    return blurred
}

/**
 * A translucent smoked glass dialog / sheet with luminous top specular hairline
 * and deep floating shadow. When [backdrop] is provided, a subtle blurred luminance
 * bleed shines softly through the dark glass without ever hurting text legibility.
 */
@Composable
fun FrostedPanel(
    backdrop: Bitmap?,
    shape: Shape = RoundedCornerShape(22.dp),
    frost: Frost = Frost.MEDIUM,
    elevation: Dp = 22.dp,
    padding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val backdropAlpha = when (frost) {
        Frost.LIGHT -> 0.14f
        Frost.MEDIUM -> 0.10f
        Frost.HEAVY -> 0.06f
    }
    val blurRadius = when (frost) {
        Frost.LIGHT -> 3
        Frost.MEDIUM -> 5
        Frost.HEAVY -> 7
    }
    val blurredBackdrop: ImageBitmap? by produceState<ImageBitmap?>(initialValue = null, backdrop, blurRadius) {
        val src = backdrop
        if (src == null) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            runCatching { frostThumbBitmap(src, radius = blurRadius).asImageBitmap() }.getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = FrostedShadowAmbient,
                spotColor = FrostedShadowSpot,
            )
            .clip(shape)
            .background(brush = FrostedFillBrush)
            .border(width = 1.dp, brush = FrostedRimBrush, shape = shape),
    ) {
        blurredBackdrop?.let { img ->
            Image(
                bitmap = img,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.matchParentSize(),
                alpha = backdropAlpha,
            )
        }
        Box(modifier = Modifier.padding(padding), content = content)
    }
}

/** Only used if a screen wants the blurred photo as a background layer. */
@Composable
fun FrostedBackdrop(backdrop: Bitmap?, alpha: Float = 0.10f) {
    val imageBitmap = remember(backdrop) { backdrop?.asImageBitmap() } ?: return
    Image(
        bitmap = imageBitmap,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = FilterQuality.Medium,
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(0.dp)),
        alpha = alpha,
    )
}
