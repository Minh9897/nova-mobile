package com.nova.mobile

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.atomic.AtomicReference

class CustomLutTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) {
        ui.waitUntil(8_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    @Suppress("DEPRECATION")
    @Test fun shareOriginalAndRemoveOnlyAfterLastReferenceAndConfirmation() {
        val container = (ui.activity.application as NovaApplication).container
        val repo = container.repository
        val resolver = ui.activity.contentResolver
        val bytes = ("# CustomLutTest\nLUT_3D_SIZE 2\n" + "0 0 0\n".repeat(8)).toByteArray()
        val result = runBlocking { repo.importCube("00 Test look.cube", bytes).getOrThrow() }
        check(!result.deduplicated)
        val asset = runBlocking { repo.lut(result.asset.id)!! }
        val recipe = Recipe(title = "Test dusk", lut = LutRef.Card(asset.cardStem.lowercase()))
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val chooser = AtomicReference<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_CHOOSER) return null
                chooser.set(intent)
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            runBlocking {
                repo.saveRecipe(recipe)
                assertTrue(runCatching { repo.removeLut(asset.id) }.exceptionOrNull() is IllegalStateException)
                assertEquals(asset, repo.lut(asset.id))
            }
            ui.onNodeWithText("LUTs").performClick()
            waitFor("Used by ${recipe.title}")
            ui.onNodeWithContentDescription("Remove ${asset.displayName}").performClick()
            ui.onNodeWithText("LUT in use").assertIsDisplayed()
            ui.onNodeWithText("OK").performClick()
            ui.onNodeWithContentDescription("Share ${asset.displayName}").performClick()
            ui.waitUntil(8_000) { chooser.get() != null }
            val send = chooser.get().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
            assertEquals(Intent.ACTION_SEND, send.action)
            val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
            assertEquals("content", uri.scheme)
            assertEquals(uri, send.clipData!!.getItemAt(0).uri)
            assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            assertEquals(0, send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)!!.use {
                assertTrue(it.moveToFirst())
                assertEquals(asset.fileName, it.getString(0))
            }
            assertArrayEquals(bytes, resolver.openInputStream(uri)!!.use { it.readBytes() })

            runBlocking { repo.saveRecipe(recipe.copy(lut = LutRef.Builtin(asset.cardStem))) }
            ui.waitUntil(8_000) { ui.onAllNodesWithText("Used by ${recipe.title}").fetchSemanticsNodes().isEmpty() }
            ui.onNodeWithContentDescription("Remove ${asset.displayName}").performClick()
            ui.onNodeWithText("Cancel").performClick()
            assertArrayEquals(bytes, repo.readLutBytes(asset))
            ui.onNodeWithContentDescription("Remove ${asset.displayName}").performClick()
            ui.onNodeWithText("Remove").performClick()
            ui.waitUntil(8_000) { ui.onAllNodesWithText(asset.displayName).fetchSemanticsNodes().isEmpty() }
            assertNull(runBlocking { repo.lut(asset.id) })
            assertFalse(container.blobs.exists(asset.storedPath))
            assertEquals(LutRef.Builtin(asset.cardStem), runBlocking { repo.recipe(recipe.id)!!.lut })
        } finally {
            instrumentation.removeMonitor(monitor)
            runBlocking {
                repo.deleteRecipeConfirmed(repo.deletePlan(recipe.id))
                repo.removeLut(asset.id)
            }
        }
    }
}
