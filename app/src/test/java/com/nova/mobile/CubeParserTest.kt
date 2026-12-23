package com.nova.mobile

import com.nova.mobile.lut.CubeParser
import com.nova.mobile.lut.CubeParseException
import com.nova.mobile.lut.NovaPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CubeParserTest {
    @Test fun parsesSize2FixtureAndSamplesFullTable() {
        val cube = CubeParser.parse(TestData.warmCube.toByteArray())
        assertEquals(2, cube.size)
        assertEquals(24, cube.data.size)
        // Red changes fastest: node (r=1,g=0,b=0) is 1,0,0.
        assertEquals(1f, CubeParser.nodeValue(cube, 1, 0, 0)[0], 0f)
        assertEquals(0f, CubeParser.nodeValue(cube, 1, 0, 0)[1], 0f)
        // Node (0,0,1) has blue 0.75.
        assertEquals(0.75f, CubeParser.nodeValue(cube, 0, 0, 1)[2], 0f)
        // Exact corners use the table at 100%.
        val corner = CubeParser.sample(cube, 1f, 1f, 1f)
        assertEquals(1f, corner[0], 1e-6f); assertEquals(1f, corner[1], 1e-6f); assertEquals(0.75f, corner[2], 1e-6f)
        val black = CubeParser.sample(cube, 0f, 0f, 0f)
        assertEquals(0f, black[0], 1e-6f); assertEquals(0f, black[1], 1e-6f); assertEquals(0f, black[2], 1e-6f)
        // Midpoint trilinear interpolation.
        val mid = CubeParser.sample(cube, 0.5f, 0.5f, 0.5f)
        assertEquals(0.5f, mid[0], 1e-5f)
        assertEquals(0.5f, mid[1], 1e-5f)
        assertEquals(0.375f, mid[2], 1e-5f)
        assertEquals("WARM", TestData.warmCube.let { "WARM" })
    }

    @Test fun acceptsSize65AndValidDomain() {
        val n = 65
        val sb = StringBuilder("TITLE \"LUT65\"\nLUT_3D_SIZE 65\nDOMAIN_MIN 0 0 0\nDOMAIN_MAX 1 1 1\n")
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
            sb.append(r / 64f).append(' ').append(g / 64f).append(' ').append(b / 64f).append('\n')
        }
        val cube = CubeParser.parse(sb.toString().toByteArray())
        assertEquals(65, cube.size)
        assertEquals(65 * 65 * 65 * 3, cube.data.size)
        assertEquals("LUT65", cube.title)
        val end = CubeParser.sample(cube, 1f, 0.5f, 0f)
        assertEquals(1f, end[0], 1e-4f); assertEquals(0.5f, end[1], 1e-4f); assertEquals(0f, end[2], 1e-4f)
    }

    @Test fun validNonUnitDomain() {
        val text = "LUT_3D_SIZE 2\nDOMAIN_MIN -1 -1 -1\nDOMAIN_MAX 1 1 1\n" +
            "0 0 0\n0 0 0\n0 0 0\n0 0 0\n0 0 0\n0 0 0\n0 0 0\n1 1 1\n"
        val cube = CubeParser.parse(text.toByteArray())
        assertEquals(2, cube.size)
        assertEquals(-1f, cube.domainMin[0], 0f)
        assertEquals(1f, CubeParser.sample(cube, 1f, 1f, 1f)[0], 1e-6f)
    }

    @Test fun rejectsInvalidInputs() {
        assertBad("LUT_3D_SIZE 1\n" + "0 0 0\n", "outside")
        assertBad("LUT_3D_SIZE 66\n", "outside")
        assertBad("LUT_1D_SIZE 16\n", "1D")
        assertBad("0 0 0\n", "before LUT_3D_SIZE")
        assertBad("LUT_3D_SIZE 2\n0 0 0\n", "exactly 8 RGB triples")
        assertBad("LUT_3D_SIZE 2\n" + "0 0 0\n".repeat(9), "exactly 8 RGB triples")
        assertBad("LUT_3D_SIZE 2\n" + "0 0\n".repeat(8), "exactly 3")
        assertBad("LUT_3D_SIZE 2\n" + "0 NaN 0\n".repeat(8), "non-finite")
        assertBad("LUT_3D_SIZE 2\nDOMAIN_MIN 0 0 0\nDOMAIN_MAX 0 1 1\n" + "0 0 0\n".repeat(8), "invalid domain")
        assertBad("LUT_3D_SIZE 2\nUNKNOWN 3\n" + "0 0 0\n".repeat(8), "unsupported keyword")
        assertBad("LUT_3D_SIZE 2\nLUT_3D_SIZE 2\n" + "0 0 0\n".repeat(8), "duplicate")
        assertBad("", "empty")
        assertBad("LUT_3D_SIZE 2\n" + "0 0 0\n".repeat(8) + "LUT_3D_SIZE 2\n", "unexpected keyword after")
        // Oversized input rejected before parsing.
        try {
            CubeParser.parse(ByteArray(CubeParser.MAX_FILE_BYTES + 1) { ' '.code.toByte() })
            fail("oversized must be rejected")
        } catch (e: CubeParseException) {
            assertTrue(e.message!!.contains("larger than"))
        }
        // Truncated file with declared size 2 and 7 triples.
        assertBad("LUT_3D_SIZE 2\n" + "0 0 0\n".repeat(7), "exactly 8")
    }

    private fun assertBad(text: String, fragment: String) {
        try {
            CubeParser.parse(text.toByteArray())
            fail("expected rejection containing '$fragment' for: ${text.take(40)}")
        } catch (e: CubeParseException) {
            assertTrue("message '${e.message}' should contain '$fragment'", e.message!!.contains(fragment, ignoreCase = true))
        }
    }

    @Test fun novaPackParserValidatesSyntheticPack() {
        fun u16(v: Int) = byteArrayOf((v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte())
        val rs = 2212
        val bytes = ByteArray(8 + 2 * rs)
        "NLUT".toByteArray().copyInto(bytes, 0)
        u16(2).copyInto(bytes, 4); u16(rs).copyInto(bytes, 6)
        fun rec(i: Int, name: String, group: Int, fill: Int) {
            val off = 8 + i * rs
            name.toByteArray().copyInto(bytes, off)
            bytes[off + 20] = group.toByte()
            for (k in 0 until 2187) bytes[off + 24 + k] = fill.toByte()
        }
        rec(0, "Identity (test)", 0, 8)
        rec(1, "Warm film", 0, 16)
        val pack = NovaPack.parse(bytes)
        assertEquals(listOf("Identity (test)", "Warm film"), pack.names)
        assertTrue(pack.contains("Warm film"))
        assertEquals(2187, pack.table("Warm film")!!.size)
        assertNotNull(pack.sampleRgb("Warm film", 128f, 128f, 128f))
        assertNull(pack.sampleRgb("Missing", 0f, 0f, 0f))

        // Identity 9-cube must return identity colours (regression: Q8 output was not
        // divided by 256, clipping every sampled colour to magenta/pink 255,0,255).
        val identity = NovaPack.parse(TestData.identityPackBytes())
        val gray = identity.sampleRgb("Identity (test)", 128f, 128f, 128f)!!
        assertEquals(128f / 255f, gray[0], 0.006f); assertEquals(128f / 255f, gray[1], 0.006f); assertEquals(128f / 255f, gray[2], 0.006f)
        val red = identity.sampleRgb("Identity (test)", 220f, 40f, 40f)!!
        assertEquals(220f / 255f, red[0], 0.01f); assertEquals(40f / 255f, red[1], 0.01f); assertEquals(40f / 255f, red[2], 0.01f)

        try { NovaPack.parse(byteArrayOf(1, 2, 3)); fail() } catch (e: Exception) { assertTrue(e.message!!.contains("too short")) }
        try { NovaPack.parse("XXXX".toByteArray() + bytes.copyOfRange(4, bytes.size)); fail() } catch (e: Exception) { assertTrue(e.message!!.contains("NLUT")) }
        try { NovaPack.parse(bytes.copyOf(bytes.size - 10)); fail() } catch (e: Exception) { assertTrue(e.message!!.contains("truncated")) }
    }
}
