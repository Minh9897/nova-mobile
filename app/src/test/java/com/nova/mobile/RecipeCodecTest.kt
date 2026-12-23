package com.nova.mobile

import com.nova.mobile.recipe.LutAssetInfo
import com.nova.mobile.recipe.LutBase
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeCodec
import com.nova.mobile.recipe.RecipeFormatException
import com.nova.mobile.recipe.RecipeResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.zip.CRC32

class RecipeCodecTest {
    private val catalog = TestData.catalog
    private val warmAsset = LutAssetInfo("warm-id", "WARM", "WARM.CUB", "WARM", "aa", 68)
    private val resolver = RecipeResolver(catalog, listOf(warmAsset))
    private val resolverWithoutLut = RecipeResolver(catalog, emptyList())

    @Test fun encodeFixtureAExactBytes() {
        val recipe = Recipe(
            title = "Tokyo Sunset", exportName = "Tokyo Sunset",
            film = "Portrait 400", variant = null, strength = 85,
            lut = null, base = LutBase.CAMERA, lutOpacity = 100,
            filmWb = true, wbAmber = 3, wbGreen = -1,
            grainLevel = 2, grainType = 0,
            contrast = -10, shadows = 12, highlights = -15, midtones = 0, black = 0, white = 0,
            sat = listOf(8, 0, 0, -15, 0, 0, 0, 0),
            hue = listOf(0, 0, 0, 0, 0, -5, 0, 0),
        )
        val encoded = RecipeCodec.encode(recipe, resolver)
        assertEquals(TestData.fixtureA, encoded)
        assertEquals(214, encoded.toByteArray(Charsets.US_ASCII).size)

        val decoded = RecipeCodec.decodeText(TestData.fixtureA)
        assertEquals("Tokyo Sunset", decoded.exportName)
        assertEquals("Portrait 400", decoded.film)
        assertNull(decoded.variant)
        assertEquals(85, decoded.strength)
        assertNull(decoded.lut)
        assertEquals(LutBase.CAMERA, decoded.base)
        assertEquals(100, decoded.lutOpacity)
        assertTrue(decoded.filmWb)
        assertEquals(3, decoded.wbAmber)
        assertEquals(-1, decoded.wbGreen)
        assertEquals(2, decoded.grainLevel)
        assertEquals(0, decoded.grainType)
        assertEquals(listOf(-10, 12, -15, 0, 0, 0), listOf(decoded.contrast, decoded.shadows, decoded.highlights, decoded.midtones, decoded.black, decoded.white))
        assertEquals(listOf(8, 0, 0, -15, 0, 0, 0, 0), decoded.sat)
        assertEquals(listOf(0, 0, 0, 0, 0, -5, 0, 0), decoded.hue)
        val reencoded = RecipeCodec.encode(decoded.copy(exportName = decoded.title), resolver)
        assertEquals(TestData.fixtureA, reencoded)
    }

    @Test fun encodeFixtureBExactBytesAndMissingLutRefusal() {
        val recipe = Recipe(
            title = "Warm Test", exportName = "Warm Test",
            film = "Portrait 400", variant = null, strength = 85,
            lut = LutRef.Card("WARM"), base = LutBase.CAMERA, lutOpacity = 35,
            filmWb = true, wbAmber = 3, wbGreen = -1,
            grainLevel = 2, grainType = 0,
            contrast = -10, shadows = 12, highlights = -15, midtones = 0, black = 0, white = 0,
            sat = listOf(8, 0, 0, -15, 0, 0, 0, 0),
            hue = listOf(0, 0, 0, 0, 0, -5, 0, 0),
        )
        val encoded = RecipeCodec.encode(recipe, resolver)
        assertEquals(TestData.fixtureB, encoded)
        assertEquals(222, encoded.toByteArray(Charsets.US_ASCII).size)
        val decoded = RecipeCodec.decodeText(TestData.fixtureB)
        assertEquals(LutRef.Card("WARM"), decoded.lut)
        assertEquals(35, decoded.lutOpacity)

        // Removing the asset must produce a missing-LUT error, not a film-only success.
        val missing = resolverWithoutLut.resolve(recipe)
        assertFalse(missing.ok)
        assertTrue(missing.unresolved.any { it.message.contains("Missing card LUT 'WARM.CUB'") })
        try {
            RecipeCodec.encode(recipe, resolverWithoutLut)
            fail("encode must refuse a missing card LUT")
        } catch (e: RecipeFormatException) {
            assertTrue(e.message!!.contains("Missing card LUT"))
        }
    }

    @Test fun builtinLutAndNoncanonicalVariantRoundTrip() {
        val recipe = Recipe(
            title = "Variant & LUT", exportName = "Variant LUT",
            film = "Portrait 400", variant = "Kodak Portra 400 +", strength = 72,
            lut = LutRef.Builtin("Teal & Orange"), base = LutBase.CAMERA, lutOpacity = 55,
            filmWb = false, wbAmber = -4, wbGreen = 7,
            grainLevel = 4, grainType = 1,
            contrast = 20, shadows = -10, highlights = 8, midtones = -6, black = 12, white = 9,
            sat = listOf(-100, -50, 0, 50, 100, 12, -12, 3),
            hue = listOf(-24, -12, 0, 12, 24, -5, 5, -1),
        )
        val text = RecipeCodec.encode(recipe, resolver)
        val decoded = RecipeCodec.decodeText(text)
        assertEquals("Kodak Portra 400 +", decoded.variant)
        assertEquals(LutRef.Builtin("Teal & Orange"), decoded.lut)
        assertEquals(55, decoded.lutOpacity)
        assertEquals(false, decoded.filmWb)
        assertEquals(4, decoded.grainLevel)
        assertEquals(1, decoded.grainType)
        assertEquals(recipe.sat, decoded.sat)
        assertEquals(recipe.hue, decoded.hue)
        assertEquals(recipe.film, decoded.film)
    }

    @Test fun signedLimitsRoundTrip() {
        val recipe = Recipe(
            title = "Limits", exportName = "Limits",
            film = "Portrait 400", variant = null, strength = 0,
            lut = LutRef.Builtin("Identity (test)"), base = LutBase.CAMERA, lutOpacity = 0,
            filmWb = true, wbAmber = -12, wbGreen = 12,
            grainLevel = 4, grainType = 1,
            contrast = -50, shadows = 50, highlights = -50, midtones = 50, black = 30, white = 30,
            sat = listOf(-100, 100, -100, 100, -100, 100, -100, 100),
            hue = listOf(-24, 24, -24, 24, -24, 24, -24, 24),
        )
        val decoded = RecipeCodec.decodeText(RecipeCodec.encode(recipe, resolver))
        assertEquals(recipe.copy(id = decoded.id, createdAt = decoded.createdAt, updatedAt = decoded.updatedAt, title = decoded.title, exportName = decoded.exportName), decoded)
        // Maximum-size export alias (24 chars) still fits under 512 bytes.
        val longName = RecipeCodec.decodeText(RecipeCodec.encode(recipe.copy(exportName = "A".repeat(24)), resolver))
        assertEquals("A".repeat(24), longName.exportName)
    }

    @Test fun vlogBaseRulesAndCompanionLut() {
        val cardVlog = Recipe(
            title = "VLog Card", exportName = "VLog Card",
            film = null, lut = LutRef.Card("WARM"), base = LutBase.VLOG, lutOpacity = 80,
        )
        val decoded = RecipeCodec.decodeText(RecipeCodec.encode(cardVlog, resolver))
        assertEquals(LutBase.VLOG, decoded.base)
        assertEquals(LutRef.Card("WARM"), decoded.lut)

        // V-Log film requires its matching built-in companion explicitly.
        val vlogFilmNoLut = Recipe(title = "VLog Film", exportName = "VLog Film", film = "V-Log L")
        val res1 = resolver.resolve(vlogFilmNoLut)
        assertFalse(res1.ok)
        assertTrue(res1.errors.any { it.contains("companion LUT 'V-Log L V-Gamut'") })
        val vlogFilm = vlogFilmNoLut.copy(lut = LutRef.Builtin("V-Log L V-Gamut"))
        assertTrue(resolver.resolve(vlogFilm).ok)
        assertEquals(vlogFilm.lut, RecipeCodec.decodeText(RecipeCodec.encode(vlogFilm, resolver)).lut)

        val vlog709 = Recipe(title = "709", exportName = "709 Film", film = "V-Log L (709 colour)", lut = LutRef.Builtin("V-Log L lift"))
        assertTrue(resolver.resolve(vlog709).ok)
        val conflict = vlog709.copy(lut = LutRef.Builtin("Lift other"))
        assertFalse(resolver.resolve(conflict).ok)
    }

    @Test fun rejectsMalformedBytes() {
        val valid = TestData.fixtureA.toByteArray(Charsets.US_ASCII)
        // Flip one byte in a field value without updating CRC.
        assertReject(TestData.fixtureA.replace("Tokyo", "Xokyo").toByteArray(Charsets.US_ASCII), "CRC")
        // Truncate final LF.
        assertReject(valid.copyOf(valid.size - 1), "final LF")
        // Trailing bytes after checksum.
        assertReject(valid + "x".toByteArray(), "final LF")
        // BOM.
        assertReject(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + valid, "BOM")
        // CRLF.
        assertReject(TestData.fixtureA.replace("\n", "\r\n").toByteArray(Charsets.US_ASCII), "LF only")
        // Non-ASCII.
        assertReject(TestData.fixtureA.replace("Tokyo Sunset", "Tokyo Sūnset").toByteArray(Charsets.UTF_8), "non-ASCII")

        fun body(vararg lines: String): String = lines.joinToString("\n") + "\n"
        fun withCrc(body: String): ByteArray {
            val crc = CRC32().apply { update(body.toByteArray(Charsets.US_ASCII)) }.value
            return (body + "crc32=" + "%08X".format(crc) + "\n").toByteArray(Charsets.US_ASCII)
        }
        val baseLines = TestData.fixtureA.trimEnd('\n').lines().dropLast(1)
        fun mutate(index: Int, value: String): ByteArray = withCrc(baseLines.mapIndexed { i, s -> if (i == index) value else s }.joinToString("\n") + "\n")

        assertReject(withCrc("NOVA-RECIPE/2\n" + baseLines.drop(1).joinToString("\n") + "\n"), "version")
        assertReject(withCrc((baseLines + "name=Again").joinToString("\n") + "\n"), "15 lines")
        assertReject(mutate(5, "lut=card:../WARM.CUB"), "lut value")
        assertReject(mutate(5, "lut=card:warm.cub"), "lut value")
        assertReject(mutate(5, "lut=builtin:" + "X".repeat(20)), "lut value")
        assertReject(mutate(4, "strength=101"), "strength")
        assertReject(mutate(13, "hue=0,0,0,0,0,-5,0"), "exactly 8")
        assertReject(mutate(9, "wb=-0,0"), "negative zero")
        assertReject(mutate(4, "strength=085"), "canonical decimal")
        assertReject(mutate(4, "strength=+85"), "canonical decimal")
        assertReject(mutate(4, "strength=999999999999999999999"), "overflow")
        assertReject(mutate(6, "base=vlog"), "vlog")
        // vlog with a film must be rejected even with a fresh CRC.
        assertReject(withCrc("NOVA-RECIPE/1\nname=Bad\nfilm=Portrait 400\nvariant=-\nstrength=85\nlut=card:WARM.CUB\nbase=vlog\nlut_opacity=100\nfilm_wb=1\nwb=0,0\ngrain=0,0\ntone=0,0,0,0,0,0\nsat=0,0,0,0,0,0,0,0\nhue=0,0,0,0,0,0,0,0\n"), "vlog base replaces the film")
        assertReject(withCrc("NOVA-RECIPE/1\nname=Bad\nfilm=-\nvariant=-\nstrength=85\nlut=-\nbase=vlog\nlut_opacity=100\nfilm_wb=1\nwb=0,0\ngrain=0,0\ntone=0,0,0,0,0,0\nsat=0,0,0,0,0,0,0,0\nhue=0,0,0,0,0,0,0,0\n"), "only a card LUT")
    }

    private fun assertReject(bytes: ByteArray, fragment: String) {
        try {
            RecipeCodec.decode(bytes)
            fail("expected rejection containing '$fragment'")
        } catch (e: RecipeFormatException) {
            assertTrue("message '${e.message}' should contain '$fragment'", e.message!!.contains(fragment, ignoreCase = true))
        }
    }
}
