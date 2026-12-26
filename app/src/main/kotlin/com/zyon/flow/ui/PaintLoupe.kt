/**
 * Flow — circular darkroom magnifying loupe for mask painting and spot healing.
 *
 * Magnifies the bitmap 2.75× around the active finger position and smoothly flips
 * between the top-left and top-right corners so the hand never obscures the view.
 */

package com.zyon.flow.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.ui.theme.FlowCanvas
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowDanger
import com.zyon.flow.ui.theme.FlowGlassRimBottom
import com.zyon.flow.ui.theme.FlowGlassRimTop
import com.zyon.flow.ui.theme.FlowMono
import kotlin.math.roundToInt

private const val LOUPE_ZOOM = 2.75f
private val LOUPE_SIZE = 128.dp
private val LOUPE_MARGIN = 16.dp

private val LoupeRimBrush = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to FlowGlassRimTop.copy(alpha = 0.78f),
        0.5f to Color.White.copy(alpha = 0.24f),
        1.0f to FlowGlassRimBottom.copy(alpha = 0.45f),
    ),
)

@Composable
fun PaintLoupe(
    bitmap: ImageBitmap,
    touchPos: Offset,
    canvasSize: IntSize,
    imageRect: Rect,
    brushRadiusPx: Float,
    isErase: Boolean,
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!visible || canvasSize.width <= 0 || canvasSize.height <= 0 || imageRect.isEmpty) return
    if (bitmap.width <= 0 || bitmap.height <= 0) return

    val density = LocalDensity.current
    val loupePx = with(density) { LOUPE_SIZE.toPx() }
    val marginPx = with(density) { LOUPE_MARGIN.toPx() }

    // Hysteresis around canvas center prevents jitter when painting near the midline.
    var placeRight by remember { mutableStateOf(true) }
    val fracX = touchPos.x / canvasSize.width.toFloat().coerceAtLeast(1f)
    if (fracX < 0.42f) {
        placeRight = true
    } else if (fracX > 0.58f) {
        placeRight = false
    }

    val leftX = marginPx
    val rightX = (canvasSize.width - loupePx - marginPx).coerceAtLeast(marginPx)
    val animatedX by animateFloatAsState(
        targetValue = if (placeRight) rightX else leftX,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "loupe_x",
    )

    val normX = ((touchPos.x - imageRect.left) / imageRect.width.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val normY = ((touchPos.y - imageRect.top) / imageRect.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val srcCenterX = normX * bitmap.width.toFloat()
    val srcCenterY = normY * bitmap.height.toFloat()
    val displayScaleX = imageRect.width / bitmap.width.toFloat()
    val displayScaleY = imageRect.height / bitmap.height.toFloat()
    val brushColor = if (isErase) FlowDanger else FlowCream
    val eraseDash = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f) }

    Box(
        modifier = modifier
            .offset { IntOffset(animatedX.roundToInt(), marginPx.roundToInt()) }
            .size(LOUPE_SIZE)
            .shadow(
                elevation = 14.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.75f),
                spotColor = Color.Black.copy(alpha = 0.90f),
            )
            .clip(CircleShape)
            .background(FlowCanvas)
            .border(width = 1.5.dp, brush = LoupeRimBrush, shape = CircleShape),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val totalScaleX = displayScaleX * LOUPE_ZOOM
            val totalScaleY = displayScaleY * LOUPE_ZOOM

            // Magnified photo centered precisely on the touched source pixel.
            withTransform({
                translate(left = cx - srcCenterX * totalScaleX, top = cy - srcCenterY * totalScaleY)
                scale(scaleX = totalScaleX, scaleY = totalScaleY, pivot = Offset.Zero)
            }) {
                drawImage(
                    image = bitmap,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(bitmap.width, bitmap.height),
                    filterQuality = FilterQuality.Medium,
                )
            }

            // Scaled brush / spot radius indicator.
            val scaledRadius = (brushRadiusPx * LOUPE_ZOOM).coerceIn(3f, size.minDimension * 0.48f)
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = scaledRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 3.2f, pathEffect = if (isErase) eraseDash else null),
            )
            drawCircle(
                color = brushColor.copy(alpha = 0.92f),
                radius = scaledRadius,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5f, pathEffect = if (isErase) eraseDash else null),
            )

            // Crisp dual-contrast center crosshair.
            val arm = 8.dp.toPx()
            val gap = 2.5.dp.toPx()
            val shadowColor = Color.Black.copy(alpha = 0.55f)
            val inkColor = FlowCream.copy(alpha = 0.9f)

            drawLine(shadowColor, Offset(cx - arm, cy), Offset(cx - gap, cy), strokeWidth = 2.6f)
            drawLine(shadowColor, Offset(cx + gap, cy), Offset(cx + arm, cy), strokeWidth = 2.6f)
            drawLine(shadowColor, Offset(cx, cy - arm), Offset(cx, cy - gap), strokeWidth = 2.6f)
            drawLine(shadowColor, Offset(cx, cy + gap), Offset(cx, cy + arm), strokeWidth = 2.6f)

            drawLine(inkColor, Offset(cx - arm, cy), Offset(cx - gap, cy), strokeWidth = 1.1f)
            drawLine(inkColor, Offset(cx + gap, cy), Offset(cx + arm, cy), strokeWidth = 1.1f)
            drawLine(inkColor, Offset(cx, cy - arm), Offset(cx, cy - gap), strokeWidth = 1.1f)
            drawLine(inkColor, Offset(cx, cy + gap), Offset(cx, cy + arm), strokeWidth = 1.1f)

            // Subtle inner shadow ring inside the glass rim.
            drawCircle(
                color = Color.Black.copy(alpha = 0.45f),
                radius = size.minDimension * 0.5f - 1.5.dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        // Compact badge at bottom of the loupe.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 6.dp, vertical = 1.dp),
        ) {
            Text(
                text = if (isErase) "ERASE" else "2.75×",
                color = if (isErase) FlowDanger else FlowCream,
                fontFamily = FlowMono,
                fontSize = 8.sp,
                letterSpacing = 0.6.sp,
            )
        }
    }
}
