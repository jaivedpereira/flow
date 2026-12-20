/**
 * Flow — bottom panels: crop/transform, recipes, live histogram.
 */

package com.zyon.flow.ui

import com.zyon.flow.R

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import android.graphics.Bitmap
import com.zyon.flow.edit.ImageOps
import com.zyon.flow.ui.theme.glassControl
import com.zyon.flow.ui.theme.GlassTint
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.edit.CropRatio
import com.zyon.flow.edit.Recipe
import com.zyon.flow.edit.Transform
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim

/** Small text action used in panel headers. */
@Composable
private fun MiniAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .glassControl(
                shape = RoundedCornerShape(8.dp),
                tint = if (enabled) GlassTint.CONTROL else GlassTint.PANEL,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = if (enabled) FlowText else FlowTextDim.copy(alpha = 0.5f),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            letterSpacing = 0.4.sp,
        )
    }
}

/** Compact RGB + luminance histogram, drawn as overlaid translucent curves. */
@Composable
fun Histogram(
    bins: IntArray?,
    /** (shadow fraction, highlight fraction). Null hides the markers. */
    clipping: Pair<Float, Float>? = null,
    modifier: Modifier = Modifier,
    rgb: RgbHistogram? = null,
) {
    val luma = rgb?.luma ?: bins
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .background(FlowElevated, RoundedCornerShape(8.dp))
            .border(1.dp, FlowLine, RoundedCornerShape(8.dp)),
    ) {
        if (luma != null && luma.isNotEmpty()) {
            Canvas(Modifier.fillMaxWidth().height(58.dp).padding(6.dp)) {
                // Subtle quarter-tone guides (25%, 50%, 75%)
                val guideColor = FlowLine.copy(alpha = 0.45f)
                for (q in 1..3) {
                    val gx = size.width * (q / 4f)
                    drawLine(
                        color = guideColor,
                        start = Offset(gx, 0f),
                        end = Offset(gx, size.height),
                        strokeWidth = 1f,
                    )
                }

                fun interiorPeak(arr: IntArray): Int {
                    if (arr.size <= 4) return arr.maxOfOrNull { it } ?: 1
                    var m = 0
                    for (i in 2 until arr.size - 2) {
                        if (arr[i] > m) m = arr[i]
                    }
                    return if (m > 0) m else (arr.maxOfOrNull { it } ?: 1)
                }

                fun drawChannel(
                    arr: IntArray,
                    peak: Int,
                    fillColor: Color,
                    strokeColor: Color,
                    strokeWidth: Float,
                ) {
                    if (arr.size < 2) return
                    val denom = peak.coerceAtLeast(1).toFloat()
                    val fillPath = Path()
                    val linePath = Path()
                    fillPath.moveTo(0f, size.height)
                    val lastIdx = (arr.size - 1).toFloat()
                    for (i in arr.indices) {
                        val x = size.width * (i / lastIdx)
                        val norm = (arr[i] / denom).coerceIn(0f, 1f)
                        val y = size.height - norm * size.height
                        fillPath.lineTo(x, y)
                        if (i == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
                    }
                    fillPath.lineTo(size.width, size.height)
                    fillPath.close()
                    drawPath(fillPath, fillColor)
                    drawPath(linePath, strokeColor, style = Stroke(width = strokeWidth))
                }

                if (rgb != null) {
                    val rgbPeak = maxOf(
                        interiorPeak(rgb.r),
                        interiorPeak(rgb.g),
                        interiorPeak(rgb.b),
                    ).coerceAtLeast(1)
                    drawChannel(
                        rgb.r, rgbPeak,
                        Color(0xFFFF5A5F).copy(alpha = 0.20f),
                        Color(0xFFFF5A5F).copy(alpha = 0.72f),
                        1.2f,
                    )
                    drawChannel(
                        rgb.g, rgbPeak,
                        Color(0xFF4CD97B).copy(alpha = 0.18f),
                        Color(0xFF4CD97B).copy(alpha = 0.68f),
                        1.2f,
                    )
                    drawChannel(
                        rgb.b, rgbPeak,
                        Color(0xFF5AA8FF).copy(alpha = 0.20f),
                        Color(0xFF5AA8FF).copy(alpha = 0.72f),
                        1.2f,
                    )
                    val lumaPeak = interiorPeak(rgb.luma).coerceAtLeast(1)
                    drawChannel(
                        rgb.luma, lumaPeak,
                        FlowCream.copy(alpha = 0.15f),
                        FlowCream.copy(alpha = 0.85f),
                        1.5f,
                    )
                } else {
                    val lumaPeak = interiorPeak(luma).coerceAtLeast(1)
                    drawChannel(
                        luma, lumaPeak,
                        FlowCream.copy(alpha = 0.28f),
                        FlowCream.copy(alpha = 0.85f),
                        1.6f,
                    )
                }

                // Clipping markers: a red bar on the right when highlights are
                // blown, a blue bar on the left when shadows are crushed. Width
                // scales with how much of the frame is affected, so it is a
                // readout rather than a yes/no light.
                val clip = clipping ?: rgb?.let { it.clipDark to it.clipBright }
                if (clip != null) {
                    val (dark, bright) = clip
                    if (dark > 0.001f) {
                        drawRect(
                            color = Color(0xFF4A7BD0),
                            topLeft = Offset(0f, 0f),
                            size = androidx.compose.ui.geometry.Size(size.width * dark.coerceIn(0f, 1f), 3.5f),
                        )
                    }
                    if (bright > 0.001f) {
                        drawRect(
                            color = Color(0xFFE04B4B),
                            topLeft = Offset(size.width * (1f - bright.coerceIn(0f, 1f)), 0f),
                            size = androidx.compose.ui.geometry.Size(size.width * bright.coerceIn(0f, 1f), 3.5f),
                        )
                    }
                }
            }
        } else {
            Text(
                text = stringResource(R.string.histogram),
                style = MaterialTheme.typography.labelSmall,
                color = FlowTextDim,
                letterSpacing = 2.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/** Crop aspect + rotation + mirror + straighten. */
@Composable
fun CropPanel(
    transform: Transform,
    modifier: Modifier = Modifier,
    onChange: (Transform) -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .verticalScroll(rememberScrollState())
            .padding(top = 10.dp, bottom = 10.dp),
    ) {
        Text(
            text = stringResource(R.string.crop_ratio),
            style = MaterialTheme.typography.labelSmall,
            color = FlowTextDim,
            letterSpacing = 2.sp,
            modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(CropRatio.entries.toList()) { ratio ->
                val selected = (ratio.ratio == null && transform.aspect == null) ||
                    (ratio.ratio != null && transform.aspect == ratio.ratio)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) FlowCream else FlowElevated)
                        .border(1.dp, if (selected) FlowCream else FlowLine, RoundedCornerShape(10.dp))
                        .clickable { onChange(transform.copy(aspect = ratio.ratio)) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = ratio.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) Color.Black else FlowText,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.crop_transform),
            style = MaterialTheme.typography.labelSmall,
            color = FlowTextDim,
            letterSpacing = 2.sp,
            modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ActionChip(stringResource(R.string.crop_rotate)) {
                onChange(transform.copy(rotation = (transform.rotation + 90) % 360))
            }
            ActionChip(stringResource(R.string.crop_mirror)) {
                onChange(transform.copy(flipH = !transform.flipH))
            }
            ActionChip(stringResource(R.string.crop_reset)) {
                onChange(Transform())
            }
        }

        Spacer(Modifier.height(12.dp))
        val latestTransform by rememberUpdatedState(transform)
        val latestOnChange by rememberUpdatedState(onChange)
        val straightenActive = kotlin.math.abs(transform.straighten) > 0.05f
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.crop_straighten),
                style = MaterialTheme.typography.labelSmall,
                color = if (straightenActive) FlowCream else FlowTextDim,
                modifier = Modifier
                    .width(96.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { latestOnChange(latestTransform.copy(straighten = 0f)) })
                    },
            )
            androidx.compose.material3.Slider(
                value = transform.straighten,
                onValueChange = { onChange(transform.copy(straighten = it)) },
                valueRange = -15f..15f,
                colors = androidx.compose.material3.SliderDefaults.colors(
                    thumbColor = FlowCream,
                    activeTrackColor = FlowCream.copy(alpha = 0.7f),
                    inactiveTrackColor = FlowLine,
                ),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${transform.straighten.toInt()}°",
                style = MaterialTheme.typography.labelSmall,
                color = if (straightenActive) FlowCream else FlowTextDim,
                textAlign = TextAlign.End,
                modifier = Modifier
                    .width(38.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = { latestOnChange(latestTransform.copy(straighten = 0f)) })
                    },
            )
        }

        // Keystone correction. Two axes is enough for the common cases: a
        // building shot from below, and a frame taken off-axis.
        PerspRow(
            label = stringResource(R.string.crop_persp_v),
            value = transform.perspectiveV,
        ) { onChange(transform.copy(perspectiveV = it)) }
        PerspRow(
            label = stringResource(R.string.crop_persp_h),
            value = transform.perspectiveH,
        ) { onChange(transform.copy(perspectiveH = it)) }
    }
}

@Composable
private fun PerspRow(label: String, value: Float, onChange: (Float) -> Unit) {
    val latestOnChange by rememberUpdatedState(onChange)
    val active = kotlin.math.abs(value) > 0.005f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) FlowCream else FlowTextDim,
            modifier = Modifier
                .width(96.dp)
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { latestOnChange(0f) })
                },
        )
        androidx.compose.material3.Slider(
            value = value,
            onValueChange = onChange,
            valueRange = -1f..1f,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = FlowCream,
                activeTrackColor = FlowCream.copy(alpha = 0.7f),
                inactiveTrackColor = FlowLine,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = (value * 100).toInt().toString(),
            style = MaterialTheme.typography.labelSmall,
            color = if (active) FlowCream else FlowTextDim,
            textAlign = TextAlign.End,
            modifier = Modifier
                .width(38.dp)
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { latestOnChange(0f) })
                },
        )
    }
}

@Composable
private fun ActionChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(FlowElevated)
            .border(1.dp, FlowLine, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = FlowText,
            letterSpacing = 1.2.sp,
        )
    }
}

/** Save the current look as a recipe, or apply a saved one. */
@Composable
fun RecipePanel(
    recipes: List<Recipe>,
    clipboardHasContent: Boolean,
    canExportCube: Boolean = false,
    modifier: Modifier = Modifier,
    onApply: (Recipe) -> Unit,
    onSave: () -> Unit,
    onDelete: (Recipe) -> Unit,
    onCopyLook: () -> Unit,
    onPasteLook: () -> Unit,
    onExportCube: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .verticalScroll(rememberScrollState())
            .padding(top = 10.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.recipe_title),
                style = MaterialTheme.typography.labelSmall,
                color = FlowTextDim,
                letterSpacing = 2.sp,
                modifier = Modifier.weight(1f),
            )
            MiniAction(stringResource(R.string.look_copy), true, onCopyLook)
            Spacer(Modifier.width(6.dp))
            MiniAction(stringResource(R.string.look_paste), clipboardHasContent, onPasteLook)
            if (onExportCube != null) {
                Spacer(Modifier.width(6.dp))
                MiniAction(stringResource(R.string.recipe_export_cube), canExportCube, onExportCube)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(FlowCream)
                    .clickable(onClick = onSave)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.recipe_save),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Black,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (recipes.isEmpty()) {
            Text(
                text = stringResource(R.string.recipe_empty),
                style = MaterialTheme.typography.bodySmall,
                color = FlowTextDim,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(recipes, key = { it.id }) { recipe ->
                    val summary = recipe.summaryNote()
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(96.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 92.dp, height = 74.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(FlowElevated)
                                .border(1.dp, FlowLine, RoundedCornerShape(12.dp))
                                .clickable { onApply(recipe) },
                        ) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = recipe.badgeText(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = FlowCream,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                                if (summary.isNotBlank()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 7.sp,
                                        color = FlowTextDim,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f))
                                    .clickable { onDelete(recipe) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "✕",
                                    color = FlowTextDim,
                                    fontSize = 9.sp,
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = recipe.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = FlowText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/** Per-channel R, G, B and luminance 256-bin histogram plus clipping fractions. */
class RgbHistogram(
    val r: IntArray,
    val g: IntArray,
    val b: IntArray,
    val luma: IntArray,
    val clipDark: Float = 0f,
    val clipBright: Float = 0f,
)

/** Build 256-bin R, G, B + luminance histogram and clipping stats in a single pass. */
fun rgbHistogramOf(pixels: IntArray): RgbHistogram {
    val rBins = IntArray(256)
    val gBins = IntArray(256)
    val bBins = IntArray(256)
    val lumaBins = IntArray(256)
    var dark = 0
    var bright = 0
    for (p in pixels) {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        rBins[r]++
        gBins[g]++
        bBins[b]++
        val lum = ((r * 299 + g * 587 + b * 114) / 1000).coerceIn(0, 255)
        lumaBins[lum]++
        if (r <= 3 && g <= 3 && b <= 3) dark++
        if (r >= 252 && g >= 252 && b >= 252) bright++
    }
    val n = pixels.size.toFloat().coerceAtLeast(1f)
    return RgbHistogram(
        r = rBins,
        g = gBins,
        b = bBins,
        luma = lumaBins,
        clipDark = dark / n,
        clipBright = bright / n,
    )
}

/** Fraction of pixels crushed to black or blown to white, 0..1 each. */
fun clippingOf(src: Bitmap, maxDim: Int = 200): Pair<Float, Float> {
    val small = ImageOps.sampleForHistogram(src, maxDim)
    val w = small.width
    val h = small.height
    val px = IntArray(w * h)
    small.getPixels(px, 0, w, 0, 0, w, h)
    if (small !== src) small.recycle()
    var dark = 0
    var bright = 0
    for (p in px) {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        if (r <= 3 && g <= 3 && b <= 3) dark++
        if (r >= 252 && g >= 252 && b >= 252) bright++
    }
    val n = px.size.toFloat().coerceAtLeast(1f)
    return (dark / n) to (bright / n)
}

fun histogramOf(pixels: IntArray): IntArray {
    val bins = IntArray(256)
    for (p in pixels) {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        val lum = ((r * 299 + g * 587 + b * 114) / 1000).coerceIn(0, 255)
        bins[lum]++
    }
    return bins
}
