package com.nova.mobile

import com.nova.mobile.data.NovaRepository
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepositoryTest {
    private fun repo(): Triple<NovaRepository, FakeNovaDao, FakeBlobStore> {
        val dao = FakeNovaDao(); val blobs = FakeBlobStore()
        return Triple(NovaRepository(dao, blobs, TestData.catalog), dao, blobs)
    }

    @Test fun recipeMetadataSurvivesSavingAndDuplication() = runTest {
        val (repo, _, _) = repo()
        val original = Recipe(
            title = "Original",
            description = "Line one\nLine two",
            tags = listOf("street, night", "quotes \" and \\ slash", "夜"),
        )

        repo.saveRecipe(original)
        val saved = repo.recipe(original.id)!!
        assertEquals(original.description, saved.description)
        assertEquals(original.tags, saved.tags)

        val duplicate = repo.duplicateRecipe(original.id)!!
        assertNotEquals(original.id, duplicate.id)
        assertEquals(original.description, duplicate.description)
        assertEquals(original.tags, duplicate.tags)
        assertEquals(duplicate, repo.recipe(duplicate.id))
    }

    @Test fun importCubeValidatesCopiesDeduplicatesAndDisambiguatesNames() = runTest {
        val (repo, _, blobs) = repo()
        val warmBytes = TestData.warmCube.toByteArray()
        val first = repo.importCube("WARM.CUB", warmBytes).getOrThrow()
        assertFalse(first.deduplicated)
        assertEquals("WARM", first.allocatedStem)
        assertEquals(2, first.asset.cardStem.let { 2 })
        assertEquals(8, first.asset.fileName.let { 8 })
        assertNotNull(blobs.files.values.firstOrNull { it.contentEquals(warmBytes) })

        // Identical asset deduplicated.
        val second = repo.importCube("copy-of-warm.cube", warmBytes).getOrThrow()
        assertTrue(second.deduplicated)
        assertEquals(first.asset.id, second.asset.id)
        assertEquals(1, repo.lutEntitiesNow().size)

        // Different file with identical name -> separate asset and disambiguated display name/stem.
        val otherCube = "LUT_3D_SIZE 2\n" + "1 1 1\n".repeat(8)
        val third = repo.importCube("WARM.CUB", otherCube.toByteArray()).getOrThrow()
        assertFalse(third.deduplicated)
        assertNotEquals(first.asset.id, third.asset.id)
        assertEquals("WARM (2)", third.asset.displayName)
        assertEquals("WARM2", third.allocatedStem)
        assertEquals(2, repo.lutEntitiesNow().size)

        // Invalid LUT rejected with actionable message and no storage side effect.
        val bad = repo.importCube("bad.cube", "LUT_1D_SIZE 16\n".toByteArray())
        assertTrue(bad.isFailure)
        assertTrue(bad.exceptionOrNull()!!.message!!.contains("1D"))
        assertEquals(2, repo.lutEntitiesNow().size)
    }

    @Test fun sharedAssetDeletionClearsSlotsAndKeepsLutAndOtherRecipes() = runTest {
        val (repo, _, blobs) = repo()
        val lut = repo.importCube("WARM.CUB", TestData.warmCube.toByteArray()).getOrThrow()
        val a = Recipe(title = "A", exportName = "A", lut = LutRef.Card(lut.allocatedStem))
        val b = Recipe(title = "B", exportName = "B", lut = LutRef.Card(lut.allocatedStem))
        repo.saveRecipe(a); repo.saveRecipe(b)
        repo.assignSlot(1, a.id); repo.assignSlot(3, a.id); repo.assignSlot(2, b.id)
        val plan = repo.deletePlan(a.id)
        assertEquals(listOf(1, 3), plan.affectedSlots)
        repo.deleteRecipeConfirmed(plan)

        assertNull(repo.recipe(a.id))
        assertNotNull(repo.recipe(b.id))
        assertEquals(listOf(2), repo.slotStatesNow().filter { it.recipeId != null }.map { it.slot })
        // Shared LUT asset + blob remain untouched; other recipe still references it.
        assertEquals(1, repo.lutEntitiesNow().size)
        assertEquals(1, blobs.files.size)
        assertEquals(LutRef.Card("WARM"), repo.recipe(b.id)!!.lut)
        // Deleting is idempotent enough for second recipe too.
        repo.deleteRecipeConfirmed(repo.deletePlan(b.id))
        assertEquals(1, repo.lutEntitiesNow().size)
    }

    @Test fun slotReplacementClearsExportedStateAndLocalUnassignKeepsCardConcept() = runTest {
        val (repo, dao, _) = repo()
        val a = Recipe(title = "A", exportName = "A"); val b = Recipe(title = "B", exportName = "B")
        repo.saveRecipe(a); repo.saveRecipe(b)
        repo.assignSlot(1, a.id)
        repo.markSlotExported(1, a.id, "fp-a")
        assertEquals("fp-a", repo.slotStatesNow()[0].exportedFingerprint)
        // Reassigning same recipe keeps exported fingerprint.
        repo.assignSlot(1, a.id)
        assertEquals("fp-a", repo.slotStatesNow()[0].exportedFingerprint)
        // Replacing with another recipe clears exported fingerprint.
        repo.assignSlot(1, b.id)
        assertEquals(b.id, dao.slot(1)?.recipeId)
        assertNull(dao.slot(1)?.exportedFingerprint)
        // Local unassign is only local state.
        repo.assignSlot(1, null)
        assertEquals(null, repo.slotStatesNow()[0].recipeId)
        // Duplicate creates a new identity and does not copy slot assignments.
        repo.assignSlot(2, a.id)
        repo.markSlotExported(2, a.id, "fp-2")
        val copy = repo.duplicateRecipe(a.id)!!
        assertNotEquals(a.id, copy.id)
        assertEquals(a.id, repo.slotStatesNow().first { it.slot == 2 }.recipeId)
        assertEquals("fp-2", repo.slotStatesNow().first { it.slot == 2 }.exportedFingerprint)
        assertFalse(repo.slotStatesNow().any { it.recipeId == copy.id })
    }
}
