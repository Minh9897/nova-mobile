package com.nova.mobile

import com.nova.mobile.data.GroupChoice
import com.nova.mobile.data.RecipeGroups
import com.nova.mobile.data.NovaRepository
import com.nova.mobile.recipe.LutBase
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeResolution
import com.nova.mobile.recipe.RecipeSimilarity
import com.nova.mobile.ui.LibraryRow
import com.nova.mobile.ui.libraryRows
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeGroupsTest {
    private val a = Recipe(id = "a", title = "Original", exportName = "A", createdAt = 1)
    private val b = a.copy(id = "b", title = "Copy", exportName = "B", favorite = true,
        createdAt = 2, updatedAt = 5, draft = true, tags = listOf("test"), description = "Notes")

    @Test fun metadataIsIgnoredButEveryIndividualSettingIsCompared() {
        assertEquals(100, RecipeSimilarity.score(a, b))
        assertTrue(RecipeSimilarity.differences(a, b).isEmpty())
        val changed = listOf(
            b.copy(film = "Film"), b.copy(variant = "Other"), b.copy(base = LutBase.VLOG),
            b.copy(lut = LutRef.Builtin("Warm")), b.copy(strength = 99), b.copy(lutOpacity = 99),
            b.copy(filmWb = false), b.copy(wbAmber = 1), b.copy(wbGreen = -1),
            b.copy(grainLevel = 1), b.copy(grainType = 1), b.copy(contrast = -1), b.copy(shadows = 1),
            b.copy(highlights = -1), b.copy(midtones = 1), b.copy(black = 1), b.copy(white = 1),
        ) + a.sat.indices.flatMap { i ->
            val band = List(8) { if (it == i) 1 else 0 }
            listOf(b.copy(sat = band), b.copy(hue = band))
        }
        val labels = changed.map {
            assertTrue(RecipeSimilarity.score(a, it) < 100)
            assertEquals(RecipeSimilarity.score(a, it), RecipeSimilarity.score(it, a))
            RecipeSimilarity.differences(a, it).single().label
        }
        assertEquals(changed.size, labels.distinct().size)
        assertEquals(listOf("Blue / Amber", "Contrast"), RecipeSimilarity.differences(a,
            b.copy(contrast = 2, wbAmber = 1)).map { it.label })
    }

    @Test fun stablePrimaryLimitsChainingAndOnlyOffersModerateChanges() {
        val near = b.copy(contrast = 20)
        val further = a.copy(id = "c", createdAt = 3, contrast = 35)
        val results = RecipeGroups.build(listOf(further, near, a), emptyList())
        assertEquals(listOf(a, near), results.byRecipe.getValue(b.id).members)
        assertEquals(a, results.suggestions[further.id])
        assertNull(results.byRecipe[further.id])
        assertEquals(results, RecipeGroups.build(listOf(a, near, further), emptyList()))
        val laterCopy = near.copy(id = "d", createdAt = 4)
        val withCopy = RecipeGroups.build(listOf(a, near, further, laterCopy), emptyList())
        assertEquals(withCopy.byRecipe[near.id], withCopy.byRecipe[laterCopy.id])
        assertEquals(75, RecipeSimilarity.score(a, b.copy(strength = 50)))
        assertEquals(a, RecipeGroups.build(listOf(a, b.copy(strength = 50)), emptyList()).suggestions[b.id])
        for (different in listOf(b.copy(strength = 49), b.copy(wbGreen = -12), b.copy(film = "Film"),
            b.copy(variant = "Other"), b.copy(lut = LutRef.Card("WARM")), b.copy(base = LutBase.VLOG))) {
            assertEquals(RecipeGroups(), RecipeGroups.build(listOf(a, different), emptyList()))
        }
    }

    @Test fun manualGroupingSurvivesEditsAndCanLoseItsPrimary() {
        val c = a.copy(id = "c", createdAt = 3, contrast = 50, wbGreen = 10)
        val choices = listOf(GroupChoice(a.id, "p"), GroupChoice(b.id, "p", true), GroupChoice(c.id, "p"))
        val edited = a.copy(film = "Another")
        val groups = RecipeGroups.build(listOf(edited, b, c), choices)
        assertEquals(b, groups.byRecipe.getValue(c.id).primary)
        val detached = RecipeGroups.build(listOf(edited, b, c), choices + GroupChoice(b.id, null))
        assertEquals(edited, detached.byRecipe.getValue(c.id).primary)
        assertEquals(setOf(b.id), detached.separate)
        assertNull(detached.byRecipe[b.id])
        val automatic = RecipeGroups.build(listOf(a, b), listOf(GroupChoice(b.id, null)))
        assertTrue(automatic.byRecipe.isEmpty())
        assertTrue(automatic.suggestions.isEmpty())
    }

    @Test fun filteredResultsNeverHideMatchesBehindMissingPrimary() {
        val c = b.copy(id = "c")
        val groups = RecipeGroups.build(listOf(a, b, c), emptyList())
        val items = listOf(c, a, b).map { LibraryItem(it, RecipeResolution(), emptyList(), emptyList()) }
        assertTrue(libraryRows(items, groups, emptySet()).single() is LibraryRow.Header)
        assertEquals(listOf("group:a", "a", "b", "c"), libraryRows(items, groups, setOf("a")).map { it.key })
        assertEquals(listOf("c", "b"), libraryRows(items.filter { it.recipe.favorite }, groups, emptySet()).map { it.key })
        assertEquals("a", libraryRows(items.filter { !it.recipe.favorite }, groups, emptySet()).single().key)
    }

    @Test fun mergingRejectsStaleMetadataDissimilarRecipesAndSelfAndMovesOnlyAffectedSlots() = runTest {
        val repo = NovaRepository(FakeNovaDao(), FakeBlobStore(), TestData.catalog)
        repo.saveRecipe(a)
        repo.saveRecipe(b)
        val saved = repo.recipe(a.id)!!
        val duplicate = repo.recipe(b.id)!!
        repo.assignSlot(1, a.id)
        repo.assignSlot(3, b.id)
        repo.assignSlot(8, b.id)
        repo.markSlotExported(3, b.id, "card-fingerprint")
        assertFalse(repo.mergeRecipes(saved, saved))
        repo.saveRecipe(duplicate.copy(contrast = 70))
        assertFalse(repo.mergeRecipes(saved, repo.recipe(b.id)!!))
        repo.saveRecipe(duplicate.copy(contrast = 20))
        val similar = repo.recipe(b.id)!!
        assertEquals(92, RecipeSimilarity.score(saved, similar))
        repo.saveRecipe(similar.copy(description = "Edited"))
        assertFalse(repo.mergeRecipes(saved, similar))
        assertEquals(listOf(3, 8), repo.deletePlan(b.id).affectedSlots)
        val current = repo.recipe(b.id)!!
        assertTrue(repo.mergeRecipes(saved, current))
        assertFalse(repo.mergeRecipes(saved, current))
        assertEquals(listOf(1, 3, 8), repo.deletePlan(a.id).affectedSlots)
        assertEquals("card-fingerprint", repo.slotStatesNow()[2].exportedFingerprint)
        assertEquals(listOf(saved), repo.recipesNow())
    }
}
