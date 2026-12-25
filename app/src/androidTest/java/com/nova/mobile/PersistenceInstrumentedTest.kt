package com.nova.mobile

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nova.mobile.catalog.Catalog
import com.nova.mobile.data.AndroidLutBlobStore
import com.nova.mobile.data.NovaDatabase
import com.nova.mobile.data.NovaRepository
import com.nova.mobile.recipe.LutBase
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PersistenceInstrumentedTest {
    private lateinit var context: Context
    private lateinit var db: NovaDatabase
    private lateinit var repo: NovaRepository
    private val dbName = "nova-persistence-test.db"

    private fun open() {
        db = Room.databaseBuilder(context, NovaDatabase::class.java, dbName)
            .addMigrations(NovaDatabase.MIGRATION_2_3)
            .allowMainThreadQueries().build()
        val catalog = Catalog.fromJson(context.assets.open("catalog.json").bufferedReader().use { it.readText() })
        repo = NovaRepository(db.dao(), AndroidLutBlobStore(File(context.cacheDir, "test-luts")), catalog)
    }

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
        open()
    }

    @After fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
        File(context.cacheDir, "test-luts").deleteRecursively()
    }

    @Test fun migrationGroupingAndConfirmedMergePreserveRecipesAndSlots() = runBlocking {
        val original = Recipe(title = "Original", exportName = "First", tags = listOf("night"))
        val copy = Recipe(title = "Copy", exportName = "Second")
        val third = Recipe(title = "Other", exportName = "Other", contrast = 70)
        val ids = setOf(original.id, copy.id, third.id)
        for (recipe in listOf(original, copy, third)) repo.saveRecipe(recipe)
        repo.assignSlot(2, copy.id)
        repo.assignSlot(7, copy.id)
        repo.markSlotExported(2, copy.id, "old-camera-name")
        db.close()
        // Recreate the v2 schema in this test's private database, then exercise Room's migration validation.
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use {
            it.execSQL("DROP TABLE recipe_groups")
            it.version = 2
        }
        open()
        assertEquals(original.tags, repo.recipe(original.id)!!.tags)
        repo.groupRecipes(third.id, ids)
        repo.setFavorite(copy.id, true)
        db.close()
        open()
        val choices = repo.observeGroupChoices().first()
        assertEquals(ids, choices.map { it.recipeId }.toSet())
        assertEquals(third.id, choices.single { it.isPrimary }.recipeId)
        assertEquals(1, choices.map { it.groupId }.distinct().size)
        repo.keepSeparate(setOf(copy.id))
        db.close()
        open()
        assertNull(repo.observeGroupChoices().first().single { it.recipeId == copy.id }.groupId)
        repo.resetGrouping(copy.id)
        assertEquals(2, repo.observeGroupChoices().first().size)
        repo.keepSeparate(ids)
        db.close()
        open()
        assertEquals(ids, repo.observeGroupChoices().first().filter { it.groupId == null }.map { it.recipeId }.toSet())
        val keep = repo.recipe(original.id)!!
        val remove = repo.recipe(copy.id)!!
        assertEquals(false, repo.mergeRecipes(repo.recipe(third.id)!!, remove))
        assertEquals(listOf(2, 7), repo.deletePlan(copy.id).affectedSlots)
        assertEquals(true, repo.mergeRecipes(keep, remove))
        db.close()
        open()
        assertNull(repo.recipe(copy.id))
        assertEquals(keep, repo.recipe(original.id))
        assertEquals(listOf(2, 7), repo.deletePlan(original.id).affectedSlots)
        assertEquals("old-camera-name", repo.slotStatesNow()[1].exportedFingerprint)
        assertEquals(setOf(original.id, third.id), repo.observeGroupChoices().first().map { it.recipeId }.toSet())
    }

    @Test fun recipeLutFavoriteSlotAndExportedStateSurviveReopen() = runBlocking {
        val cube = "LUT_3D_SIZE 2\n" + "0 0 0\n".repeat(7) + "1 1 1\n"
        val lut = repo.importCube("WARM.CUB", cube.toByteArray()).getOrThrow()
        val recipe = Recipe(
            title = "Persisted recipe", exportName = "Persisted",
            film = "Portrait 400", lut = LutRef.Card(lut.allocatedStem), base = LutBase.CAMERA, lutOpacity = 42,
            favorite = true,
        )
        repo.saveRecipe(recipe)
        repo.assignSlot(1, recipe.id)
        repo.markSlotExported(1, recipe.id, "fp-1")
        db.close()

        open()
        val loaded = repo.recipe(recipe.id)
        assertNotNull(loaded)
        assertEquals("Persisted recipe", loaded!!.title)
        assertEquals(lut.allocatedStem, (loaded.lut as LutRef.Card).stem)
        assertEquals(42, loaded.lutOpacity)
        assertEquals(true, loaded.favorite)
        assertEquals(1, repo.lutEntitiesNow().size)
        assertEquals(recipe.id, repo.slotStatesNow()[0].recipeId)
        assertEquals("fp-1", repo.slotStatesNow()[0].exportedFingerprint)
        // Replace the slot with a different recipe: exported state is cleared, persistence survives.
        val other = Recipe(title = "Other", exportName = "Other")
        repo.saveRecipe(other)
        repo.assignSlot(1, other.id)
        assertNull(repo.slotStatesNow()[0].exportedFingerprint)
        db.close(); open()
        assertEquals(other.id, repo.slotStatesNow()[0].recipeId)
        assertNull(repo.slotStatesNow()[0].exportedFingerprint)
    }
}
