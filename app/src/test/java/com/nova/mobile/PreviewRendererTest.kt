package com.nova.mobile

import com.nova.mobile.lut.CubeData
import com.nova.mobile.lut.CubeParser
import com.nova.mobile.lut.NovaPack
import com.nova.mobile.recipe.LutBase
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.render.PreviewRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewRendererTest {
    private val renderer = PreviewRenderer(TestData.catalog)
    private fun argb(r: Int, g: Int, b: Int, a: Int = 255) = (a shl 24) or (r shl 16) or (g shl 8) or b
    private val patches = intArrayOf(
        argb(220, 40, 40), argb(40, 190, 60), argb(40, 80, 220),
        argb(230, 190, 160), argb(0, 0, 0), argb(255, 255, 255),
    )

    @Test fun identityRecipeLeavesPixelsUnchanged() {
        val r = renderer.render(patches, patches.size, 1, Recipe(grainLevel = 1), null, emptyMap())
        assertTrue(r.pixels.contentEquals(patches))
        assertTrue(r.warnings.isEmpty())
        assertTrue(r.approximate)
    }

    @Test fun cardLutBasePreservedAtZeroAndFullAt100() {
        // Cube maps every input to red (1,0,0).
        val redCubeText = "LUT_3D_SIZE 2\n" + "1 0 0\n".repeat(8)
        val redCube = CubeParser.parse(redCubeText.toByteArray())
        val base = Recipe(film = null, lut = LutRef.Card("RED"), base = LutBase.CAMERA)
        val at0 = renderer.render(patches, patches.size, 1, base.copy(lutOpacity = 0), null, mapOf("RED" to redCube))
        assertTrue(at0.pixels.contentEquals(patches))
        val at100 = renderer.render(patches, patches.size, 1, base.copy(lutOpacity = 100), null, mapOf("RED" to redCube))
        for (p in at100.pixels) {
            assertEquals(255, (p shr 16) and 0xFF)
            assertEquals(0, (p shr 8) and 0xFF)
            assertEquals(0, p and 0xFF)
        }
        val at35 = renderer.render(patches, patches.size, 1, base.copy(lutOpacity = 35), null, mapOf("RED" to redCube))
        // Blending is base + 35% * (table - base): black moves 35% toward the table's red.
        val black35 = at35.pixels[4]
        assertTrue(kotlin.math.abs(89 - ((black35 shr 16) and 0xFF)) <= 2)
        assertEquals(0, (black35 shr 8) and 0xFF)
        assertEquals(0, black35 and 0xFF)
        val red = at35.pixels[0]
        assertTrue(kotlin.math.abs((220 + (255 - 220) * 0.35f) - ((red shr 16) and 0xFF)) <= 1.5f)
        assertTrue(kotlin.math.abs((40 - 40 * 0.35f) - ((red shr 8) and 0xFF)) <= 1.5f)
    }

    @Test fun warmCubeFixtureChangesBlueChannelAndMissingAssetIsFlagged() {
        val cube = CubeParser.parse(TestData.warmCube.toByteArray())
        val r = Recipe(lut = LutRef.Card("WARM"), lutOpacity = 100, grainLevel = 1)
        val applied = renderer.render(patches, patches.size, 1, r, null, mapOf("WARM" to cube))
        assertTrue(applied.warnings.isEmpty())
        // WARM cube keeps R/G and scales B by 0.75: blue patch (40,80,220) -> ~ (40,80,165).
        val blue = applied.pixels[2]
        assertTrue(kotlin.math.abs(40 - ((blue shr 16) and 0xFF)) <= 2)
        assertTrue(kotlin.math.abs(80 - ((blue shr 8) and 0xFF)) <= 2)
        assertTrue(kotlin.math.abs((220 * 0.75f) - (blue and 0xFF)) <= 2)
        // Missing asset: explicit flag and LUT is not applied.
        val missing = renderer.render(patches, patches.size, 1, r, null, emptyMap())
        assertTrue(missing.warnings.any { it.contains("WARM.CUB") && it.contains("unavailable") })
        assertTrue(missing.pixels.contentEquals(patches))
    }

    @Test fun builtinLutAndFilmTableMissingAssetsFlagged() {
        val builtin = renderer.render(patches, patches.size, 1, Recipe(lut = LutRef.Builtin("Teal & Orange"), grainLevel = 1), null, emptyMap())
        assertTrue(builtin.warnings.any { it.contains("Teal & Orange") && it.contains("unavailable") })
        assertTrue(builtin.pixels.contentEquals(patches))

        val film = renderer.render(patches, patches.size, 1, Recipe(film = "Portrait 400", grainLevel = 1), null, emptyMap())
        assertTrue(film.warnings.any { it.contains("Kodak Portra 400") && it.contains("approximate") })
        // Approximate film still changes colour (punch/colour/warmth metadata).
        assertFalse(film.pixels.contentEquals(patches))
    }

    @Test fun builtinAndFilmPackPreviewDoesNotTurnPink() {
        val pack = NovaPack.parse(TestData.identityPackBytes())
        val gray = intArrayOf(argb(128, 128, 128))
        val lutRecipe = Recipe(lut = LutRef.Builtin("Identity (test)"), lutOpacity = 100, grainLevel = 1)
        val lutOut = renderer.render(gray, 1, 1, lutRecipe, pack, emptyMap()).pixels[0]
        assertTrue(kotlin.math.abs(128 - ((lutOut shr 16) and 0xFF)) <= 2)
        assertTrue(kotlin.math.abs(128 - ((lutOut shr 8) and 0xFF)) <= 2)
        assertTrue(kotlin.math.abs(128 - (lutOut and 0xFF)) <= 2)

        val film = TestData.catalog.filmsByName.getValue("Portrait 400")
        val filmLut = film.canonicalLut ?: film.variants.first()
        val filmPack = NovaPack.parse(TestData.identityPackBytes(filmLut))
        val filmRecipe = Recipe(film = "Portrait 400", variant = null, strength = 100, filmWb = false, grainLevel = 1)
        val filmOut = renderer.render(gray, 1, 1, filmRecipe, filmPack, emptyMap()).pixels[0]
        assertTrue(kotlin.math.abs(128 - ((filmOut shr 16) and 0xFF)) <= 2)
        assertTrue(kotlin.math.abs(128 - ((filmOut shr 8) and 0xFF)) <= 2)
        assertTrue(kotlin.math.abs(128 - (filmOut and 0xFF)) <= 2)
    }

    @Test fun filmStrengthZeroIsIdentityAndMonoDesaturates() {
        val film = Recipe(film = "Portrait 400", strength = 0, filmWb = false, grainLevel = 1)
        val r0 = renderer.render(patches, patches.size, 1, film, null, emptyMap())
        assertTrue(r0.pixels.contentEquals(patches))
        val mono = Recipe(film = "Fine Mono 100", strength = 100, grainLevel = 1)
        val rm = renderer.render(patches, patches.size, 1, mono, null, emptyMap())
        for (p in rm.pixels) {
            val red = (p shr 16) and 0xFF; val green = (p shr 8) and 0xFF; val blue = p and 0xFF
            assertTrue(kotlin.math.abs(red - green) <= 2)
            assertTrue(kotlin.math.abs(green - blue) <= 2)
        }
    }

    @Test fun wbToneColorAndGrainTransforms() {
        val src = intArrayOf(argb(120, 120, 120), argb(200, 100, 50), argb(40, 90, 170))
        // Amber WB: positive ab makes R up, B down.
        val wb = renderer.render(src, 3, 1, Recipe(wbAmber = 6, wbGreen = 0, grainLevel = 1), null, emptyMap())
        val p0 = wb.pixels[0]
        assertTrue(((p0 shr 16) and 0xFF) > 120)
        assertTrue((p0 and 0xFF) < 120)
        // Contrast increases separation between dark and bright.
        val flat = intArrayOf(argb(100, 100, 100), argb(160, 160, 160))
        val con = renderer.render(flat, 2, 1, Recipe(contrast = 40, grainLevel = 1), null, emptyMap())
        val d0 = (con.pixels[1] and 0xFF) - (con.pixels[0] and 0xFF)
        assertTrue(d0 > 60)
        // Saturation of green band affects green patch.
        val green = renderer.render(intArrayOf(argb(40, 190, 60)), 1, 1, Recipe(sat = listOf(0, 0, 0, -100, 0, 0, 0, 0), grainLevel = 1), null, emptyMap())
        val gp = green.pixels[0]
        val rgSpread = ((gp shr 8) and 0xFF) - (gp and 0xFF)
        assertTrue(rgSpread < 130)
        // Grain off leaves identity; high grain changes pixels deterministically.
        val off = renderer.render(patches, patches.size, 1, Recipe(grainLevel = 1, grainType = 0), null, emptyMap())
        assertTrue(off.pixels.contentEquals(patches))
        val grainA = renderer.render(patches, patches.size, 1, Recipe(id = "fixed", grainLevel = 4, grainType = 1), null, emptyMap())
        val grainB = renderer.render(patches, patches.size, 1, Recipe(id = "fixed", grainLevel = 4, grainType = 1), null, emptyMap())
        assertTrue(grainA.pixels.contentEquals(grainB.pixels))
        assertFalse(grainA.pixels.contentEquals(patches))
    }
}
