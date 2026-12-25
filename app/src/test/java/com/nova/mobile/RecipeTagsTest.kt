package com.nova.mobile

import com.nova.mobile.recipe.Recipe
import com.nova.mobile.ui.addTags
import com.nova.mobile.ui.matchesFilters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeTagsTest {
    private val recipe = Recipe(title = "Portra", tags = listOf("Street", " night "), favorite = true)

    @Test fun matchAnyAndAllUseWholeTagsIgnoringCaseAndOuterWhitespace() {
        val partial = listOf("STREET", "Portrait")
        assertTrue(recipe.matchesFilters("", false, partial, matchAll = false))
        assertFalse(recipe.matchesFilters("", false, partial, matchAll = true))
        assertTrue(recipe.matchesFilters("", false, listOf("street", "Night"), matchAll = true))
        assertFalse(recipe.matchesFilters("", false, listOf("tree"), matchAll = false))
        assertTrue(Recipe().matchesFilters("", false, emptyList(), matchAll = false))
        assertTrue(Recipe().matchesFilters("", false, emptyList(), matchAll = true))
    }

    @Test fun tagFilterCombinesWithSearchAndFavorites() {
        val tags = listOf("Street", "Night")
        assertTrue(recipe.matchesFilters("portra", true, tags, true))
        assertFalse(recipe.matchesFilters("studio", true, tags, true))
        assertFalse(recipe.copy(favorite = false).matchesFilters("portra", true, tags, false))
    }

    @Test fun entryReusesSpellingAndPreservesExistingTagsContainingCommas() {
        val known = listOf("Street", "street, night", "夜")
        val selected = addTags(emptyList(), " Street, NIGHT ", known)
        assertEquals(listOf("street, night"), selected)
        assertEquals(listOf("street, night", "Street", "夜", "Blue hour"),
            addTags(selected, " street, STREET, ,夜, Blue hour, blue HOUR,", known))
        assertEquals(selected, addTags(selected, " , ", known))
    }
}
