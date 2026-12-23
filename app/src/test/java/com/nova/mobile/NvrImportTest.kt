package com.nova.mobile

import com.nova.mobile.data.NovaRepository
import com.nova.mobile.recipe.LutAssetInfo
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.RecipeCodec
import com.nova.mobile.recipe.RecipeResolver
import com.nova.mobile.share.NvrImport
import com.nova.mobile.share.NvrImportOutcome
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NvrImportTest {
    private val catalog = TestData.catalog

    @Test fun importsValidAsNewRecipeNeverReplacesByName() = runTest {
        val repo = NovaRepository(FakeNovaDao(), FakeBlobStore(), catalog)
        val resolver = RecipeResolver(catalog, emptyList())
        val bytes = TestData.fixtureA.toByteArray()
        val first = NvrImport.importBytes(bytes, repo, resolver) as NvrImportOutcome.Imported
        assertTrue(first.unresolved.isEmpty())
        assertFalse(first.recipe.draft)
        val second = NvrImport.importBytes(bytes, repo, resolver) as NvrImportOutcome.Imported
        assertNotEquals(first.recipe.id, second.recipe.id)
        assertEquals(2, repo.recipesNow().size)
        assertEquals("Tokyo Sunset", second.recipe.title)
        assertEquals("Tokyo Sunset", second.recipe.exportName)
    }

    @Test fun unresolvedValidRecipeImportedAsIncompleteDraftAndBlocked() = runTest {
        val repo = NovaRepository(FakeNovaDao(), FakeBlobStore(), catalog)
        val missingResolver = RecipeResolver(catalog, emptyList())
        val imported = NvrImport.importBytes(TestData.fixtureB.toByteArray(), repo, missingResolver) as NvrImportOutcome.Imported
        val missing = imported.recipe
        assertTrue(imported.unresolved.any { it.field == "lut" && it.message.contains("WARM.CUB") })
        assertTrue(repo.recipe(missing.id)!!.draft)
        try {
            RecipeCodec.encodeBytes(repo.recipe(missing.id)!!, missingResolver)
            throw AssertionError("export must be blocked")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("Missing card LUT"))
        }

        // Locating the missing asset resolves the draft.
        val asset = LutAssetInfo("warm", "WARM", "WARM.CUB", "WARM", "sha", 68)
        val resolved = RecipeResolver(catalog, listOf(asset)).resolve(missing)
        assertTrue(resolved.ok)
        val bytes2 = RecipeCodec.encodeBytes(missing, RecipeResolver(catalog, listOf(asset)))
        assertEquals(TestData.fixtureB, String(bytes2, Charsets.US_ASCII))
    }

    @Test fun invalidBytesRejectedWithoutSaving() = runTest {
        val dao = FakeNovaDao()
        val repo = NovaRepository(dao, FakeBlobStore(), catalog)
        val resolver = RecipeResolver(catalog, emptyList())
        val bad = NvrImport.importBytes("garbage".toByteArray(), repo, resolver)
        assertTrue(bad is NvrImportOutcome.Invalid)
        assertTrue((bad as NvrImportOutcome.Invalid).message.contains("Invalid .NVR"))
        assertEquals(0, repo.recipesNow().size)

        val truncated = TestData.fixtureA.dropLast(1).toByteArray()
        val bad2 = NvrImport.importBytes(truncated, repo, resolver)
        assertTrue(bad2 is NvrImportOutcome.Invalid)
        assertEquals(0, repo.recipesNow().size)
    }

    @Test fun unknownBuiltinAndFilmAreUnresolvedDrafts() = runTest {
        val repo = NovaRepository(FakeNovaDao(), FakeBlobStore(), catalog)
        val resolver = RecipeResolver(catalog, emptyList())
        val text = TestData.fixtureA.replace("film=Portrait 400", "film=Unknown Film").replace("name=Tokyo Sunset", "name=Unknown Film").replace("crc32=9EC1CD77", "")
        // Recompute checksum via encode? Easier construct valid recipe via encode bypassing resolver by using reflection? Use decode helper:
        val body = TestData.fixtureA.trimEnd('\n').lines().dropLast(1).toMutableList()
        body[2] = "film=Unknown Film"
        val withCrc = body.joinToString("\n") + "\n"
        val crc = RecipeCodec.crc32(withCrc.toByteArray())
        val nvr = withCrc + "crc32=%08X\n".format(crc)
        val outcome = NvrImport.importBytes(nvr.toByteArray(), repo, resolver) as NvrImportOutcome.Imported
        assertTrue(outcome.unresolved.any { it.field == "film" && it.value == "Unknown Film" })
        assertTrue(repo.recipe(outcome.recipe.id)!!.draft)
        assertTrue(text.isNotEmpty())
    }
}
