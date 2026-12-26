/**
 * Flow — Curves and Border panels, plus the brush-mask controls.
 */

package com.zyon.flow.ui

import com.zyon.flow.R

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.edit.Border
import com.zyon.flow.edit.Curve
import com.zyon.flow.edit.CurveLibrary
import com.zyon.flow.edit.CurvePoint
import com.zyon.flow.edit.CurvePreset
import com.zyon.flow.edit.Curves
import com.zyon.flow.edit.ExifInfo
import com.zyon.flow.edit.FrameStyle
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowMono
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.glass
import com.zyon.flow.ui.theme.glassControl

private val CHANNELS = listOf("RGB", "R", "G", "B")

/** Cap on user-placed control points. Past this the curve stops responding. */
private const val MAX_CURVE_POINTS = 10

/** Minimum horizontal distance between neighbouring points, in 0..1 units. */
private const val CURVE_MIN_GAP = 0.012f

@Composable
fun CurvesPanel(
    curves: Curves,
    presets: List<CurvePreset>,
    modifier: Modifier = Modifier,
    onChange: (Curves) -> Unit,
    onSavePreset: () -> Unit,
    onApplyPreset: (CurvePreset) -> Unit,
    onDeletePreset: (CurvePreset) -> Unit,
) {
    var channel by remember { mutableIntStateOf(0) }
    val active = when (channel) {
        1 -> curves.red
        2 -> curves.green
        3 -> curves.blue
        else -> curves.master
    }

    fun commit(c: Curve) {
        onChange(
            when (channel) {
                1 -> curves.copy(red = c)
                2 -> curves.copy(green = c)
                3 -> curves.copy(blue = c)
                else -> curves.copy(master = c)
            },
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .verticalScroll(rememberScrollState())
            .padding(top = 8.dp, bottom = 8.dp),
    ) {
        // channel chips
        val builtInNames = remember { CurveLibrary.BuiltIn.mapTo(HashSet()) { it.name } }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(CHANNELS, key = { it }) { name ->
                val idx = CHANNELS.indexOf(name)
                val selected = idx == channel
                val channelCurve = when (idx) {
                    1 -> curves.red
                    2 -> curves.green
                    3 -> curves.blue
                    else -> curves.master
                }
                val hasEdit = !channelCurve.isIdentity
                val tint = when (name) {
                    "R" -> Color(0xFFFF6B6B)
                    "G" -> Color(0xFF7BE495)
                    "B" -> Color(0xFF6BB6FF)
                    else -> FlowCream
                }
                val chipBg by animateColorAsState(
                    targetValue = if (selected) FlowElevated else Color.Transparent,
                    animationSpec = LiquidMotion.expandSpec(),
                    label = "curveChannelBg",
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(chipBg)
                        .border(
                            1.dp,
                            if (selected) tint else FlowLine.copy(alpha = 0.7f),
                            RoundedCornerShape(999.dp),
                        )
                        .clickable { channel = idx }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 1.sp,
                        fontSize = 9.sp,
                        color = if (selected) tint else FlowTextDim,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    if (hasEdit) {
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(tint),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        CurveEditor(
            curve = active,
            tint = when (channel) {
                1 -> Color(0xFFFF6B6B)
                2 -> Color(0xFF7BE495)
                3 -> Color(0xFF6BB6FF)
                else -> FlowCream
            },
            onCommit = ::commit,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .height(170.dp),
        )

        Spacer(Modifier.height(6.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "__save_set") {
                SmallChip(stringResource(R.string.curves_save_set)) { onSavePreset() }
            }
            itemsIndexed(presets, key = { idx, p -> "${idx}_${p.name}" }) { _, preset ->
                val isUserPreset = preset.name !in builtInNames
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(FlowElevated)
                        .border(1.dp, FlowLine, RoundedCornerShape(8.dp))
                        .clickable { onApplyPreset(preset) }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = preset.name,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                        letterSpacing = 0.6.sp,
                        color = FlowText,
                    )
                    if (isUserPreset) {
                        Text(
                            text = "✕",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 8.sp,
                            color = FlowTextDim,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onDeletePreset(preset) }
                                .padding(horizontal = 2.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SmallChip(stringResource(R.string.curves_reset)) { commit(Curve()) }
            SmallChip(stringResource(R.string.curves_reset_all)) { onChange(Curves()) }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun CurveEditor(
    curve: Curve,
    tint: Color,
    onCommit: (Curve) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragIndex by remember(tint) { mutableIntStateOf(-1) }
    var points by remember(curve) { mutableStateOf(curve.points) }
    val latestOnCommit by rememberUpdatedState(onCommit)

    fun toNorm(off: Offset, width: Int, height: Int): Pair<Float, Float>? {
        if (width <= 2 || height <= 2) return null
        val pad = minOf(width, height) * 0.06f
        val w = (width - pad * 2f).coerceAtLeast(1f)
        val h = (height - pad * 2f).coerceAtLeast(1f)
        val nx = ((off.x - pad) / w).coerceIn(0f, 1f)
        val ny = (1f - (off.y - pad) / h).coerceIn(0f, 1f)
        return nx to ny
    }

    fun startOrPick(px: Float, py: Float) {
        val list = points.toMutableList()
        if (list.isEmpty()) return
        // Prefer grabbing an existing control point if the touch is close to one.
        var bestIdx = -1
        var bestDist = Float.MAX_VALUE
        list.forEachIndexed { idx, p ->
            val d = kotlin.math.hypot(p.x - px, p.y - py)
            if (d < 0.09f && d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
        if (bestIdx >= 0) {
            dragIndex = bestIdx
        } else {
            dragIndex = -1
        }
    }

    fun moveTo(x: Float, y: Float) {
        val px = x.coerceIn(0f, 1f)
        val py = y.coerceIn(0f, 1f)
        val list = points.toMutableList()
        if (list.isEmpty()) return

        // The curve may have been replaced (reset, preset, another channel)
        // while a drag was in flight, which leaves dragIndex out of range and
        // would throw on list[dragIndex].
        if (dragIndex !in list.indices) dragIndex = -1

        if (dragIndex < 0) {
            if (list.size >= MAX_CURVE_POINTS) return
            list.add(CurvePoint(px, py))
            list.sortBy { it.x }
            // pick the point we just inserted by position, not by float equality
            dragIndex = list.indexOfLast { it.x <= px }.coerceIn(0, list.lastIndex)
        } else {
            if (dragIndex == 0 || dragIndex == list.lastIndex) {
                list[dragIndex] = list[dragIndex].copy(y = py)
            } else {
                val lo = list[dragIndex - 1].x + CURVE_MIN_GAP
                val hi = list[dragIndex + 1].x - CURVE_MIN_GAP
                // lo can be greater than hi when two neighbouring points sit
                // almost on top of each other. Float.coerceIn throws on an
                // empty range, so pick the midpoint instead.
                val nx = if (lo <= hi) px.coerceIn(lo, hi) else (lo + hi) * 0.5f
                list[dragIndex] = CurvePoint(nx.coerceIn(0f, 1f), py)
            }
        }
        points = list
        latestOnCommit(Curve(list))
    }

    Box(
        modifier = modifier
            .glass(shape = RoundedCornerShape(14.dp), tint = GlassTint.CONTROL, rimAlpha = 0.24f)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { off ->
                        val (px, py) = toNorm(off, size.width, size.height) ?: return@detectTapGestures
                        val list = points.toMutableList()
                        if (list.size <= 2) return@detectTapGestures
                        var bestIdx = -1
                        var bestDist = Float.MAX_VALUE
                        for (i in 1 until list.lastIndex) {
                            val d = kotlin.math.hypot(list[i].x - px, list[i].y - py)
                            if (d < 0.11f && d < bestDist) {
                                bestDist = d
                                bestIdx = i
                            }
                        }
                        if (bestIdx in 1 until list.lastIndex) {
                            list.removeAt(bestIdx)
                            points = list
                            latestOnCommit(Curve(list))
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { off ->
                        val (px, py) = toNorm(off, size.width, size.height) ?: return@detectDragGestures
                        startOrPick(px, py)
                        moveTo(px, py)
                    },
                    onDrag = { change, _ ->
                        val (px, py) = toNorm(change.position, size.width, size.height) ?: return@detectDragGestures
                        moveTo(px, py)
                    },
                    onDragEnd = { dragIndex = -1 },
                    onDragCancel = { dragIndex = -1 },
                )
            },
    ) {
        val lut = remember(curve) { curve.lut() }
        val gridColor = FlowTextDim.copy(alpha = 0.18f)
        val diagColor = FlowTextDim.copy(alpha = 0.25f)
        val outlineColor = Color.Black.copy(alpha = 0.55f)
        Box(
            Modifier
                .fillMaxSize()
                .drawWithCache {
                    val pad = size.minDimension * 0.06f
                    val w = size.width - pad * 2
                    val h = size.height - pad * 2
                    val path = Path()
                    for (i in 0..255) {
                        val x = pad + w * (i / 255f)
                        val y = pad + h * (1f - lut[i] / 255f)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    val curveStroke = Stroke(width = 2.2f)
                    val pointOutlineStroke = Stroke(width = 1.2f)

                    onDrawBehind {
                        // grid
                        for (i in 0..4) {
                            val x = pad + w * i / 4f
                            val y = pad + h * i / 4f
                            drawLine(gridColor, Offset(x, pad), Offset(x, pad + h), strokeWidth = 1f)
                            drawLine(gridColor, Offset(pad, y), Offset(pad + w, y), strokeWidth = 1f)
                        }
                        // identity diagonal
                        drawLine(
                            diagColor,
                            Offset(pad, pad + h),
                            Offset(pad + w, pad),
                            strokeWidth = 1f,
                        )
                        // curve
                        drawPath(path, tint, style = curveStroke)
                        // control points
                        curve.points.forEach { p ->
                            val pt = Offset(pad + w * p.x, pad + h * (1f - p.y))
                            drawCircle(color = tint, radius = 4.5f, center = pt)
                            drawCircle(
                                color = outlineColor,
                                radius = 4.5f,
                                center = pt,
                                style = pointOutlineStroke,
                            )
                        }
                    }
                },
        )
    }
}

@Composable
fun BorderPanel(
    border: Border,
    modifier: Modifier = Modifier,
    onChange: (Border) -> Unit,
    exifInfo: ExifInfo? = null,
    activeLutName: String? = null,
) {
    val latestBorder by rememberUpdatedState(border)
    val latestOnChange by rememberUpdatedState(onChange)
    val isExifFrame = border.frameStyle == FrameStyle.EXIF_LIGHT ||
        border.frameStyle == FrameStyle.EXIF_DARK ||
        border.frameStyle == FrameStyle.FILM_STRIP

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .verticalScroll(rememberScrollState())
            .padding(top = 10.dp, bottom = 8.dp),
    ) {
        // ---- frame style selector
        Text(
            text = stringResource(R.string.v19_frame_style_title),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            letterSpacing = 1.2.sp,
            color = FlowTextDim,
            modifier = Modifier.padding(start = 20.dp, bottom = 6.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(FrameStyle.entries, key = { it.id }) { style ->
                val selected = border.frameStyle == style
                val label = when (style) {
                    FrameStyle.NONE -> stringResource(R.string.v19_frame_none)
                    FrameStyle.CLEAN -> stringResource(R.string.v19_frame_clean)
                    FrameStyle.EXIF_LIGHT -> stringResource(R.string.v19_frame_exif_light)
                    FrameStyle.EXIF_DARK -> stringResource(R.string.v19_frame_exif_dark)
                    FrameStyle.FILM_STRIP -> stringResource(R.string.v19_frame_film)
                }
                val bg by animateColorAsState(
                    targetValue = if (selected) FlowCream else FlowElevated.copy(alpha = 0.85f),
                    animationSpec = LiquidMotion.expandSpec(),
                    label = "frameStyleChipBg",
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(bg)
                        .border(
                            1.dp,
                            if (selected) FlowCream else FlowLine.copy(alpha = 0.7f),
                            RoundedCornerShape(999.dp),
                        )
                        .clickable { onChange(border.copy(frameStyle = style)) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        letterSpacing = 0.5.sp,
                        color = if (selected) Color.Black else FlowText,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }

        // ---- clean border controls (width, radius, colour)
        AnimatedVisibility(
            visible = border.frameStyle == FrameStyle.CLEAN,
            enter = expandVertically(LiquidMotion.expandSpec()) +
                fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = shrinkVertically(LiquidMotion.collapseSpec()) +
                fadeOut(tween(130)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.border_width),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        letterSpacing = 1.2.sp,
                        color = if (border.width > 0.001f) FlowCream else FlowTextDim,
                        modifier = Modifier
                            .width(70.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { latestOnChange(latestBorder.copy(width = 0f)) })
                            },
                    )
                    androidx.compose.material3.Slider(
                        value = border.width,
                        onValueChange = { onChange(border.copy(width = it)) },
                        valueRange = 0f..0.10f,
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = FlowCream,
                            activeTrackColor = FlowCream.copy(alpha = 0.85f),
                            inactiveTrackColor = FlowLine,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(border.width * 1000).toInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = FlowCream,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .width(34.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { latestOnChange(latestBorder.copy(width = 0f)) })
                            },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.border_radius),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        letterSpacing = 1.2.sp,
                        color = if (border.rounded > 0.001f) FlowCream else FlowTextDim,
                        modifier = Modifier
                            .width(70.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { latestOnChange(latestBorder.copy(rounded = 0f)) })
                            },
                    )
                    androidx.compose.material3.Slider(
                        value = border.rounded,
                        onValueChange = { onChange(border.copy(rounded = it)) },
                        valueRange = 0f..0.30f,
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = FlowCream,
                            activeTrackColor = FlowCream.copy(alpha = 0.85f),
                            inactiveTrackColor = FlowLine,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(border.rounded * 100).toInt()}",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = FlowCream,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .width(34.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { latestOnChange(latestBorder.copy(rounded = 0f)) })
                            },
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = stringResource(R.string.border_colour),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    letterSpacing = 1.2.sp,
                    color = FlowTextDim,
                    modifier = Modifier.padding(start = 20.dp, bottom = 6.dp),
                )
                val borderPalette = remember { Border.Palette.toList() }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(borderPalette, key = { it }) { c ->
                        val selected = border.color == c
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(c))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) FlowCream else FlowLine,
                                    shape = CircleShape,
                                )
                                .clickable { onChange(border.copy(color = c)) },
                        )
                    }
                }
            }
        }

        // ---- EXIF / Film frame controls (Show LUT name toggle + metadata preview)
        AnimatedVisibility(
            visible = isExifFrame,
            enter = expandVertically(LiquidMotion.expandSpec()) +
                fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = shrinkVertically(LiquidMotion.collapseSpec()) +
                fadeOut(tween(130)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Show LUT name toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glassControl(
                            shape = RoundedCornerShape(12.dp),
                            tint = if (border.showLutName) GlassTint.ACTIVE else GlassTint.CONTROL,
                        )
                        .then(
                            if (border.showLutName) {
                                Modifier.border(
                                    1.dp,
                                    FlowCream.copy(alpha = 0.55f),
                                    RoundedCornerShape(12.dp),
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clickable { onChange(border.copy(showLutName = !border.showLutName)) }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.v19_frame_show_lut),
                            color = if (border.showLutName) FlowCream else FlowText,
                            style = MaterialTheme.typography.labelMedium,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = activeLutName?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.v19_frame_show_lut_hint),
                            color = FlowTextDim,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 8.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (border.showLutName) {
                                    FlowCream.copy(alpha = 0.22f)
                                } else {
                                    FlowLine.copy(alpha = 0.45f)
                                },
                            )
                            .border(
                                0.75.dp,
                                if (border.showLutName) FlowCream.copy(alpha = 0.65f) else FlowLine,
                                CircleShape,
                            )
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = if (border.showLutName) "ON" else "OFF",
                            color = if (border.showLutName) FlowCream else FlowTextDim,
                            fontFamily = FlowMono,
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // Compact EXIF metadata preview line
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .glass(shape = RoundedCornerShape(12.dp), tint = GlassTint.PANEL, rimAlpha = 0.18f)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.v19_frame_meta_title),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 7.5.sp,
                        letterSpacing = 1.2.sp,
                        color = FlowTextDim.copy(alpha = 0.75f),
                    )
                    if (exifInfo == null || exifInfo.isEmpty) {
                        Text(
                            text = stringResource(R.string.v19_frame_no_exif),
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 9.sp,
                            color = FlowTextDim.copy(alpha = 0.75f),
                        )
                    } else {
                        val headerLine = listOf(exifInfo.camera, exifInfo.lens)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        val detailLine = listOf(exifInfo.settings, exifInfo.date)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                        if (headerLine.isNotBlank()) {
                            Text(
                                text = headerLine,
                                color = FlowText,
                                style = MaterialTheme.typography.labelMedium,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (detailLine.isNotBlank()) {
                            Text(
                                text = detailLine,
                                color = FlowCream.copy(alpha = 0.82f),
                                fontFamily = FlowMono,
                                fontSize = 8.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .glassControl(shape = RoundedCornerShape(999.dp), tint = GlassTint.CONTROL)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            letterSpacing = 0.8.sp,
            color = FlowText,
        )
    }
}

/** Brush controls shown inside the Efeitos tab, with target selector (Effect / Adjust / Both). */
@Composable
fun MaskControls(
    useMask: Boolean,
    brushing: Boolean,
    maskTarget: com.zyon.flow.edit.MaskTarget = com.zyon.flow.edit.MaskTarget.EFFECT,
    onToggleMask: () -> Unit,
    onToggleBrush: () -> Unit,
    onTargetChange: (com.zyon.flow.edit.MaskTarget) -> Unit = {},
    onClear: () -> Unit,
    onInvert: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.effects_mask),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                letterSpacing = 1.2.sp,
                color = FlowTextDim,
                modifier = Modifier.width(40.dp),
            )
            MaskChip(
                if (useMask) stringResource(R.string.effects_mask_on) else stringResource(R.string.effects_mask_off),
                active = useMask,
                onClick = onToggleMask,
            )
            MaskChip(
                if (brushing) stringResource(R.string.effects_painting) else stringResource(R.string.effects_brush),
                active = brushing,
                onClick = onToggleBrush,
            )
            MaskChip(stringResource(R.string.effects_clear), active = false, onClick = onClear)
            MaskChip(stringResource(R.string.effects_invert), active = false, onClick = onInvert)
        }
        AnimatedVisibility(
            visible = useMask,
            enter = expandVertically(LiquidMotion.expandSpec()) +
                fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = shrinkVertically(LiquidMotion.collapseSpec()) +
                fadeOut(tween(130)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.mask_target_label),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 8.sp,
                    letterSpacing = 1.sp,
                    color = FlowTextDim,
                    modifier = Modifier.width(40.dp),
                )
                MaskChip(
                    stringResource(R.string.mask_target_effect),
                    active = maskTarget == com.zyon.flow.edit.MaskTarget.EFFECT,
                    onClick = { onTargetChange(com.zyon.flow.edit.MaskTarget.EFFECT) },
                )
                MaskChip(
                    stringResource(R.string.mask_target_adjust),
                    active = maskTarget == com.zyon.flow.edit.MaskTarget.ADJUSTMENTS,
                    onClick = { onTargetChange(com.zyon.flow.edit.MaskTarget.ADJUSTMENTS) },
                )
                MaskChip(
                    stringResource(R.string.mask_target_both),
                    active = maskTarget == com.zyon.flow.edit.MaskTarget.BOTH,
                    onClick = { onTargetChange(com.zyon.flow.edit.MaskTarget.BOTH) },
                )
            }
        }
    }
}

@Composable
private fun MaskChip(label: String, active: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        targetValue = if (active) FlowCream else FlowElevated.copy(alpha = 0.85f),
        animationSpec = LiquidMotion.expandSpec(),
        label = "maskChipBg",
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, if (active) FlowCream else FlowLine.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            letterSpacing = 0.6.sp,
            color = if (active) Color.Black else FlowTextDim,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
