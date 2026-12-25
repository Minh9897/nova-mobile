package com.nova.mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.nova.mobile.recipe.Recipe
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class RecipeFlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val repo get() = (ui.activity.application as NovaApplication).container.repository
    private val both = Recipe(title = "UX fixture Dawn", exportName = "Dawn", tags = listOf("UX red", "UX blue"), contrast = 35)
    private val one = Recipe(title = "UX fixture Noon", exportName = "Noon", tags = listOf("UX red"))

    private fun pressBack() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        ui.waitForIdle()
    }
    private fun text(value: String) = ui.onNodeWithText(value)
    private fun click(value: String) = text(value).performClick()
    private fun waitFor(value: String) {
        ui.waitUntil(5_000) { ui.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }
    }

    @Before fun setup() {
        runBlocking {
            repo.saveRecipe(one)
            repo.saveRecipe(both)
        }
        waitFor("Search recipes, tags, films or LUTs")
        text("Search recipes, tags, films or LUTs").performTextInput("UX fixture")
        ui.activityRule.scenario.onActivity { it.currentFocus?.clearFocus() }
        waitFor(both.title)
    }

    @After fun cleanup() = runBlocking {
        for (recipe in listOf(one, both)) repo.deleteRecipeConfirmed(repo.deletePlan(recipe.id))
    }

    @Test fun filteredGalleryComparesAndReturnsFromEditorWithSelection() {
        click("All tags")
        text("Search tags").performTextInput("UX")
        ui.onNode(hasText("UX red") and hasAnyAncestor(isDialog())).performClick()
        click("UX blue")
        click("Any (OR)")
        click("Apply")
        text("2 recipes").assertIsDisplayed()
        click("Any (OR): UX red · UX blue")
        click("All (AND)")
        click("Apply")
        text("1 recipe").assertIsDisplayed()
        click("Recipe gallery")
        click(both.title)
        val preview = "Approximate preview of ${both.title}"
        fun image(label: String) = ui.onNodeWithContentDescription(label)
        ui.waitUntil(10_000) { runCatching { image(preview).fetchSemanticsNode() }.isSuccess }
        image(preview).performClick()
        image("Original photo").assertIsDisplayed().performClick()
        image(preview).performTouchInput { down(center) }
        ui.mainClock.advanceTimeBy(800)
        image("Original photo").assertIsDisplayed().performTouchInput { up() }
        image(preview).assertIsDisplayed()
        click("Edit recipe")
        waitFor("Recipe name")
        text("Description").performTextInput("Updated")
        click("Save")
        waitFor("Edit recipe")
        text("Edit recipe").assertIsDisplayed().performClick()
        waitFor("Updated")
        ui.onNodeWithContentDescription("Back").performClick()
        waitFor("Edit recipe")
        click("Edit recipe")
        waitFor("Recipe name")
        text("Description").performTextReplacement("Discard me")
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        click("Discard")
        waitFor("Edit recipe")
        pressBack()
        text("All (AND): UX red · UX blue").assertIsDisplayed()
        text("1 recipe").assertIsDisplayed()
        click("Clear filters")
        text("All tags").assertIsDisplayed()
    }

    @Test fun libraryPreviewEditsExistingAndNewTagsAndValidatesBeforeLeaving() {
        text("Search recipes, tags, films or LUTs").performTextReplacement("UX fixture N")
        click("Preview")
        click("Edit recipe")
        waitFor("Recipe name")
        text("Edit tags").performScrollTo().performClick()
        text("Find or add tags").performTextInput("UX blu")
        click("UX blue")
        text("Find or add tags").performTextReplacement("UX gold, ux GOLD")
        text("Find or add tags").performImeAction()
        text("UX gold").assertIsOn()
        click("Apply")
        text("Recipe name").performScrollTo().performTextReplacement("")
        click("Save")
        text("Title is required").assertExists()
        text("Recipe name").performTextReplacement(one.title)
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNode(hasText("Save") and hasAnyAncestor(isDialog())).performClick()
        waitFor("UX red · UX blue · UX gold")
        click(one.title)
        waitFor("Recipe name")
        pressBack()
        text("UX red · UX blue · UX gold").assertExists()
        text("Recipe gallery").assertIsDisplayed()
    }
}
