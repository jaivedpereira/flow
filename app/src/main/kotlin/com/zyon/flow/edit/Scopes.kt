/**
 * Flow — real-time Waveform and Vectorscope video/photo scopes.
 *
 * Pure-Kotlin pixel analyzer using BT.709 luma/chroma equations (testable on JVM)
 * paired with a compact [ScopeCanvas] composable that shares Flow's darkroom glass chrome.
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.ui.Histogram
import com.zyon.flow.ui.RgbHistogram
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowMono
import com.zyon.flow.ui.theme.FlowOutline
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.glass
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin

enum class ScopeMode {
    HISTOGRAM,
    WAVEFORM,
    VECTORSCOPE,
}

/**
 * Analyzed Waveform + Vectorscope buffers.
 *
 * - [waveform]: `[wfRows * wfCols]` normalized 0..1 density, indexed by `row * wfCols + col`,
 *   where `row == 0` is 0 IRE (black) and `row == wfRows - 1` is 100 IRE (white).
 * - [vectorscope]: `[vsSize * vsSize]` normalized 0..1 BT.709 Cb/Cr chroma density, indexed by
 *   `row * vsSize + col`, where `col` runs left-to-right (`Cb = -0.5..+0.5`) and `row` runs
 *   top-to-bottom (`Cr = +0.5..-0.5`, so Red/skin tones sit in the upper-left quadrant).
 * - [vectorscopeHue]: `[vsSize * vsSize]` dominant opaque ARGB color for each occupied cell.
 */
data class ScopeData(
    val wfCols: Int,
    val wfRows: Int,
    val waveform: FloatArray,
    val vsSize: Int,
    val vectorscope: FloatArray,
    val vectorscopeHue: IntArray,
) {
    fun waveformAt(col: Int, row: Int): Float = waveform[row * wfCols + col]
    fun vectorscopeAt(col: Int, row: Int): Float = vectorscope[row * vsSize + col]

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ScopeData) return false
        return wfCols == other.wfCols &&
            wfRows == other.wfRows &&
            vsSize == other.vsSize &&
            waveform.contentEquals(other.waveform) &&
            vectorscope.contentEquals(other.vectorscope) &&
            vectorscopeHue.contentEquals(other.vectorscopeHue)
    }

    override fun hashCode(): Int {
        var r = wfCols
        r = 31 * r + wfRows
        r = 31 * r + waveform.contentHashCode()
        r = 31 * r + vsSize
        r = 31 * r + vectorscope.contentHashCode()
        r = 31 * r + vectorscopeHue.contentHashCode()
        return r
    }
}

object Scopes {

    /**
     * Compute BT.709 Waveform and Cb/Cr Vectorscope distributions from ARGB pixels.
     * Pure Kotlin — safe to invoke directly in JVM unit tests.
     */
    fun analyze(
        pixels: IntArray,
        width: Int,
        height: Int,
        wfCols: Int = 64,
        wfRows: Int = 32,
        vsSize: Int = 64,
    ): ScopeData {
        val cols = wfCols.coerceAtLeast(1)
        val rows = wfRows.coerceAtLeast(1)
        val vs = vsSize.coerceAtLeast(2)

        val wfOut = FloatArray(cols * rows)
        val vsOut = FloatArray(vs * vs)
        val vsHue = IntArray(vs * vs)

        if (width <= 0 || height <= 0 || pixels.size < width * height) {
            return ScopeData(cols, rows, wfOut, vs, vsOut, vsHue)
        }

        val wfCounts = IntArray(cols * rows)
        val wfColMax = IntArray(cols)
        val vsCounts = IntArray(vs * vs)
        val vsRSum = LongArray(vs * vs)
        val vsGSum = LongArray(vs * vs)
        val vsBSum = LongArray(vs * vs)
        var vsMax = 0

        val inv255 = 1f / 255f
        val wfRowScale = (rows - 1).toFloat()
        val vsScale = (vs - 1).toFloat()

        for (y in 0 until height) {
            val rowOff = y * width
            for (x in 0 until width) {
                val p = pixels[rowOff + x]
                val ri = (p shr 16) and 0xFF
                val gi = (p shr 8) and 0xFF
                val bi = p and 0xFF

                val r = ri * inv255
                val g = gi * inv255
                val b = bi * inv255

                // BT.709 luma & chroma
                val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
                val cb = ((b - luma) / 1.8556f).coerceIn(-0.5f, 0.5f)
                val cr = ((r - luma) / 1.5748f).coerceIn(-0.5f, 0.5f)

                val wCol = (x * cols / width).coerceIn(0, cols - 1)
                val wRow = (luma * wfRowScale + 0.5f).toInt().coerceIn(0, rows - 1)
                val wIdx = wRow * cols + wCol
                val wc = wfCounts[wIdx] + 1
                wfCounts[wIdx] = wc
                if (wc > wfColMax[wCol]) wfColMax[wCol] = wc

                val vCol = ((cb + 0.5f) * vsScale + 0.5f).toInt().coerceIn(0, vs - 1)
                val vRow = ((0.5f - cr) * vsScale + 0.5f).toInt().coerceIn(0, vs - 1)
                val vIdx = vRow * vs + vCol
                val vc = vsCounts[vIdx] + 1
                vsCounts[vIdx] = vc
                if (vc > vsMax) vsMax = vc
                vsRSum[vIdx] += ri.toLong()
                vsGSum[vIdx] += gi.toLong()
                vsBSum[vIdx] += bi.toLong()
            }
        }

        // Log-normalized density keeps faint traces visible while peaking cleanly at 1.0
        for (col in 0 until cols) {
            val maxC = wfColMax[col]
            if (maxC <= 0) continue
            val denom = ln(1.0 + maxC.toDouble()).toFloat().coerceAtLeast(1e-5f)
            for (row in 0 until rows) {
                val idx = row * cols + col
                val c = wfCounts[idx]
                if (c > 0) {
                    wfOut[idx] = (ln(1.0 + c.toDouble()).toFloat() / denom).coerceIn(0f, 1f)
                }
            }
        }

        if (vsMax > 0) {
            val denom = ln(1.0 + vsMax.toDouble()).toFloat().coerceAtLeast(1e-5f)
            for (i in vsCounts.indices) {
                val c = vsCounts[i]
                if (c > 0) {
                    vsOut[i] = (ln(1.0 + c.toDouble()).toFloat() / denom).coerceIn(0f, 1f)
                    val ar = (vsRSum[i] / c).toInt().coerceIn(0, 255)
                    val ag = (vsGSum[i] / c).toInt().coerceIn(0, 255)
                    val ab = (vsBSum[i] / c).toInt().coerceIn(0, 255)
                    vsHue[i] = (0xFF shl 24) or (ar shl 16) or (ag shl 8) or ab
                }
            }
        }

        return ScopeData(cols, rows, wfOut, vs, vsOut, vsHue)
    }

    /** Sample [bitmap] down to ~160px on the long edge and compute [ScopeData] for instant UI speed. */
    fun analyze(
        bitmap: Bitmap,
        maxDim: Int = 160,
        wfCols: Int = 64,
        wfRows: Int = 32,
        vsSize: Int = 64,
    ): ScopeData {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return analyze(IntArray(0), 0, 0, wfCols, wfRows, vsSize)
        }
        val sample = ImageOps.sampleForHistogram(bitmap, maxDim)
        val w = sample.width
        val h = sample.height
        val px = IntArray(w * h)
        sample.getPixels(px, 0, w, 0, 0, w, h)
        if (sample !== bitmap) sample.recycle()
        return analyze(px, w, h, wfCols, wfRows, vsSize)
    }
}

private data class VectorTarget(val label: String, val cb: Float, val cr: Float, val color: Color)

/** Standard BT.709 75%-bar primary/secondary vectorscope target positions. */
private val VectorTargets = listOf(
    VectorTarget("R", -0.1146f * 0.75f, 0.5000f * 0.75f, Color(0xFFFF5A5F)),
    VectorTarget("Y", -0.5000f * 0.75f, 0.0458f * 0.75f, Color(0xFFF5D76E)),
    VectorTarget("G", -0.3854f * 0.75f, -0.4542f * 0.75f, Color(0xFF4CD97B)),
    VectorTarget("C", 0.1146f * 0.75f, -0.5000f * 0.75f, Color(0xFF5CE1E6)),
    VectorTarget("B", 0.5000f * 0.75f, -0.0458f * 0.75f, Color(0xFF5AA8FF)),
    VectorTarget("M", 0.3854f * 0.75f, 0.4542f * 0.75f, Color(0xFFE879F9)),
)

/**
 * Compact darkroom scope view switching cleanly between RGB Histogram,
 * BT.709 Luma Waveform (with IRE graticules), and Cb/Cr Vectorscope
 * (with ~123° skin-tone I-line and R/G/B/C/M/Y targets).
 */
@Composable
fun ScopeCanvas(
    mode: ScopeMode,
    hist: RgbHistogram? = null,
    scopeData: ScopeData? = null,
    modifier: Modifier = Modifier,
) {
    if (mode == ScopeMode.HISTOGRAM) {
        Histogram(
            bins = hist?.luma,
            rgb = hist,
            modifier = modifier,
        )
        return
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 96.dp)
            .glass(shape = RoundedCornerShape(12.dp), tint = GlassTint.CONTROL, rimAlpha = 0.22f),
    ) {
        when (mode) {
            ScopeMode.WAVEFORM -> WaveformView(scopeData)
            ScopeMode.VECTORSCOPE -> VectorscopeView(scopeData)
            ScopeMode.HISTOGRAM -> Unit
        }
    }
}

@Composable
private fun WaveformView(data: ScopeData?) {
    Box(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            // Subtle IRE graticule lines at 0, 25, 50, 75, 100 IRE
            val guideColor = FlowLine.copy(alpha = 0.38f)
            val midColor = FlowLine.copy(alpha = 0.60f)
            for (step in 0..4) {
                val y = h * (1f - step / 4f)
                drawLine(
                    color = if (step == 2) midColor else guideColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = if (step == 2) 1.2f else 0.8f,
                )
            }

            if (data == null || data.wfCols <= 0 || data.wfRows <= 0) return@Canvas

            val cellW = w / data.wfCols.toFloat()
            val cellH = h / data.wfRows.toFloat()
            val phosphorBase = Color(0xFF9EE8BE)

            for (row in 0 until data.wfRows) {
                val y = h - (row + 1) * cellH
                val rowOff = row * data.wfCols
                for (col in 0 until data.wfCols) {
                    val v = data.waveform[rowOff + col]
                    if (v <= 0.02f) continue
                    val alpha = (0.18f + v * 0.82f).coerceIn(0f, 1f)
                    val color = if (v > 0.72f) {
                        FlowCream.copy(alpha = alpha)
                    } else {
                        phosphorBase.copy(alpha = alpha * 0.92f)
                    }
                    drawRect(
                        color = color,
                        topLeft = Offset(col * cellW, y),
                        size = Size(cellW + 0.6f, cellH + 0.6f),
                    )
                }
            }
        }

        Text(
            text = "100",
            color = FlowOutline.copy(alpha = 0.75f),
            fontFamily = FlowMono,
            fontSize = 7.sp,
            modifier = Modifier.align(Alignment.TopStart),
        )
        Text(
            text = "50",
            color = FlowOutline.copy(alpha = 0.65f),
            fontFamily = FlowMono,
            fontSize = 7.sp,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        Text(
            text = "0",
            color = FlowOutline.copy(alpha = 0.75f),
            fontFamily = FlowMono,
            fontSize = 7.sp,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
}

@Composable
private fun VectorscopeView(data: ScopeData?) {
    Box(Modifier.fillMaxSize().padding(6.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            val radius = min(w, h) * 0.46f
            val cx = w * 0.5f
            val cy = h * 0.5f
            val graticule = FlowLine.copy(alpha = 0.45f)

            // Outer 100% ring, inner 50% ring, and Cb/Cr crosshair
            drawCircle(color = graticule, radius = radius, center = Offset(cx, cy), style = Stroke(1f))
            drawCircle(
                color = graticule.copy(alpha = 0.28f),
                radius = radius * 0.5f,
                center = Offset(cx, cy),
                style = Stroke(0.8f),
            )
            drawLine(graticule.copy(alpha = 0.30f), Offset(cx - radius, cy), Offset(cx + radius, cy), strokeWidth = 0.8f)
            drawLine(graticule.copy(alpha = 0.30f), Offset(cx, cy - radius), Offset(cx, cy + radius), strokeWidth = 0.8f)

            // Standard broadcast skin-tone I-line (~123° in Cb/Cr space: upper-left quadrant)
            val skinRad = Math.toRadians(123.0)
            val skinEnd = Offset(
                x = cx + (cos(skinRad) * radius).toFloat(),
                y = cy - (sin(skinRad) * radius).toFloat(),
            )
            drawLine(
                color = Color(0xFFE8B474).copy(alpha = 0.62f),
                start = Offset(cx, cy),
                end = skinEnd,
                strokeWidth = 1.1f,
            )

            // R/G/B/C/M/Y target markers
            val boxHalf = (radius * 0.065f).coerceIn(2.5f, 5f)
            for (t in VectorTargets) {
                val tx = cx + t.cb * 2f * radius
                val ty = cy - t.cr * 2f * radius
                drawRect(
                    color = t.color.copy(alpha = 0.72f),
                    topLeft = Offset(tx - boxHalf, ty - boxHalf),
                    size = Size(boxHalf * 2f, boxHalf * 2f),
                    style = Stroke(1.1f),
                )
            }

            // Plot chroma density cells with their dominant RGB tint
            if (data == null || data.vsSize <= 1) return@Canvas
            val n = data.vsSize
            val span = radius * 2f
            val step = span / n.toFloat()
            val left = cx - radius
            val top = cy - radius
            val dotSize = (step * 1.25f).coerceAtLeast(1.5f)

            for (row in 0 until n) {
                val rowOff = row * n
                val py = top + row * step
                for (col in 0 until n) {
                    val v = data.vectorscope[rowOff + col]
                    if (v <= 0.02f) continue
                    val px = left + col * step
                    val dx = px - cx
                    val dy = py - cy
                    if (dx * dx + dy * dy > radius * radius) continue
                    val hueInt = data.vectorscopeHue[rowOff + col]
                    val baseColor = if (hueInt != 0) Color(hueInt) else FlowCream
                    val alpha = (0.28f + v * 0.72f).coerceIn(0f, 1f)
                    drawRect(
                        color = baseColor.copy(alpha = alpha),
                        topLeft = Offset(px, py),
                        size = Size(dotSize, dotSize),
                    )
                }
            }
        }

        Text(
            text = "I · 123°",
            color = Color(0xFFE8B474).copy(alpha = 0.72f),
            fontFamily = FlowMono,
            fontSize = 7.sp,
            modifier = Modifier.align(Alignment.TopStart),
        )
    }
}
