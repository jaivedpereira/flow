/**
 * Flow — .cube LUT import / export.
 *
 * Reading a .cube gives access to every LUT published on the web (free packs,
 * Resolve exports, Lightroom presets converted to cube). Writing one lets the
 * user take their Flow look into any other tool — no lock-in.
 */

package com.zyon.flow.edit

import android.content.Context
import android.net.Uri
import java.io.InputStream
import java.io.OutputStreamWriter

object CubeIO {

    data class ParsedCube(
        val size: Int,
        val data: FloatArray,
        val title: String?,
        val domainMin: FloatArray,
        val domainMax: FloatArray,
    )

    /**
     * Parse a .cube file. Supports LUT_3D_SIZE, TITLE, DOMAIN_MIN/MAX and the
     * raw "r g b" rows. 1D LUTs are rejected with a clear reason.
     */
    fun parse(stream: InputStream): Result<ParsedCube> = runCatching {
        var size = 0
        var title: String? = null
        val domainMin = floatArrayOf(0f, 0f, 0f)
        val domainMax = floatArrayOf(1f, 1f, 1f)
        val values = ArrayList<Float>(64 * 64 * 64 * 3)

        stream.bufferedReader().useLines { lines ->
            lines.forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                val upper = line.uppercase()
                when {
                    upper.startsWith("LUT_3D_SIZE") -> {
                        size = line.split(Regex("\\s+"))[1].toInt()
                    }
                    upper.startsWith("LUT_1D_SIZE") -> {
                        error("1D LUTs are not supported — export a 3D cube instead")
                    }
                    upper.startsWith("TITLE") -> {
                        title = line.substringAfter(" ", "").trim().removeSurrounding("\"")
                    }
                    upper.startsWith("DOMAIN_MIN") -> {
                        val p = line.split(Regex("\\s+"))
                        for (i in 0..2) domainMin[i] = p[i + 1].toFloat()
                    }
                    upper.startsWith("DOMAIN_MAX") -> {
                        val p = line.split(Regex("\\s+"))
                        for (i in 0..2) domainMax[i] = p[i + 1].toFloat()
                    }
                    else -> {
                        val p = line.split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
                        if (p.size >= 3) {
                            values.add(p[0].toFloatOrNull() ?: return@forEach)
                            values.add(p[1].toFloatOrNull() ?: return@forEach)
                            values.add(p[2].toFloatOrNull() ?: return@forEach)
                        }
                    }
                }
            }
        }

        require(size >= 2) { "missing or invalid LUT_3D_SIZE" }
        val expected = size * size * size * 3
        require(values.size == expected) {
            "expected $expected floats for size $size, got ${values.size}"
        }

        // Rescale from the declared domain into 0..1 so Lut can index it directly.
        val arr = FloatArray(expected)
        for (i in 0 until expected) {
            val ch = i % 3
            val lo = domainMin[ch]
            val hi = domainMax[ch]
            val span = (hi - lo).let { if (kotlin.math.abs(it) < 1e-6f) 1f else it }
            arr[i] = ((values[i] - lo) / span).coerceIn(0f, 1f)
        }

        ParsedCube(size, arr, title, domainMin, domainMax)
    }

    /** Write [lut] as a .cube at 6 decimals — accurate enough, still readable. */
    fun export(lut: Lut, output: OutputStreamWriter, title: String) {
        output.use { out ->
            out.write("# Exported by Flow\n")
            out.write("TITLE \"$title\"\n")
            out.write("LUT_3D_SIZE ${lut.size}\n")
            val n = lut.size * lut.size * lut.size
            for (i in 0 until n) {
                val r = lut.data[i * 3]
                val g = lut.data[i * 3 + 1]
                val b = lut.data[i * 3 + 2]
                // Locale.US is mandatory: a pt-BR phone would write "0,123456",
                // which no other tool can parse.
                out.write(String.format(java.util.Locale.US, "%.6f %.6f %.6f\n", r, g, b))
            }
        }
    }

    /** Read an arbitrary .cube the user picked and hand back a ready [Lut]. */
    fun importFrom(context: Context, uri: Uri): Result<Lut> = runCatching {
        val stream = context.contentResolver.openInputStream(uri)
            ?: error("cannot open the selected file")
        val parsed = parse(stream).getOrThrow()
        Lut(parsed.size, parsed.data)
    }

    /** A small file name for a LUT, used in the UI. */
    fun displayName(uri: Uri): String {
        val last = uri.lastPathSegment ?: "imported.cube"
        return last.substringBeforeLast('.').ifBlank { "Imported" }
    }

    /** True when the state contains any colour grading/LUT/curve/HSL change worth baking to .cube. */
    fun hasBakeableLook(state: EditState, baseLut: Lut?): Boolean {
        if (baseLut != null && state.lutIntensity > 0.004f) return true
        if (state.presetId != "original") return true
        val a = state.adjustments
        if (a.exposure != 0f || a.contrast != 0f || a.saturation != 0f || a.warmth != 0f ||
            a.fade != 0f || a.highlights != 0f || a.shadows != 0f || a.whites != 0f ||
            a.blacks != 0f || a.vibrance != 0f || a.hueShift != 0f
        ) return true
        if (kotlin.math.abs(state.splitShadow) >= 0.004f || kotlin.math.abs(state.splitHighlight) >= 0.004f) return true
        if (!state.colorGrading.isIdentity) return true
        if (!state.curves.isIdentity || !state.hsl.isIdentity) return true
        return state.layers.any {
            it.isRenderable && (it.content == LayerContent.CUBE || it.content == LayerContent.COLOUR)
        }
    }

    /**
     * Bake the complete colour pipeline of [state] — base cube, preset + colour
     * matrix, tone controls, split tone, 3-way colour wheels, tone curves, 8-band
     * HSL, and CUBE/COLOUR adjustment layers (with their blend modes and opacity)
     * — into a standard 3D [Lut] ready to export as `.cube` for Resolve, Lightroom,
     * Premiere, or OBS.
     */
    fun bakeFullLook(
        state: EditState,
        baseLut: Lut? = null,
        lutResolver: (String) -> Lut? = { null },
        size: Int = 17,
    ): Lut {
        val safeSize = size.coerceAtLeast(2)
        val data = FloatArray(safeSize * safeSize * safeSize * 3)
        val maxIdx = (safeSize - 1).toFloat()

        val adj = state.adjustments
        val baseMatrix = buildColorMatrixValues(state.preset, adj)
        val hasBaseMatrix = !isIdentityColorMatrix(baseMatrix)
        val (baseHueCos, baseHueSin) = BlendMath.hueCosSin(adj.hueShift)
        val baseGrading = if (state.colorGrading.isIdentity) null else state.colorGrading.prepared()
        val hasBaseTone = kotlin.math.abs(adj.highlights) >= 0.004f ||
            kotlin.math.abs(adj.shadows) >= 0.004f ||
            kotlin.math.abs(adj.vibrance) >= 0.004f ||
            kotlin.math.abs(adj.hueShift) >= 0.004f ||
            kotlin.math.abs(adj.whites) >= 0.004f ||
            kotlin.math.abs(adj.blacks) >= 0.004f ||
            kotlin.math.abs(state.splitShadow) >= 0.004f ||
            kotlin.math.abs(state.splitHighlight) >= 0.004f ||
            baseGrading != null

        val hasCurves = !state.curves.isIdentity
        val mLut = if (hasCurves) state.curves.master.lut() else null
        val rLut = if (hasCurves) state.curves.red.lut() else null
        val gLut = if (hasCurves) state.curves.green.lut() else null
        val bLut = if (hasCurves) state.curves.blue.lut() else null
        val hslPrep = if (!state.hsl.isIdentity) state.hsl.prepare() else null

        // Pre-resolve colour/cube adjustment layers once outside the 17^3 lattice loop.
        val resolvedLayers = state.layers.mapNotNull { layer ->
            if (!layer.isRenderable) return@mapNotNull null
            when (layer.content) {
                LayerContent.CUBE -> {
                    val l = layer.lutKey?.let(lutResolver) ?: return@mapNotNull null
                    Triple(layer, l, null as FloatArray?)
                }
                LayerContent.COLOUR -> {
                    val m = buildColorMatrixValues(Preset("layer", "Layer"), layer.adjustments)
                    Triple(layer, null as Lut?, m)
                }
                else -> null
            }
        }

        val tmp = FloatArray(3)
        val blended = FloatArray(3)
        val inv255 = 1f / 255f
        var ptr = 0

        for (bi in 0 until safeSize) {
            val b0 = bi / maxIdx
            for (gi in 0 until safeSize) {
                val g0 = gi / maxIdx
                for (ri in 0 until safeSize) {
                    var r = ri / maxIdx
                    var g = g0
                    var b = b0

                    // 1. Base cube
                    if (baseLut != null && state.lutIntensity > 0.004f) {
                        val s = state.lutIntensity.coerceIn(0f, 1f)
                        baseLut.sampleInto(r, g, b, tmp)
                        r = (r + (tmp[0].coerceIn(0f, 1f) - r) * s).coerceIn(0f, 1f)
                        g = (g + (tmp[1].coerceIn(0f, 1f) - g) * s).coerceIn(0f, 1f)
                        b = (b + (tmp[2].coerceIn(0f, 1f) - b) * s).coerceIn(0f, 1f)
                    }

                    // 2. Base colour matrix
                    if (hasBaseMatrix) {
                        applyColorMatrixRgb(baseMatrix, r, g, b, tmp)
                        r = tmp[0]; g = tmp[1]; b = tmp[2]
                    }

                    // 3. Base tone + split tone + 3-way colour grading
                    if (hasBaseTone) {
                        BlendMath.applyToneRgb(
                            rIn = r, gIn = g, bIn = b,
                            highlights = adj.highlights,
                            shadows = adj.shadows,
                            vibrance = adj.vibrance,
                            hueShift = adj.hueShift,
                            hueCos = baseHueCos,
                            hueSin = baseHueSin,
                            whites = adj.whites,
                            blacks = adj.blacks,
                            splitShadow = state.splitShadow,
                            splitHighlight = state.splitHighlight,
                            grading = baseGrading,
                            out = tmp,
                        )
                        r = tmp[0]; g = tmp[1]; b = tmp[2]
                    }

                    // 4. Tone curves
                    if (hasCurves && mLut != null && rLut != null && gLut != null && bLut != null) {
                        val ri8 = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
                        val gi8 = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
                        val bi8 = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
                        r = rLut[mLut[ri8]] * inv255
                        g = gLut[mLut[gi8]] * inv255
                        b = bLut[mLut[bi8]] * inv255
                    }

                    // 5. Selective HSL
                    if (hslPrep != null) {
                        hslPrep.applyRgb(r, g, b, tmp)
                        r = tmp[0]; g = tmp[1]; b = tmp[2]
                    }

                    // 6. CUBE and COLOUR adjustment layers in stack order
                    for ((layer, layerLut, layerMatrix) in resolvedLayers) {
                        if (layer.content == LayerContent.CUBE && layerLut != null) {
                            layerLut.sampleInto(r, g, b, tmp)
                            BlendMath.blendRgb(
                                r, g, b,
                                tmp[0].coerceIn(0f, 1f),
                                tmp[1].coerceIn(0f, 1f),
                                tmp[2].coerceIn(0f, 1f),
                                layer.blendMode,
                                layer.strength,
                                blended,
                            )
                            r = blended[0]; g = blended[1]; b = blended[2]
                        } else if (layer.content == LayerContent.COLOUR && layerMatrix != null) {
                            var lr = r; var lg = g; var lb = b
                            if (!isIdentityColorMatrix(layerMatrix)) {
                                applyColorMatrixRgb(layerMatrix, lr, lg, lb, tmp)
                                lr = tmp[0]; lg = tmp[1]; lb = tmp[2]
                            }
                            val la = layer.adjustments
                            val (lhCos, lhSin) = BlendMath.hueCosSin(la.hueShift)
                            BlendMath.applyToneRgb(
                                rIn = lr, gIn = lg, bIn = lb,
                                highlights = la.highlights,
                                shadows = la.shadows,
                                vibrance = la.vibrance,
                                hueShift = la.hueShift,
                                hueCos = lhCos,
                                hueSin = lhSin,
                                whites = la.whites,
                                blacks = la.blacks,
                                splitShadow = 0f,
                                splitHighlight = 0f,
                                grading = null,
                                out = tmp,
                            )
                            BlendMath.blendRgb(
                                r, g, b,
                                tmp[0], tmp[1], tmp[2],
                                layer.blendMode,
                                layer.opacity,
                                blended,
                            )
                            r = blended[0]; g = blended[1]; b = blended[2]
                        }
                    }

                    data[ptr++] = r.coerceIn(0f, 1f)
                    data[ptr++] = g.coerceIn(0f, 1f)
                    data[ptr++] = b.coerceIn(0f, 1f)
                }
            }
        }
        return Lut(safeSize, data)
    }
}
