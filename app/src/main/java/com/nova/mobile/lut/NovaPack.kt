package com.nova.mobile.lut

import kotlin.math.min

/** Parser for the camera's NOVALUTS.BIN Live LUT pack (metadata + 9x9x9 YCbCr tables). */
class NovaPackException(message: String) : Exception(message)

class NovaPack private constructor(
    val names: List<String>,
    private val groups: IntArray,
    private val recordSize: Int,
    private val bytes: ByteArray,
) {
    private val indexByName: Map<String, Int> = buildMap {
        names.forEachIndexed { i, n -> if (n !in this) put(n, i) }
    }

    val count: Int get() = names.size

    fun contains(name: String): Boolean = name in indexByName

    fun groupOf(name: String): Int? = indexByName[name]?.let { groups[it] }

    /** Returns the 2187-byte 9x9x9 YCbCr table for a record, or null if absent. */
    fun table(name: String): ByteArray? {
        val i = indexByName[name] ?: return null
        val start = 8 + i * recordSize + 24
        return bytes.copyOfRange(start, start + 2187)
    }

    /** Trilinear sample of the 9-cube at 8-bit RGB, matching lutc.c's lattice (0,32..224,255). */
    fun sampleRgb(name: String, r: Float, g: Float, b: Float): FloatArray? {
        val i = indexByName[name] ?: return null
        val start = 8 + i * recordSize + 24
        val y = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 255f)
        val cb = (128f + (b - y) / 1.772f).coerceIn(0f, 255f)
        val cr = (128f + (r - y) / 1.402f).coerceIn(0f, 255f)
        val out = lut9Sample(bytes, start, y, cb, cr)
        val oy = out[0]; val ocb = out[1] - 128f; val ocr = out[2] - 128f
        return floatArrayOf(
            (oy + 1.402f * ocr).coerceIn(0f, 255f) / 255f,
            (oy - 0.344136f * ocb - 0.714136f * ocr).coerceIn(0f, 255f) / 255f,
            (oy + 1.772f * ocb).coerceIn(0f, 255f) / 255f,
        )
    }

    companion object {
        private const val HEADER = 8
        private const val TABLE_BYTES = 2187
        private const val NAME_BYTES = 20

        fun parse(bytes: ByteArray): NovaPack {
            if (bytes.size < HEADER) throw NovaPackException("NOVALUTS.BIN is too short")
            if (String(bytes, 0, 4, Charsets.US_ASCII) != "NLUT") throw NovaPackException("not a NOVALUTS.BIN file (missing NLUT magic)")
            val count = u16(bytes, 4)
            val recordSize = u16(bytes, 6)
            if (recordSize < 24 + TABLE_BYTES) throw NovaPackException("invalid record size $recordSize")
            val needed = HEADER + count.toLong() * recordSize
            if (bytes.size < needed) throw NovaPackException("truncated NOVALUTS.BIN: need $needed bytes, have ${bytes.size}")
            val names = ArrayList<String>(count)
            val groups = IntArray(count)
            val seen = HashSet<String>()
            for (i in 0 until count) {
                val off = HEADER + i * recordSize
                val raw = bytes.copyOfRange(off, off + NAME_BYTES)
                val nul = raw.indexOf(0)
                val nameBytes = if (nul >= 0) raw.copyOfRange(0, nul) else raw
                val name = String(nameBytes, Charsets.US_ASCII)
                if (name.isEmpty()) throw NovaPackException("record $i has an empty name")
                if (name.any { it.code !in 0x20..0x7E }) throw NovaPackException("record $i name is not printable ASCII")
                if (!seen.add(name)) throw NovaPackException("duplicate LUT name '$name'")
                names.add(name)
                groups[i] = bytes[off + 20].toInt() and 0xFF
            }
            return NovaPack(names, groups, recordSize, bytes)
        }

        private fun u16(b: ByteArray, off: Int): Int =
            (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)
    }
}

private fun lut9Sample(bytes: ByteArray, tableStart: Int, y: Float, cb: Float, cr: Float): FloatArray {
    val qy = cell((y * 256f).toInt())
    val qb = cell((cb * 256f).toInt())
    val qr = cell((cr * 256f).toInt())
    val out = FloatArray(3)
    for (c in 0..2) {
        var acc = 0L
        for (a in 0..1) for (b in 0..1) for (d in 0..1) {
            val wy = if (a == 1) qy.f else 256 - qy.f
            val wb = if (b == 1) qb.f else 256 - qb.f
            val wr = if (d == 1) qr.f else 256 - qr.f
            val w = wy * wb * wr
            if (w != 0) {
                val idx = (((qy.k + a) * 9 + (qb.k + b)) * 9 + (qr.k + d)) * 3 + c
                val v = (bytes[tableStart + idx].toInt() and 0xFF) * 4 // 6-bit -> 8-bit code
                acc += w.toLong() * v
            }
        }
        // lut9Sample returns Q8 (8-bit code * 256), matching lutc.c; convert to 0..255.
        out[c] = ((acc + (1L shl 15)) shr 16).toFloat() / 256f
    }
    return out
}

private data class Cell(val k: Int, val f: Int)

private fun cell(q8: Int): Cell {
    if (q8 <= 0) return Cell(0, 0)
    if (q8 >= (255 shl 8)) return Cell(7, 256)
    if (q8 >= (224 shl 8)) {
        val f2 = (q8 - (224 shl 8)) / 31
        return Cell(7, min(f2, 256))
    }
    val f = (q8 and ((32 shl 8) - 1)) shr 5
    return Cell(q8 shr 13, f)
}
