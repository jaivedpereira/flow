/**
 * Flow — 3-way tonal colour grading wheels (Shadows / Midtones / Highlights + Balance).
 */

package com.zyon.flow.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.R
import com.zyon.flow.edit.ColorGrading
import com.zyon.flow.edit.ColorWheel
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.glass
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val WHEEL_SPECTRUM = listOf(
    Color(0xFFFF4B4B), // 0° Red
    Color(0xFFFFD84B), // 60° Yellow
    Color(0xFF4BE36A), // 120° Green
    Color(0xFF4BD8FF), // 180° Cyan
    Color(0xFF5A7BFF), // 240° Blue
    Color(0xFFE05AFF), // 300° Magenta
    Color(0xFFFF4B4B), // 360° Red
)

@Composable
fun ColorWheelsPanel(
    grading: ColorGrading,
    onChange: (ColorGrading) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 0 = Shadows, 1 = Midtones, 2 = Highlights
    var zone by remember { mutableIntStateOf(0) }
    val activeWheel = when (zone) {
        0 -> grading.shadows
        1 -> grading.midtones
        else -> grading.highlights
    }
    val latestGrading by rememberUpdatedState(grading)
    val latestOnChange by rememberUpdatedState(onChange)
    val latestZone by rememberUpdatedState(zone)

    fun updateActive(w: ColorWheel) {
        val g = latestGrading
        latestOnChange(
            when (latestZone) {
                0 -> g.copy(shadows = w)
                1 -> g.copy(midtones = w)
                else -> g.copy(highlights = w)
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .glass(shape = RoundedCornerShape(16.dp), tint = GlassTint.CONTROL, rimAlpha = 0.24f)
            .padding(12.dp),
    ) {
        // Zone tabs + Reset
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ZoneTab(
                label = stringResource(R.string.grading_shadows),
                selected = zone == 0,
                dotColor = wheelPreviewColor(grading.shadows),
                onClick = { zone = 0 },
            )
            ZoneTab(
                label = stringResource(R.string.grading_midtones),
                selected = zone == 1,
                dotColor = wheelPreviewColor(grading.midtones),
                onClick = { zone = 1 },
            )
            ZoneTab(
                label = stringResource(R.string.grading_highlights),
                selected = zone == 2,
                dotColor = wheelPreviewColor(grading.highlights),
                onClick = { zone = 2 },
            )
            Spacer(Modifier.weight(1f))
            AnimatedVisibility(
                visible = !grading.isIdentity || kotlin.math.abs(grading.balance) >= 0.004f,
                enter = fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
                exit = fadeOut(tween(130)),
            ) {
                Text(
                    text = stringResource(R.string.adjust_reset),
                    color = FlowTextDim,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 8.sp,
                    letterSpacing = 0.8.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onChange(ColorGrading()) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InteractiveWheel(
                wheel = activeWheel,
                onChange = ::updateActive,
                modifier = Modifier.size(116.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${activeWheel.hue.toInt()}° · ${(activeWheel.sat * 100).toInt()}%",
                    color = if (activeWheel.isNeutral) FlowTextDim else FlowCream,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.grading_wheel_hint),
                    color = FlowTextDim.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 8.sp,
                    lineHeight = 11.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.grading_balance),
                        color = if (kotlin.math.abs(grading.balance) > 0.004f) FlowCream else FlowTextDim,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = {
                                latestOnChange(latestGrading.copy(balance = 0f))
                            })
                        },
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "${(grading.balance * 100).toInt()}",
                        color = FlowCream,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        textAlign = TextAlign.End,
                    )
                }
                Slider(
                    value = grading.balance,
                    onValueChange = { onChange(grading.copy(balance = it)) },
                    valueRange = -1f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = FlowCream,
                        activeTrackColor = FlowCream.copy(alpha = 0.85f),
                        inactiveTrackColor = FlowLine,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ZoneTab(
    label: String,
    selected: Boolean,
    dotColor: Color?,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) FlowCream else Color.Transparent,
        animationSpec = LiquidMotion.expandSpec(),
        label = "gradingZoneBg",
    )
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, if (selected) FlowCream else FlowLine.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }
        Text(
            text = label,
            color = if (selected) Color.Black else FlowTextDim,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            letterSpacing = 0.6.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun InteractiveWheel(
    wheel: ColorWheel,
    onChange: (ColorWheel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnChange by rememberUpdatedState(onChange)

    fun pointToWheel(pos: Offset, width: Int, height: Int): ColorWheel {
        val cx = width / 2f
        val cy = height / 2f
        val radius = (minOf(width, height) / 2f - 6f).coerceAtLeast(1f)
        val dx = pos.x - cx
        val dy = pos.y - cy
        val sat = (hypot(dx, dy) / radius).coerceIn(0f, 1f)
        if (sat < 0.04f) return ColorWheel(0f, 0f)
        var deg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
        if (deg < 0f) deg += 360f
        return ColorWheel(hue = deg, sat = sat)
    }

    val latestWheel by rememberUpdatedState(wheel)

    Box(
        modifier = modifier
            .clip(CircleShape)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { latestOnChange(ColorWheel()) },
                    onTap = { pos -> latestOnChange(pointToWheel(pos, size.width, size.height)) },
                )
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    latestOnChange(pointToWheel(change.position, size.width, size.height))
                }
            }
            .drawWithCache {
                val radius = (size.minDimension / 2f - 4.dp.toPx()).coerceAtLeast(1f)
                val center = Offset(size.width / 2f, size.height / 2f)
                // Cached once per size change: zero Brush/Stroke allocations while dragging.
                val sweepBrush = Brush.sweepGradient(WHEEL_SPECTRUM, center = center)
                val darkWashBrush = Brush.radialGradient(
                    colors = listOf(Color(0xE6141416), Color(0x66141416), Color.Transparent),
                    center = center,
                    radius = radius,
                )
                val ringStroke = Stroke(width = 3.dp.toPx())
                val handleLineWidth = 1.5.dp.toPx()
                val handleRadius = 6.dp.toPx()
                val handleStroke = Stroke(width = 1.5.dp.toPx())
                val crosshairColor = FlowLine.copy(alpha = 0.7f)

                onDrawBehind {
                    val cur = latestWheel
                    // Subtle dark studio interior with gentle spectral wash
                    drawCircle(
                        brush = sweepBrush,
                        radius = radius,
                        center = center,
                        alpha = 0.24f,
                    )
                    drawCircle(
                        brush = darkWashBrush,
                        radius = radius,
                        center = center,
                    )
                    // Outer hue ring
                    drawCircle(
                        brush = sweepBrush,
                        radius = radius,
                        center = center,
                        style = ringStroke,
                    )
                    // Center crosshairs
                    drawLine(
                        color = crosshairColor,
                        start = Offset(center.x - radius * 0.72f, center.y),
                        end = Offset(center.x + radius * 0.72f, center.y),
                        strokeWidth = 1f,
                    )
                    drawLine(
                        color = crosshairColor,
                        start = Offset(center.x, center.y - radius * 0.72f),
                        end = Offset(center.x, center.y + radius * 0.72f),
                        strokeWidth = 1f,
                    )

                    val rad = Math.toRadians(cur.hue.toDouble())
                    val dist = cur.sat.coerceIn(0f, 1f) * radius
                    val handle = Offset(
                        center.x + (cos(rad) * dist).toFloat(),
                        center.y + (sin(rad) * dist).toFloat(),
                    )
                    val dotTint = wheelPreviewColor(cur) ?: FlowCream

                    if (!cur.isNeutral) {
                        drawLine(
                            color = dotTint.copy(alpha = 0.7f),
                            start = center,
                            end = handle,
                            strokeWidth = handleLineWidth,
                        )
                    }
                    drawCircle(color = dotTint, radius = handleRadius, center = handle)
                    drawCircle(
                        color = Color.White,
                        radius = handleRadius,
                        center = handle,
                        style = handleStroke,
                    )
                }
            },
    )
}

private fun wheelPreviewColor(wheel: ColorWheel): Color? {
    if (wheel.isNeutral) return null
    val h = ((wheel.hue % 360f) + 360f) % 360f
    val s = (0.35f + wheel.sat.coerceIn(0f, 1f) * 0.65f).coerceIn(0f, 1f)
    return Color.hsv(h, s, 0.96f)
}
