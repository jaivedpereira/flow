/**
 * Flow — offline recipe sharing (.flowrecipe JSON, compact FLOW1: codes)
 * and a zero-dependency pure-Kotlin QR Code encoder (ISO/IEC 18004, Byte mode,
 * ECC Level L, Versions 1..15 supporting up to 520 bytes).
 */

package com.zyon.flow.edit

import android.graphics.Bitmap
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater

object RecipeShare {

    const val FILE_FORMAT = "flow-recipe-v1"
    const val COMPACT_PREFIX = "FLOW1:"
    private const val MAX_INFLATED_BYTES = 128 * 1024

    /** Encode [recipe] as pretty-printed `.flowrecipe` JSON with format header. */
    fun encodeFile(recipe: Recipe): String {
        val root = JSONObject().apply {
            put("format", FILE_FORMAT)
            put("recipe", recipe.toJson(compact = false))
        }
        return root.toString(2)
    }

    /**
     * Encode [recipe] as a compact offline share code (`FLOW1:<base64url-deflated-json>`)
     * suitable for clipboard sharing and QR codes.
     */
    fun encodeCompactCode(recipe: Recipe): String {
        val compactJson = recipe.toJson(compact = true).toString()
        val deflated = deflate(compactJson.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(deflated)
        return COMPACT_PREFIX + b64
    }

    /**
     * Decode either a `.flowrecipe` JSON document or a compact `FLOW1:` share code.
     * Returns `null` safely on any malformed, truncated, or unrecognised input.
     */
    fun decodeFile(text: String): Recipe? {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return null
        return runCatching {
            if (trimmed.startsWith(COMPACT_PREFIX)) {
                val payload = trimmed.removePrefix(COMPACT_PREFIX).trim()
                if (payload.isEmpty()) return null
                val compressed = Base64.getUrlDecoder().decode(payload)
                val raw = inflate(compressed) ?: return null
                val obj = JSONObject(String(raw, Charsets.UTF_8))
                val recipeObj = if (obj.has("recipe")) {
                    if (obj.optString("format", FILE_FORMAT) != FILE_FORMAT) return null
                    obj.optJSONObject("recipe") ?: return null
                } else {
                    obj
                }
                parseValidatedRecipe(recipeObj)
            } else {
                val root = JSONObject(trimmed)
                if (root.optString("format") != FILE_FORMAT) return null
                val recipeObj = root.optJSONObject("recipe") ?: return null
                parseValidatedRecipe(recipeObj)
            }
        }.getOrNull()
    }

    private fun parseValidatedRecipe(obj: JSONObject): Recipe? {
        val name = obj.optString("name", "").trim()
        if (name.isEmpty()) return null
        return Recipe.fromJson(obj, fallbackId = System.currentTimeMillis(), fallbackName = name)
    }

    private fun deflate(input: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(input.size)
            val buf = ByteArray(512)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun inflate(input: ByteArray): ByteArray? {
        val inflater = Inflater()
        try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(512)
            var total = 0
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    total += n
                    if (total > MAX_INFLATED_BYTES) return null
                    out.write(buf, 0, n)
                }
            }
            return if (inflater.finished() && out.size() > 0) out.toByteArray() else null
        } finally {
            inflater.end()
        }
    }

    /**
     * Encode [payload] into a standard ISO/IEC 18004 QR Code boolean matrix
     * (Byte mode, ECC Level L, Versions 1..15 up to 520 UTF-8 bytes).
     *
     * Returns `matrix[row][col]` (`true` = dark module) with dimension `21 + 4*(version - 1)`,
     * or `null` if [payload] exceeds Version 15 capacity.
     */
    fun generateQrMatrix(payload: String): Array<BooleanArray>? =
        PureQrEncoder.encode(payload.toByteArray(Charsets.UTF_8))

    /**
     * Render a crisp nearest-neighbour QR bitmap with a standard 4-module white quiet zone.
     */
    fun renderQrBitmap(matrix: Array<BooleanArray>, sizePx: Int = 512): Bitmap {
        val n = matrix.size.coerceAtLeast(1)
        val quiet = 4
        val totalModules = n + quiet * 2
        val targetSize = sizePx.coerceAtLeast(totalModules)
        val scale = (targetSize / totalModules).coerceAtLeast(1)
        val qrPx = totalModules * scale
        val offset = (targetSize - qrPx) / 2

        val pixels = IntArray(targetSize * targetSize) { 0xFFFFFFFF.toInt() }
        val dark = 0xFF111111.toInt()

        for (r in 0 until n) {
            val row = matrix[r]
            val py0 = offset + (r + quiet) * scale
            for (c in 0 until n) {
                if (!row[c]) continue
                val px0 = offset + (c + quiet) * scale
                for (dy in 0 until scale) {
                    val rowStart = (py0 + dy) * targetSize + px0
                    for (dx in 0 until scale) {
                        pixels[rowStart + dx] = dark
                    }
                }
            }
        }

        return Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, targetSize, 0, 0, targetSize, targetSize)
        }
    }
}

/**
 * Compact, spec-compliant ISO/IEC 18004 QR Code Model 2 encoder
 * (Byte mode, ECC Level L, Versions 1..15).
 */
private object PureQrEncoder {

    private data class VersionSpec(
        val version: Int,
        val totalDataCodewords: Int,
        val ecPerBlock: Int,
        val g1Blocks: Int,
        val g1Data: Int,
        val g2Blocks: Int = 0,
        val g2Data: Int = 0,
    ) {
        val size: Int get() = 21 + 4 * (version - 1)
        val countBits: Int get() = if (version <= 9) 8 else 16
        val maxBytePayload: Int get() = (totalDataCodewords * 8 - 4 - countBits) / 8
    }

    // ISO/IEC 18004 Table 9 — ECC Level L, Versions 1..15
    private val VERSIONS = arrayOf(
        VersionSpec(1, 19, 7, 1, 19),
        VersionSpec(2, 34, 10, 1, 34),
        VersionSpec(3, 55, 15, 1, 55),
        VersionSpec(4, 80, 20, 1, 80),
        VersionSpec(5, 108, 26, 1, 108),
        VersionSpec(6, 136, 18, 2, 68),
        VersionSpec(7, 156, 20, 2, 78),
        VersionSpec(8, 194, 24, 2, 97),
        VersionSpec(9, 232, 30, 2, 116),
        VersionSpec(10, 274, 18, 2, 68, 2, 69),
        VersionSpec(11, 324, 20, 4, 81),
        VersionSpec(12, 370, 24, 2, 92, 2, 93),
        VersionSpec(13, 428, 26, 4, 107),
        VersionSpec(14, 461, 30, 3, 115, 1, 116),
        VersionSpec(15, 523, 22, 5, 87, 1, 88),
    )

    // ISO/IEC 18004 Annex E — alignment pattern center coordinates for Versions 1..15
    private val ALIGNMENT = arrayOf(
        intArrayOf(),
        intArrayOf(6, 18),
        intArrayOf(6, 22),
        intArrayOf(6, 26),
        intArrayOf(6, 30),
        intArrayOf(6, 34),
        intArrayOf(6, 22, 38),
        intArrayOf(6, 24, 42),
        intArrayOf(6, 26, 46),
        intArrayOf(6, 28, 50),
        intArrayOf(6, 30, 54),
        intArrayOf(6, 32, 58),
        intArrayOf(6, 34, 62),
        intArrayOf(6, 26, 46, 66),
        intArrayOf(6, 26, 48, 70),
    )

    // GF(256) exp/log tables with primitive polynomial 0x11D
    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun rsGenerator(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val factor = GF_EXP[i]
            val next = IntArray(poly.size + 1)
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], factor)
            }
            poly = next
        }
        return poly
    }

    private fun rsRemainder(data: ByteArray, ecCount: Int): ByteArray {
        val gen = rsGenerator(ecCount)
        val rem = IntArray(ecCount)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            for (i in 0 until ecCount - 1) {
                rem[i] = rem[i + 1] xor gfMul(gen[i + 1], factor)
            }
            rem[ecCount - 1] = gfMul(gen[ecCount], factor)
        }
        return ByteArray(ecCount) { rem[it].toByte() }
    }

    fun encode(data: ByteArray): Array<BooleanArray>? {
        val spec = VERSIONS.firstOrNull { data.size <= it.maxBytePayload } ?: return null
        val dataCodewords = buildDataCodewords(data, spec)
        val allCodewords = interleaveWithEcc(dataCodewords, spec)

        val size = spec.size
        val base = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        drawFunctionPatterns(base, isFunction, spec)
        placeCodewords(base, isFunction, allCodewords)

        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestMatrix: Array<BooleanArray>? = null

        for (mask in 0..7) {
            val candidate = Array(size) { r -> base[r].copyOf() }
            applyMask(candidate, isFunction, mask)
            drawFormatInfo(candidate, mask)
            if (spec.version >= 7) drawVersionInfo(candidate, spec.version)
            val penalty = computePenalty(candidate)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestMatrix = candidate
            }
        }

        // Format/version info are already written into bestMatrix for bestMask.
        @Suppress("UNUSED_VARIABLE")
        val selected = bestMask
        return bestMatrix
    }

    private fun buildDataCodewords(payload: ByteArray, spec: VersionSpec): ByteArray {
        val totalBits = spec.totalDataCodewords * 8
        val bits = BooleanArray(totalBits)
        var pos = 0

        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) {
                bits[pos++] = ((value ushr i) and 1) != 0
            }
        }

        // Byte mode indicator (0100) + character count + raw UTF-8 bytes
        appendBits(0b0100, 4)
        appendBits(payload.size, spec.countBits)
        for (b in payload) {
            appendBits(b.toInt() and 0xFF, 8)
        }

        // Terminator (up to 4 zero bits) + zero-pad to byte boundary
        val term = minOf(4, totalBits - pos)
        pos += term
        while (pos % 8 != 0 && pos < totalBits) pos++

        val bytes = ByteArray(spec.totalDataCodewords)
        val writtenBytes = pos / 8
        for (i in 0 until writtenBytes) {
            var v = 0
            for (bit in 0 until 8) {
                v = (v shl 1) or if (bits[i * 8 + bit]) 1 else 0
            }
            bytes[i] = v.toByte()
        }

        // Pad alternating 0xEC, 0x11 codewords
        var padIdx = 0
        for (i in writtenBytes until spec.totalDataCodewords) {
            bytes[i] = if (padIdx++ % 2 == 0) 0xEC.toByte() else 0x11.toByte()
        }
        return bytes
    }

    private fun interleaveWithEcc(dataCodewords: ByteArray, spec: VersionSpec): ByteArray {
        val totalBlocks = spec.g1Blocks + spec.g2Blocks
        val dataBlocks = ArrayList<ByteArray>(totalBlocks)
        val ecBlocks = ArrayList<ByteArray>(totalBlocks)

        var offset = 0
        repeat(spec.g1Blocks) {
            val block = dataCodewords.copyOfRange(offset, offset + spec.g1Data)
            offset += spec.g1Data
            dataBlocks.add(block)
            ecBlocks.add(rsRemainder(block, spec.ecPerBlock))
        }
        repeat(spec.g2Blocks) {
            val block = dataCodewords.copyOfRange(offset, offset + spec.g2Data)
            offset += spec.g2Data
            dataBlocks.add(block)
            ecBlocks.add(rsRemainder(block, spec.ecPerBlock))
        }

        val maxDataLen = maxOf(spec.g1Data, spec.g2Data)
        val out = ByteArray(spec.totalDataCodewords + totalBlocks * spec.ecPerBlock)
        var ptr = 0
        for (i in 0 until maxDataLen) {
            for (block in dataBlocks) {
                if (i < block.size) out[ptr++] = block[i]
            }
        }
        for (i in 0 until spec.ecPerBlock) {
            for (ec in ecBlocks) {
                out[ptr++] = ec[i]
            }
        }
        return out
    }

    private fun drawFunctionPatterns(
        matrix: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        spec: VersionSpec,
    ) {
        val size = spec.size

        fun setFn(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                matrix[r][c] = dark
                isFunction[r][c] = true
            }
        }

        // Timing patterns (row 6 and col 6)
        for (i in 0 until size) {
            setFn(6, i, i % 2 == 0)
            setFn(i, 6, i % 2 == 0)
        }

        // Finder patterns (7×7) + 1-module white separator
        fun drawFinder(top: Int, left: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = top + dr
                    val c = left + dc
                    val dist = maxOf(kotlin.math.abs(dr - 3), kotlin.math.abs(dc - 3))
                    val dark = dist != 2 && dist != 4
                    setFn(r, c, dark)
                }
            }
        }
        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        // Alignment patterns (5×5)
        val align = ALIGNMENT[spec.version - 1]
        for (i in align.indices) {
            for (j in align.indices) {
                val isCorner = (i == 0 && j == 0) ||
                    (i == 0 && j == align.lastIndex) ||
                    (i == align.lastIndex && j == 0)
                if (isCorner) continue
                val cr = align[i]
                val cc = align[j]
                for (dr in -2..2) {
                    for (dc in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc))
                        setFn(cr + dr, cc + dc, dist != 1)
                    }
                }
            }
        }

        // Reserve format info cells + fixed dark module at (size - 8, 8)
        for (i in 0..8) {
            if (i != 6) {
                setFn(8, i, false)
                setFn(i, 8, false)
            }
        }
        for (i in 0 until 8) {
            setFn(8, size - 1 - i, false)
        }
        for (i in 0 until 7) {
            setFn(size - 1 - i, 8, false)
        }
        setFn(size - 8, 8, true)

        // Reserve version info cells (Versions 7..15)
        if (spec.version >= 7) {
            for (i in 0 until 18) {
                val a = size - 11 + (i % 3)
                val b = i / 3
                setFn(a, b, false)
                setFn(b, a, false)
            }
        }
    }

    private fun placeCodewords(
        matrix: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        codewords: ByteArray,
    ) {
        val size = matrix.size
        val totalBits = codewords.size * 8
        var bitIdx = 0
        var upward = true
        var col = size - 1

        while (col > 0) {
            if (col == 6) col-- // skip vertical timing column
            for (step in 0 until size) {
                val row = if (upward) size - 1 - step else step
                for (dc in 0..1) {
                    val c = col - dc
                    if (!isFunction[row][c]) {
                        val dark = if (bitIdx < totalBits) {
                            val b = codewords[bitIdx ushr 3].toInt() and 0xFF
                            ((b ushr (7 - (bitIdx and 7))) and 1) != 0
                        } else {
                            false
                        }
                        matrix[row][c] = dark
                        bitIdx++
                    }
                }
            }
            upward = !upward
            col -= 2
        }
    }

    private fun applyMask(
        matrix: Array<BooleanArray>,
        isFunction: Array<BooleanArray>,
        mask: Int,
    ) {
        val size = matrix.size
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (isFunction[r][c]) continue
                val invert = when (mask) {
                    0 -> (r + c) % 2 == 0
                    1 -> r % 2 == 0
                    2 -> c % 3 == 0
                    3 -> (r + c) % 3 == 0
                    4 -> ((r / 2) + (c / 3)) % 2 == 0
                    5 -> (r * c) % 2 + (r * c) % 3 == 0
                    6 -> ((r * c) % 2 + (r * c) % 3) % 2 == 0
                    7 -> ((r + c) % 2 + (r * c) % 3) % 2 == 0
                    else -> false
                }
                if (invert) matrix[r][c] = !matrix[r][c]
            }
        }
    }

    private fun drawFormatInfo(matrix: Array<BooleanArray>, mask: Int) {
        val size = matrix.size
        // ECC Level L format indicator = 01
        val data = (0b01 shl 3) or (mask and 7)
        var rem = data shl 10
        for (i in 14 downTo 10) {
            if (((rem ushr i) and 1) != 0) {
                rem = rem xor (0x537 shl (i - 10))
            }
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        fun bit(pos: Int): Boolean = ((bits ushr pos) and 1) != 0

        // Copy 1 around top-left finder
        matrix[8][0] = bit(14)
        matrix[8][1] = bit(13)
        matrix[8][2] = bit(12)
        matrix[8][3] = bit(11)
        matrix[8][4] = bit(10)
        matrix[8][5] = bit(9)
        matrix[8][7] = bit(8)
        matrix[8][8] = bit(7)
        matrix[7][8] = bit(6)
        matrix[5][8] = bit(5)
        matrix[4][8] = bit(4)
        matrix[3][8] = bit(3)
        matrix[2][8] = bit(2)
        matrix[1][8] = bit(1)
        matrix[0][8] = bit(0)

        // Copy 2 split along bottom-left (bits 14..8) and top-right (bits 7..0)
        for (i in 0 until 7) {
            matrix[size - 1 - i][8] = bit(14 - i)
        }
        for (i in 0 until 8) {
            matrix[8][size - 8 + i] = bit(7 - i)
        }
    }

    private fun drawVersionInfo(matrix: Array<BooleanArray>, version: Int) {
        val size = matrix.size
        var rem = version shl 12
        for (i in 17 downTo 12) {
            if (((rem ushr i) and 1) != 0) {
                rem = rem xor (0x1F25 shl (i - 12))
            }
        }
        val bits = (version shl 12) or rem
        for (i in 0 until 18) {
            val dark = ((bits ushr i) and 1) != 0
            val a = size - 11 + (i % 3)
            val b = i / 3
            matrix[a][b] = dark
            matrix[b][a] = dark
        }
    }

    private fun computePenalty(m: Array<BooleanArray>): Int {
        val n = m.size
        var penalty = 0

        // Rule 1: adjacent runs >= 5 of same color (rows & cols)
        for (r in 0 until n) {
            var runColor = m[r][0]
            var runLen = 1
            for (c in 1 until n) {
                if (m[r][c] == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = m[r][c]
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (c in 0 until n) {
            var runColor = m[0][c]
            var runLen = 1
            for (r in 1 until n) {
                if (m[r][c] == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = m[r][c]
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }

        // Rule 2: 2×2 blocks of same color
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val v = m[r][c]
                if (m[r][c + 1] == v && m[r + 1][c] == v && m[r + 1][c + 1] == v) {
                    penalty += 3
                }
            }
        }

        // Rule 3: finder-like 1:1:3:1:1 pattern with 4 light modules on either side
        for (r in 0 until n) {
            for (c in 0..n - 11) {
                if (isFinderLikeRow(m, r, c)) penalty += 40
            }
        }
        for (c in 0 until n) {
            for (r in 0..n - 11) {
                if (isFinderLikeCol(m, r, c)) penalty += 40
            }
        }

        // Rule 4: dark module balance around 50%
        var darkCount = 0
        for (r in 0 until n) {
            for (c in 0 until n) {
                if (m[r][c]) darkCount++
            }
        }
        val total = n * n
        val k = kotlin.math.abs(darkCount * 20 - total * 10) / total
        penalty += k * 10

        return penalty
    }

    private fun isFinderLikeRow(m: Array<BooleanArray>, r: Int, c: Int): Boolean {
        // 10111010000 or 00001011101
        val a = m[r][c] && !m[r][c + 1] && m[r][c + 2] && m[r][c + 3] && m[r][c + 4] &&
            !m[r][c + 5] && m[r][c + 6] && !m[r][c + 7] && !m[r][c + 8] && !m[r][c + 9] && !m[r][c + 10]
        if (a) return true
        return !m[r][c] && !m[r][c + 1] && !m[r][c + 2] && !m[r][c + 3] && m[r][c + 4] &&
            !m[r][c + 5] && m[r][c + 6] && m[r][c + 7] && m[r][c + 8] && !m[r][c + 9] && m[r][c + 10]
    }

    private fun isFinderLikeCol(m: Array<BooleanArray>, r: Int, c: Int): Boolean {
        val a = m[r][c] && !m[r + 1][c] && m[r + 2][c] && m[r + 3][c] && m[r + 4][c] &&
            !m[r + 5][c] && m[r + 6][c] && !m[r + 7][c] && !m[r + 8][c] && !m[r + 9][c] && !m[r + 10][c]
        if (a) return true
        return !m[r][c] && !m[r + 1][c] && !m[r + 2][c] && !m[r + 3][c] && m[r + 4][c] &&
            !m[r + 5][c] && m[r + 6][c] && m[r + 7][c] && m[r + 8][c] && !m[r + 9][c] && m[r + 10][c]
    }
}
