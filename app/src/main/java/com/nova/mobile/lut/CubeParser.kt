package com.nova.mobile.lut

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

class CubeParseException(message: String) : Exception(message)

data class CubeData(
    val size: Int,
    val domainMin: FloatArray,
    val domainMax: FloatArray,
    /** N^3 RGB triples, red fastest: index ((b*N + g)*N + r)*3 + c. */
    val data: FloatArray,
    val title: String?,
)

object CubeParser {
    const val MAX_FILE_BYTES = 16 * 1024 * 1024
    const val MIN_SIZE = 2
    const val MAX_SIZE = 65

    fun parse(bytes: ByteArray): CubeData {
        if (bytes.size > MAX_FILE_BYTES) {
            throw CubeParseException("LUT file is ${bytes.size} bytes, larger than the ${MAX_FILE_BYTES / (1024 * 1024)} MB limit")
        }
        if (bytes.isEmpty()) throw CubeParseException("LUT file is empty")
        if (bytes.any { it.toInt() == 0 }) throw CubeParseException("LUT file contains NUL bytes (not a text .cube file)")
        val text = String(bytes, Charsets.UTF_8)
        return parseText(text)
    }

    fun parseText(text: String): CubeData {
        var size = -1
        var seenSize = false
        var dmin = floatArrayOf(0f, 0f, 0f)
        var dmax = floatArrayOf(1f, 1f, 1f)
        var seenDmin = false
        var seenDmax = false
        var title: String? = null
        val values = ArrayList<Float>(1024)
        var dataStartLine = -1
        var sawData = false
        val lines = text.split('\n')
        for ((idx, rawLine) in lines.withIndex()) {
            val lineNo = idx + 1
            val line = rawLine.trim().removeSuffix("\r")
            if (line.isEmpty() || line.startsWith("#")) continue
            val first = line[0]
            if (first.isDigit() || first == '-' || first == '+' || first == '.') {
                if (!seenSize) throw CubeParseException("line $lineNo: data appears before LUT_3D_SIZE")
                if (sawData && dataStartLine < 0) dataStartLine = lineNo
                sawData = true
                val parts = line.split(Regex("\\s+"))
                if (parts.size != 3) throw CubeParseException("line $lineNo: expected exactly 3 RGB values, found ${parts.size}")
                for (p in parts) {
                    val v = p.toFloatOrNull() ?: throw CubeParseException("line $lineNo: '$p' is not a number")
                    if (!v.isFinite()) throw CubeParseException("line $lineNo: non-finite RGB value '$p'")
                    values.add(v)
                }
                continue
            }
            if (sawData) throw CubeParseException("line $lineNo: unexpected keyword after LUT data: '${line.take(40)}'")
            val upper = line.uppercase()
            when {
                upper.startsWith("TITLE") -> {
                    val q1 = line.indexOf('"')
                    val q2 = line.lastIndexOf('"')
                    title = if (q1 >= 0 && q2 > q1) line.substring(q1 + 1, q2) else line.removePrefix("TITLE").trim()
                }
                upper.startsWith("LUT_3D_SIZE") -> {
                    if (seenSize) throw CubeParseException("line $lineNo: duplicate LUT_3D_SIZE")
                    seenSize = true
                    size = parseIntToken(line, "LUT_3D_SIZE", lineNo)
                    if (size !in MIN_SIZE..MAX_SIZE) {
                        throw CubeParseException("line $lineNo: LUT_3D_SIZE $size is outside the supported 2..$MAX_SIZE range")
                    }
                }
                upper.startsWith("LUT_1D_SIZE") -> throw CubeParseException("1D/shaper LUTs are not supported (LUT_1D_SIZE on line $lineNo); import a 3D .cube LUT")
                upper.startsWith("DOMAIN_MIN") -> {
                    if (seenDmin) throw CubeParseException("line $lineNo: duplicate DOMAIN_MIN")
                    seenDmin = true
                    dmin = parseTriple(line, "DOMAIN_MIN", lineNo)
                }
                upper.startsWith("DOMAIN_MAX") -> {
                    if (seenDmax) throw CubeParseException("line $lineNo: duplicate DOMAIN_MAX")
                    seenDmax = true
                    dmax = parseTriple(line, "DOMAIN_MAX", lineNo)
                }
                else -> throw CubeParseException("line $lineNo: unsupported keyword '${line.take(40)}'")
            }
        }
        if (!seenSize) throw CubeParseException("missing LUT_3D_SIZE")
        for (c in 0..2) {
            if (!(dmax[c] > dmin[c])) throw CubeParseException("invalid domain: DOMAIN_MAX must be greater than DOMAIN_MIN on every channel")
            if (!dmin[c].isFinite() || !dmax[c].isFinite()) throw CubeParseException("invalid non-finite domain")
        }
        val expected = size * size * size * 3
        if (values.size != expected) {
            val triples = values.size / 3
            throw CubeParseException(
                "LUT_3D_SIZE $size requires exactly ${size * size * size} RGB triples, found $triples" +
                    if (values.size % 3 != 0) " (malformed line with wrong field count)" else ""
            )
        }
        return CubeData(size, dmin, dmax, values.toFloatArray(), title)
    }

    private fun parseIntToken(line: String, kw: String, lineNo: Int): Int {
        val parts = line.split(Regex("\\s+"))
        if (parts.size != 2) throw CubeParseException("line $lineNo: $kw requires exactly one integer")
        val v = parts[1].toIntOrNull() ?: throw CubeParseException("line $lineNo: $kw value '${parts[1]}' is not an integer")
        return v
    }

    private fun parseTriple(line: String, kw: String, lineNo: Int): FloatArray {
        val parts = line.split(Regex("\\s+"))
        if (parts.size != 4) throw CubeParseException("line $lineNo: $kw requires 3 numbers")
        return FloatArray(3) { i ->
            val v = parts[i + 1].toFloatOrNull() ?: throw CubeParseException("line $lineNo: $kw value '${parts[i + 1]}' is not a number")
            if (!v.isFinite()) throw CubeParseException("line $lineNo: $kw has a non-finite value")
            v
        }
    }

    /** Trilinear sample. Input/output are display RGB in 0..1. */
    fun sample(cube: CubeData, r: Float, g: Float, b: Float): FloatArray {
        val n = cube.size
        val rr = ((r - cube.domainMin[0]) / (cube.domainMax[0] - cube.domainMin[0])).coerceIn(0f, 1f) * (n - 1)
        val gg = ((g - cube.domainMin[1]) / (cube.domainMax[1] - cube.domainMin[1])).coerceIn(0f, 1f) * (n - 1)
        val bb = ((b - cube.domainMin[2]) / (cube.domainMax[2] - cube.domainMin[2])).coerceIn(0f, 1f) * (n - 1)
        val r0 = floor(rr).toInt().coerceIn(0, n - 2)
        val g0 = floor(gg).toInt().coerceIn(0, n - 2)
        val b0 = floor(bb).toInt().coerceIn(0, n - 2)
        val fr = rr - r0; val fg = gg - g0; val fb = bb - b0
        val out = FloatArray(3)
        for (c in 0..2) {
            fun v(ri: Int, gi: Int, bi: Int): Float = cube.data[((bi * n + gi) * n + ri) * 3 + c]
            val c00 = v(r0, g0, b0) * (1 - fr) + v(r0 + 1, g0, b0) * fr
            val c10 = v(r0, g0 + 1, b0) * (1 - fr) + v(r0 + 1, g0 + 1, b0) * fr
            val c01 = v(r0, g0, b0 + 1) * (1 - fr) + v(r0 + 1, g0, b0 + 1) * fr
            val c11 = v(r0, g0 + 1, b0 + 1) * (1 - fr) + v(r0 + 1, g0 + 1, b0 + 1) * fr
            val c0 = c00 * (1 - fg) + c10 * fg
            val c1 = c01 * (1 - fg) + c11 * fg
            out[c] = (c0 * (1 - fb) + c1 * fb).coerceIn(0f, 1f)
        }
        return out
    }

    /** Reference sample at an exact grid node (used by tests and the 100% guarantee). */
    fun nodeValue(cube: CubeData, r: Int, g: Int, b: Int): FloatArray {
        val n = cube.size
        val idx = ((b * n + g) * n + r) * 3
        return floatArrayOf(cube.data[idx], cube.data[idx + 1], cube.data[idx + 2])
    }

    /** Parse a `.cube` text directly from UTF-8 bytes. */
    fun parseText(bytes: ByteArray): CubeData = parse(bytes)
}
