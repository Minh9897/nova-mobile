package com.nova.mobile

import com.nova.mobile.card.CardFolder
import com.nova.mobile.card.ExportService
import com.nova.mobile.card.FileBackupStore
import com.nova.mobile.card.LutAction
import com.nova.mobile.data.NovaRepository
import com.nova.mobile.recipe.LutBase
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeCodec
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.UUID

class ExportServiceTest {
    private lateinit var tempDir: File
    private lateinit var daos: FakeNovaDao
    private lateinit var blobs: FakeBlobStore
    private lateinit var repo: NovaRepository
    private lateinit var fs: FakeCardFs
    private lateinit var service: ExportService

    private fun recipeA() = Recipe(
        title = "Tokyo Sunset", exportName = "Tokyo Sunset",
        film = "Portrait 400", strength = 85, grainLevel = 2,
        wbAmber = 3, wbGreen = -1,
        contrast = -10, shadows = 12, highlights = -15,
        sat = listOf(8, 0, 0, -15, 0, 0, 0, 0),
        hue = listOf(0, 0, 0, 0, 0, -5, 0, 0),
    )

    private fun recipeB(stem: String = "WARM") = Recipe(
        title = "Warm Test", exportName = "Warm Test",
        film = "Portrait 400", strength = 85, grainLevel = 2,
        lut = LutRef.Card(stem), base = LutBase.CAMERA, lutOpacity = 35,
        wbAmber = 3, wbGreen = -1,
        contrast = -10, shadows = 12, highlights = -15,
        sat = listOf(8, 0, 0, -15, 0, 0, 0, 0),
        hue = listOf(0, 0, 0, 0, 0, -5, 0, 0),
    )

    @Before fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "nova-export-test-${UUID.randomUUID()}").apply { mkdirs() }
        daos = FakeNovaDao(); blobs = FakeBlobStore()
        repo = NovaRepository(daos, blobs, TestData.catalog)
        fs = FakeCardFs()
        service = ExportService(repo, fs, TestData.catalog, FileBackupStore(File(tempDir, "backups")))
    }

    @After fun tearDown() {
        tempDir.deleteRecursively()
    }

    private suspend fun seedAB(): Pair<Recipe, Recipe> {
        val a = recipeA(); val b = recipeB()
        repo.importCube("WARM.CUB", TestData.warmCube.toByteArray(), "WARM").getOrThrow()
        repo.saveRecipe(a); repo.saveRecipe(b)
        repo.assignSlot(1, a.id); repo.assignSlot(8, b.id)
        return a to b
    }

    @Test fun preflightAndExportWriteFixturesWithLutAndNeverTouchOtherFiles() = runTest {
        val (a, b) = seedAB()
        // Pre-existing unrelated card contents.
        fs.put(CardFolder.NOVAREC, "R2.NVR", "unrelated recipe bytes".toByteArray())
        fs.put(CardFolder.LUTS, "OTHER.CUB", "other lut bytes".toByteArray())

        val plan = service.preflight(listOf(1, 8))
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertEquals(listOf(1, 8), plan.slots.map { it.slot })
        assertEquals(TestData.fixtureA, String(plan.slots[0].bytes, Charsets.US_ASCII))
        assertEquals(TestData.fixtureB, String(plan.slots[1].bytes, Charsets.US_ASCII))
        assertEquals(1, plan.luts.size)
        assertEquals(LutAction.COPY, plan.luts[0].action)
        assertEquals("WARM.CUB", plan.luts[0].targetName)
        assertFalse(plan.requiresReplaceConfirmation)

        val report = service.execute(plan)
        assertTrue(report.slotResults.joinToString { it.message }, report.ok)
        assertEquals(TestData.fixtureA, String(fs.get(CardFolder.NOVAREC, "R1.NVR"), Charsets.US_ASCII))
        assertEquals(TestData.fixtureB, String(fs.get(CardFolder.NOVAREC, "R8.NVR"), Charsets.US_ASCII))
        assertEquals(TestData.warmCube, String(fs.get(CardFolder.LUTS, "WARM.CUB")))
        // Unrelated files untouched; NOVA.CFG / NOVAP*.CFG never created.
        assertEquals("unrelated recipe bytes", String(fs.get(CardFolder.NOVAREC, "R2.NVR")))
        assertEquals("other lut bytes", String(fs.get(CardFolder.LUTS, "OTHER.CUB")))
        assertFalse(fs.has(CardFolder.NOVAREC, "NOVA.CFG"))
        assertFalse(fs.has(CardFolder.NOVAREC, "NOVAP1.CFG"))
        // Local slot exported fingerprint updated.
        val slot1 = repo.slotStatesNow().first { it.slot == 1 }
        assertNotNull(slot1.exportedFingerprint)
        assertEquals(NovaRepository.sha256Hex(TestData.fixtureA.toByteArray()), slot1.exportedFingerprint)
        assertEquals(a.id, slot1.recipeId)
        assertEquals(b.id, repo.slotStatesNow().first { it.slot == 8 }.recipeId)
    }

    @Test fun onlySelectedSlotsAreExported() = runTest {
        seedAB()
        val plan = service.preflight(listOf(1))
        assertEquals(listOf(1), plan.slots.map { it.slot })
        val report = service.execute(plan)
        assertTrue(report.ok)
        assertTrue(fs.has(CardFolder.NOVAREC, "R1.NVR"))
        assertFalse(fs.has(CardFolder.NOVAREC, "R8.NVR"))
    }

    @Test fun identicalCardLutIsReusedAndDifferentCaseCollisionAllocatesFree83Name() = runTest {
        val (_, b) = seedAB()
        // Case-insensitive matching identical content.
        fs.put(CardFolder.LUTS, "warm.cub", TestData.warmCube.toByteArray())
        val reuse = service.preflight(listOf(8))
        assertTrue(reuse.errors.toString(), reuse.errors.isEmpty())
        assertEquals(LutAction.REUSE, reuse.luts[0].action)
        assertEquals("WARM.CUB", reuse.luts[0].targetName)
        assertEquals(TestData.fixtureB, String(reuse.slots[0].bytes, Charsets.US_ASCII))
        assertTrue(service.execute(reuse).ok)
        assertEquals(1, fs.names(CardFolder.LUTS).size)

        // Different content under the same case-insensitive name -> allocate free 8.3 name and update reference.
        fs.put(CardFolder.LUTS, "warm.cub", "different bytes".toByteArray())
        val collision = service.preflight(listOf(8))
        assertTrue(collision.errors.toString(), collision.errors.isEmpty())
        assertEquals(LutAction.COPY, collision.luts[0].action)
        val allocated = collision.luts[0].targetStem
        assertEquals("WARM2", allocated)
        assertTrue(allocated.matches(Regex("[A-Z0-9_]{1,8}")))
        assertTrue(collision.notes.any { it.contains("allocated 'WARM2.CUB'") })
        assertTrue(String(collision.slots[0].bytes, Charsets.US_ASCII).contains("lut=card:WARM2.CUB\n"))
        assertTrue(collision.recipeUpdates.any { it.id == b.id && it.lut == LutRef.Card("WARM2") })
        val report = service.execute(collision)
        assertTrue(report.slotResults.joinToString { it.message }, report.ok)
        assertEquals("different bytes", String(fs.get(CardFolder.LUTS, "warm.cub")))
        assertEquals(TestData.warmCube, String(fs.get(CardFolder.LUTS, "WARM2.CUB")))
        assertEquals(LutRef.Card("WARM2"), repo.recipe(b.id)!!.lut)
        assertTrue(String(fs.get(CardFolder.NOVAREC, "R8.NVR"), Charsets.US_ASCII).contains("lut=card:WARM2.CUB\n"))
        // Re-export after update reuses WARM2.
        val again = service.preflight(listOf(8))
        assertEquals(LutAction.REUSE, again.luts.first { it.asset.cardStem == "WARM2" }.action)
    }

    @Test fun occupiedSlotRequiresConfirmationAndReplaceBackupIsRemovedOnSuccess() = runTest {
        seedAB()
        val oldBytes = RecipeCodec.encodeBytes(recipeA().copy(id = "old", title = "Old", exportName = "Old"), com.nova.mobile.recipe.RecipeResolver(TestData.catalog)).copyOf()
        fs.put(CardFolder.NOVAREC, "R1.NVR", oldBytes)
        val plan = service.preflight(listOf(1))
        assertTrue(plan.requiresReplaceConfirmation)
        assertEquals("Old", plan.slots[0].existingRecipeName)
        val report = service.execute(plan)
        assertTrue(report.slotResults.joinToString { it.message }, report.ok)
        assertEquals(TestData.fixtureA, String(fs.get(CardFolder.NOVAREC, "R1.NVR"), Charsets.US_ASCII))
        // Safe rename backup does not linger.
        assertFalse(fs.names(CardFolder.NOVAREC).any { it.endsWith(".bak") })
    }

    @Test fun replaceWithoutRenameUsesVerifiedBackupAndRestoresOnFailure() = runTest {
        val a = recipeA()
        repo.saveRecipe(a); repo.assignSlot(1, a.id)
        val oldBytes = RecipeCodec.encodeBytes(recipeA().copy(id = "old", title = "Old", exportName = "Old"), com.nova.mobile.recipe.RecipeResolver(TestData.catalog)).copyOf()
        fs.put(CardFolder.NOVAREC, "R1.NVR", oldBytes)
        fs.renameEnabled = false
        val plan = service.preflight(listOf(1))
        assertTrue(plan.requiresReplaceConfirmation)
        val okReport = service.execute(plan)
        assertTrue(okReport.ok)
        assertEquals(TestData.fixtureA, String(fs.get(CardFolder.NOVAREC, "R1.NVR"), Charsets.US_ASCII))

        // Now force a write failure: old contents must be restored byte-identically from the app backup.
        fs.put(CardFolder.NOVAREC, "R1.NVR", oldBytes)
        fs.failWriteNames += "R1.NVR"
        val plan2 = service.preflight(listOf(1))
        val failed = service.execute(plan2)
        assertFalse(failed.ok)
        assertTrue(failed.slotResults[0].message.contains("Write failed") || failed.slotResults[0].message.contains("Failed"))
        assertTrue(fs.get(CardFolder.NOVAREC, "R1.NVR")!!.contentEquals(oldBytes))
    }

    @Test fun providerRenamedNewFileNeverReportedAsSuccessAndRestoresPrevious() = runTest {
        val a = recipeA()
        repo.saveRecipe(a); repo.assignSlot(1, a.id)
        val oldBytes = RecipeCodec.encodeBytes(recipeA().copy(id = "old", title = "Old", exportName = "Old"), com.nova.mobile.recipe.RecipeResolver(TestData.catalog)).copyOf()
        fs.put(CardFolder.NOVAREC, "R1.NVR", oldBytes)
        fs.providerRenameOnCreate["R1.NVR"] = "R1 (1).NVR"
        val plan = service.preflight(listOf(1))
        val report = service.execute(plan)
        assertFalse(report.ok)
        assertTrue(report.slotResults[0].message.contains("Provider created 'R1 (1).NVR'"))
        assertFalse(fs.has(CardFolder.NOVAREC, "R1 (1).NVR"))
        assertTrue(fs.get(CardFolder.NOVAREC, "R1.NVR")!!.contentEquals(oldBytes))
    }

    @Test fun interruptedExportKeepsSuccessfulSlotsAndRetryDoesNotCorruptThem() = runTest {
        seedAB()
        fs.failWriteNames += "R8.NVR"
        val plan = service.preflight(listOf(1, 8))
        val first = service.execute(plan)
        assertFalse(first.ok)
        val r1 = first.slotResults.first { it.slot == 1 }
        val r8 = first.slotResults.first { it.slot == 8 }
        assertTrue(r1.ok)
        assertFalse(r8.ok)
        assertEquals(TestData.fixtureA, String(fs.get(CardFolder.NOVAREC, "R1.NVR"), Charsets.US_ASCII))
        assertFalse(fs.has(CardFolder.NOVAREC, "R8.NVR"))

        // Retry: R1 is already up to date and is not rewritten; R8 succeeds.
        fs.failWriteNames.clear()
        val writesBefore = fs.writeCount
        val retryPlan = service.preflight(listOf(1, 8))
        assertTrue(retryPlan.slots.first { it.slot == 1 }.alreadyMatches)
        assertFalse(retryPlan.requiresReplaceConfirmation)
        val retry = service.execute(retryPlan)
        assertTrue(retry.slotResults.joinToString { it.message }, retry.ok)
        assertTrue(retry.slotResults.first { it.slot == 1 }.message.contains("Already up to date"))
        assertEquals(TestData.fixtureA, String(fs.get(CardFolder.NOVAREC, "R1.NVR"), Charsets.US_ASCII))
        assertEquals(TestData.fixtureB, String(fs.get(CardFolder.NOVAREC, "R8.NVR"), Charsets.US_ASCII))
        assertTrue(fs.writeCount > writesBefore)
    }

    @Test fun permissionLossMidExportReportsPerSlotAndLeavesCardUntouched() = runTest {
        seedAB()
        val plan = service.preflight(listOf(1, 8))
        fs.put(CardFolder.NOVAREC, "R1.NVR", "existing".toByteArray())
        fs.throwOnList = CardFolder.NOVAREC
        val report = service.execute(plan)
        assertFalse(report.ok)
        assertEquals(2, report.slotResults.size)
        assertTrue(report.slotResults.all { !it.ok })
        assertTrue(report.slotResults[0].message.contains("Permission lost"))
        assertEquals("existing", String(fs.get(CardFolder.NOVAREC, "R1.NVR")))
    }

    @Test fun missingFoldersProduceActionableErrors() = runTest {
        seedAB()
        val noFolders = FakeCardFs(emptySet())
        val svc = ExportService(repo, noFolders, TestData.catalog, FileBackupStore(File(tempDir, "b2")))
        val plan = svc.preflight(listOf(1, 8))
        assertTrue(plan.errors.any { it.contains("NOVAREC") })
        assertTrue(plan.errors.any { it.contains("LUTS") })
        val report = svc.execute(plan)
        assertFalse(report.ok)
    }

    @Test fun directCardImportLoadsRecipesAndLutsAndIsIdempotent() = runTest {
        fs.put(CardFolder.NOVAREC, "R1.NVR", TestData.fixtureA.toByteArray())
        fs.put(CardFolder.NOVAREC, "R8.NVR", TestData.fixtureB.toByteArray())
        fs.put(CardFolder.LUTS, "WARM.CUB", TestData.warmCube.toByteArray())
        val first = service.importCardContents()
        assertTrue("luts=${repo.lutEntitiesNow().map { it.cardStem + "/" + it.fileName }} imported=${first.importedLuts} notes=${first.notes} errors=${first.errors} conflicts=${first.conflicts}", first.errors.isEmpty() && first.conflicts.isEmpty())
        assertEquals(listOf(1, 8), first.importedSlots)
        assertEquals(2, first.importedRecipes.size)
        assertEquals(listOf("WARM.CUB"), first.importedLuts)
        assertEquals(setOf(1, 8), first.scannedRecipes.map { it.first }.toSet())
        assertEquals(2, repo.recipesNow().size)
        assertEquals(1, repo.lutEntitiesNow().size)
        val slots = repo.slotStatesNow()
        assertEquals("Tokyo Sunset", repo.recipe(slots.first { it.slot == 1 }.recipeId!!)!!.title)
        val r8 = repo.recipe(slots.first { it.slot == 8 }.recipeId!!)!!
        assertEquals("Warm Test", r8.title)
        assertFalse(r8.draft)
        assertEquals(LutRef.Card("WARM"), r8.lut)
        assertEquals(NovaRepository.sha256Hex(TestData.fixtureA.toByteArray()), slots.first { it.slot == 1 }.exportedFingerprint)
        assertEquals(NovaRepository.sha256Hex(TestData.fixtureB.toByteArray()), slots.first { it.slot == 8 }.exportedFingerprint)

        // Second load is idempotent: no duplicate recipes/LUTs and no conflicts.
        val second = service.importCardContents()
        assertTrue((second.errors + second.conflicts).joinToString(), second.errors.isEmpty() && second.conflicts.isEmpty())
        assertTrue(second.importedSlots.isEmpty())
        assertTrue(second.importedRecipes.isEmpty())
        assertTrue(second.importedLuts.isEmpty())
        assertEquals(2, repo.recipesNow().size)
        assertEquals(1, repo.lutEntitiesNow().size)
        // Card files untouched by loading.
        assertEquals(TestData.fixtureA, String(fs.get(CardFolder.NOVAREC, "R1.NVR"), Charsets.US_ASCII))
        assertEquals(TestData.fixtureB, String(fs.get(CardFolder.NOVAREC, "R8.NVR"), Charsets.US_ASCII))
    }

    @Test fun directCardImportAcceptsLongCubeFilenameAndListsIt() = runTest {
        fs.put(CardFolder.LUTS, "ricoh-positive.cube", TestData.warmCube.toByteArray())
        fs.put(CardFolder.NOVAREC, "R1.NVR", TestData.fixtureA.toByteArray())
        val res = service.importCardContents()
        assertTrue("errors=${res.errors} conflicts=${res.conflicts} notes=${res.notes}", res.errors.isEmpty() && res.conflicts.isEmpty())
        assertEquals(listOf("RICOHPOS.CUB"), res.importedLuts)
        assertTrue(res.notes.any { it.contains("ricoh-positive.cube") && it.contains("RICOHPOS.CUB") && it.contains("long") })
        val asset = repo.lutEntitiesNow().single()
        assertEquals("RICOHPOS", asset.cardStem)
        assertEquals("ricoh-positive", asset.displayName)
        val recipe = repo.recipe(repo.slotStatesNow().first { it.slot == 1 }.recipeId!!)!!
        assertFalse(recipe.draft)
        // Idempotent second load: no duplicate import and no repeated long-name note.
        val second = service.importCardContents()
        assertTrue(second.importedLuts.isEmpty())
        assertTrue(second.notes.isEmpty())
        assertEquals(1, repo.lutEntitiesNow().size)
    }

    @Test fun directCardImportKeepsLocalOnConflictAndReportsInvalidCardFile() = runTest {
        val local = Recipe(title = "Local Wins", exportName = "Local Wins")
        repo.saveRecipe(local)
        repo.assignSlot(1, local.id)
        repo.markSlotExported(1, local.id, "local-fp")
        fs.put(CardFolder.NOVAREC, "R1.NVR", TestData.fixtureA.toByteArray())
        fs.put(CardFolder.NOVAREC, "R2.NVR", "not a recipe".toByteArray())
        val res = service.importCardContents()
        assertTrue(res.importedSlots.isEmpty())
        assertTrue(res.conflicts.any { it.contains("R1 on card") && it.contains("local kept") })
        assertTrue(res.conflicts.any { it.contains("R2") && it.contains("not a valid") })
        assertEquals(local.id, repo.slotStatesNow().first { it.slot == 1 }.recipeId)
        assertEquals("local-fp", repo.slotStatesNow().first { it.slot == 1 }.exportedFingerprint)
        assertNull(repo.slotStatesNow().first { it.slot == 2 }.recipeId)
        assertEquals(1, repo.recipesNow().size)
    }

    @Test fun directCardEditFlowWritesEditedRecipeBackToSameSlot() = runTest {
        fs.put(CardFolder.NOVAREC, "R1.NVR", TestData.fixtureA.toByteArray())
        fs.put(CardFolder.NOVAREC, "R8.NVR", TestData.fixtureB.toByteArray())
        fs.put(CardFolder.LUTS, "WARM.CUB", TestData.warmCube.toByteArray())
        service.importCardContents()
        val slots = repo.slotStatesNow()
        val rid = slots.first { it.slot == 1 }.recipeId!!
        val edited = repo.recipe(rid)!!.copy(exportName = "Tokyo Sunset 2")
        repo.saveRecipe(edited)
        val plan = service.preflight(listOf(1))
        assertTrue(plan.errors.toString(), plan.errors.isEmpty())
        assertTrue(plan.requiresReplaceConfirmation)
        assertFalse(plan.requiresReplaceConfirmation && plan.slots[0].alreadyMatches)
        val report = service.execute(plan)
        assertTrue(report.slotResults.joinToString { it.message }, report.ok)
        val updated = RecipeCodec.decode(fs.get(CardFolder.NOVAREC, "R1.NVR"))
        assertEquals("Tokyo Sunset 2", updated.exportName)
        assertEquals(TestData.fixtureB, String(fs.get(CardFolder.NOVAREC, "R8.NVR"), Charsets.US_ASCII))
        assertEquals(TestData.warmCube, String(fs.get(CardFolder.LUTS, "WARM.CUB")))
        // Subsequent reload sees the edited card recipe as synced, not a conflict.
        val reload = service.importCardContents()
        assertTrue((reload.errors + reload.conflicts).joinToString(), reload.errors.isEmpty() && reload.conflicts.isEmpty())
        assertTrue(reload.importedSlots.isEmpty())
    }

    @Test fun clearCardSlotsDeletesOnlyExplicitlySelectedNvrFiles() = runTest {
        fs.put(CardFolder.NOVAREC, "R1.NVR", "one".toByteArray())
        fs.put(CardFolder.NOVAREC, "R2.NVR", "two".toByteArray())
        fs.put(CardFolder.NOVAREC, "NOTES.txt", "keep".toByteArray())
        fs.put(CardFolder.LUTS, "WARM.CUB", "lut".toByteArray())
        val results = service.clearCardSlots(listOf(1, 3))
        assertTrue(results.all { it.ok })
        assertFalse(fs.has(CardFolder.NOVAREC, "R1.NVR"))
        assertEquals("two", String(fs.get(CardFolder.NOVAREC, "R2.NVR")))
        assertEquals("keep", String(fs.get(CardFolder.NOVAREC, "NOTES.txt")))
        assertEquals("lut", String(fs.get(CardFolder.LUTS, "WARM.CUB")))
        // Scanning existing slot names works when available.
        fs.put(CardFolder.NOVAREC, "R8.NVR", TestData.fixtureB.toByteArray())
        val scan = service.scanCardSlots()
        assertTrue(scan.any { it.slot == 8 && it.recipeName == "Warm Test" })
    }
}
