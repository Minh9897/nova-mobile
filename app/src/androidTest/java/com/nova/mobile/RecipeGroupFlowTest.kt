package com.nova.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.nova.mobile.recipe.Recipe
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class RecipeGroupFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val repo get() = (ui.activity.application as NovaApplication).container.repository
    private val original = Recipe(title = "Dawn", exportName = "Dawn", film = "Portrait 400", createdAt = 1)
    private val copy = Recipe(title = "Dawn copy", exportName = "Copy", film = original.film, createdAt = 2)
    private val warm = Recipe(title = "Warm", exportName = "Warm", film = original.film, wbAmber = 4, createdAt = 3)
    private val near = Recipe(title = "Dawn near", exportName = "Near", film = original.film, contrast = 2, createdAt = 4)

    private fun waitFor(text: String) {
        ui.waitUntil(8_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun click(text: String) {
        waitFor(text)
        ui.onNodeWithText(text).performClick()
    }

    private fun menu(recipe: Recipe) {
        ui.onNodeWithContentDescription("More actions for ${recipe.title}").performScrollTo().performClick()
    }

    @After fun cleanup() = runBlocking {
        for (recipe in listOf(original, copy, warm, near)) repo.deleteRecipeConfirmed(repo.deletePlan(recipe.id))
    }

    @Test fun groupCompareSeparateAndConfirmBeforeMerging() {
        runBlocking { repo.saveRecipe(original); repo.saveRecipe(copy) }
        waitFor("Flat")
        click("Flat")
        waitFor(copy.title)
        click("Grouped")
        ui.waitUntil(8_000) { ui.onAllNodesWithText(copy.title).fetchSemanticsNodes().isEmpty() }
        click(original.title)
        waitFor("Identical")
        menu(copy)
        click("Compare settings")
        click("Merge…")
        click("Cancel")
        assertNotNull(runBlocking { repo.recipe(copy.id) })
        click("Merge…")
        click("Merge")
        waitFor("1 recipe")
        assertNull(runBlocking { repo.recipe(copy.id) })

        runBlocking { repo.saveRecipe(warm) }
        click("88% similar to Dawn · Compare")
        ui.onNodeWithText("0 → 4").assertIsDisplayed()
        click("Group together")
        waitFor("Primary")
        menu(warm)
        click("Set as primary")
        ui.waitUntil(8_000) { ui.onAllNodesWithText(original.title).fetchSemanticsNodes().isEmpty() }
        click(warm.title)
        waitFor("Primary")
        menu(original)
        click("Decouple")
        waitFor("Kept separate")
        menu(warm)
        click("Group with…")
        ui.onNode(hasText(original.title) and hasAnyAncestor(isDialog())).performClick()
        click("Group (1)")
        waitFor("Primary")
        menu(warm)
        click("Ungroup all")
        click("Ungroup")
        ui.waitUntil(8_000) { ui.onAllNodesWithText("Kept separate").fetchSemanticsNodes().size == 2 }
        click("Flat")
        ui.onNodeWithText(original.title).assertIsDisplayed()
        ui.onNodeWithText(warm.title).assertIsDisplayed()

        runBlocking { repo.resetGrouping(original.id); repo.saveRecipe(near) }
        click("Grouped")
        waitFor("2 recipes")
        click(original.title)
        waitFor("99% similar")
        menu(near)
        click("Compare settings")
        click("Merge…")
        waitFor("Merge similar recipes?")
        click("Merge")
        waitFor("1 recipe")
        assertNull(runBlocking { repo.recipe(near.id) })
    }
}
