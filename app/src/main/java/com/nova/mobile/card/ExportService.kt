package com.nova.mobile.card

import com.nova.mobile.catalog.Catalog
import com.nova.mobile.data.LutAssetEntity
import com.nova.mobile.data.NovaRepository
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeCodec
import com.nova.mobile.recipe.RecipeResolver

enum class LutAction { REUSE, COPY }

data class LutWritePlan(
    val asset: LutAssetEntity,
    val bytes: ByteArray,
    val targetStem: String,
    val targetName: String,
    val action: LutAction,
    val renamedFrom: String?,
)

data class SlotPlan(
    val slot: Int,
    val recipeId: String,
    val recipe: Recipe,
    val bytes: ByteArray,
    val fingerprint: String,
    val targetName: String,
    val occupied: Boolean,
    val existingRecipeName: String?,
    val alreadyMatches: Boolean,
    val recipeChanged: Boolean,
) {
    val replaceConfirmedRequired: Boolean get() = occupied && !alreadyMatches
}

data class ExportPreflight(
    val selectedSlots: List<Int>,
    val slots: List<SlotPlan>,
    val luts: List<LutWritePlan>,
    val recipeUpdates: List<Recipe>,
    val notes: List<String>,
    val errors: List<String>,
) {
    val requiresReplaceConfirmation: Boolean get() = slots.any { it.replaceConfirmedRequired }
    val occupiedSlots: List<SlotPlan> get() = slots.filter { it.replaceConfirmedRequired }
}

data class CardOpResult(
    val slot: Int?,
    val name: String,
    val ok: Boolean,
    val message: String,
)

data class ExportReport(
    val lutResults: List<CardOpResult>,
    val slotResults: List<CardOpResult>,
    val ok: Boolean,
    val error: String? = null,
)

data class CardSlotScan(
    val slot: Int,
    val fileName: String,
    val recipeName: String?,
)

data class CardSyncResult(
    val scannedRecipes: List<Pair<Int, Recipe>> = emptyList(),
    val importedSlots: List<Int> = emptyList(),
    val importedRecipes: List<Recipe> = emptyList(),
    val importedLuts: List<String> = emptyList(),
    val conflicts: List<String> = emptyList(),
    val errors: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
)

/**
 * Preflights and writes NOVAREC/R1..R8.NVR and LUTS/ .CUB files through CardFs only.
 * Never touches NOVA.CFG, NOVAPn.CFG, DCIM or unrelated card files.
 */
class ExportService(
    private val repository: NovaRepository,
    private val cardFs: CardFs,
    private val catalog: Catalog,
    private val backups: FileBackupStore,
    private val packBuiltinNames: Set<String> = emptySet(),
) {
    suspend fun scanCardSlots(): List<CardSlotScan> {
        if (!cardFs.hasFolder(CardFolder.NOVAREC)) error("Select the NOVAREC folder on the SD card first")
        val files = cardFs.list(CardFolder.NOVAREC)
        val out = ArrayList<CardSlotScan>()
        for (slot in 1..8) {
            val name = "R$slot.NVR"
            val f = files.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: continue
            val recipeName = runCatching { RecipeCodec.decode(cardFs.read(CardFolder.NOVAREC, f)).exportName }.getOrNull()
            out.add(CardSlotScan(slot, f.name, recipeName))
        }
        return out
    }

    /**
     * Direct card mode: imports all LUTS/ .CUB files assets into app storage and
     * loads NOVAREC/R1..R8.NVR into the local library bound to their slots.
     * Re-running is idempotent; differing local slots are kept and reported as
     * conflicts instead of being overwritten.
     */
    suspend fun importCardContents(): CardSyncResult {
        val errors = mutableListOf<String>()
        val conflicts = mutableListOf<String>()
        val importedLuts = mutableListOf<String>()
        val notes = mutableListOf<String>()
        val importedRecipes = mutableListOf<Recipe>()
        val importedSlots = mutableListOf<Int>()
        val scanned = mutableListOf<Pair<Int, Recipe>>()

        if (cardFs.hasFolder(CardFolder.LUTS)) {
            val lutFiles = try {
                cardFs.list(CardFolder.LUTS)
            } catch (e: Exception) {
                errors += "Cannot list LUTS folder: ${e.message ?: "provider error"}"
                emptyList()
            }
            for (f in lutFiles.filter { it.name.lowercase().let { n -> n.endsWith(".cube") || n.endsWith(".cub") } }) {
                val baseStem = f.name.substringBeforeLast('.').uppercase()
                val valid83 = baseStem.matches(Regex("[A-Z0-9_]{1,8}"))
                try {
                    val bytes = cardFs.read(CardFolder.LUTS, f)
                    val res = repository.importCube(f.name, bytes, if (valid83) baseStem else null)
                    res.onSuccess { r ->
                        if (!r.deduplicated) importedLuts += "${r.allocatedStem}.CUB"
                        if (r.note != null) notes += r.note!!
                        if (!r.deduplicated && !valid83) {
                            notes += "LUT '${f.name}' has a long/non-8.3 name; imported as '${r.allocatedStem}.CUB' (camera-visible name on export)."
                        } else if (!r.deduplicated && !r.allocatedStem.equals(baseStem, ignoreCase = true)) {
                            notes += "Card LUT '${f.name}' was stored as '${r.allocatedStem}.CUB' because another local LUT used that name."
                        }
                    }.onFailure { errors += "Skipped LUT '${f.name}': ${it.message}" }
                } catch (e: Exception) {
                    errors += "Cannot read LUT '${f.name}': ${e.message ?: "provider error"}"
                }
            }
        }

        if (!cardFs.hasFolder(CardFolder.NOVAREC)) {
            if (errors.isEmpty() && importedLuts.isEmpty() && conflicts.isEmpty()) {
                errors += "Select the card NOVAREC folder to load recipes"
            }
            return CardSyncResult(emptyList(), emptyList(), emptyList(), importedLuts, conflicts, errors, notes)
        }
        val files = try {
            cardFs.list(CardFolder.NOVAREC)
        } catch (e: Exception) {
            errors += "Cannot list NOVAREC folder: ${e.message ?: "provider error"}"
            return CardSyncResult(emptyList(), emptyList(), emptyList(), importedLuts, conflicts, errors, notes)
        }
        val luts = repository.lutEntitiesNow()
        val resolver = RecipeResolver(catalog, luts.map { it.toInfo() }, packBuiltinNames)
        val slotStates = repository.slotStatesNow().associateBy { it.slot }
        val localRecipes = repository.recipesNow().associateBy { it.id }

        for (slot in 1..8) {
            val targetName = "R$slot.NVR"
            val file = files.firstOrNull { it.name.equals(targetName, ignoreCase = true) } ?: continue
            val bytes = try {
                cardFs.read(CardFolder.NOVAREC, file)
            } catch (e: Exception) {
                errors += "Cannot read R$slot ($targetName): ${e.message ?: "provider error"}"
                continue
            }
            val parsed = try {
                RecipeCodec.decode(bytes)
            } catch (e: Exception) {
                conflicts += "R$slot ($targetName) is not a valid NOVA Recipe v1 file: ${e.message}"
                continue
            }
            scanned += slot to parsed
            val existingSlot = slotStates[slot]
            val existingRecipe = existingSlot?.recipeId?.let { localRecipes[it] }
            val cardFp = NovaRepository.sha256Hex(bytes)
            if (existingRecipe != null) {
                val localFp = runCatching { NovaRepository.sha256Hex(RecipeCodec.encodeBytes(existingRecipe, resolver)) }.getOrNull()
                if (existingSlot.exportedFingerprint == cardFp || localFp == cardFp) {
                    repository.markSlotExported(slot, existingRecipe.id, cardFp)
                    if (existingRecipe.draft && resolver.resolve(existingRecipe).ok) {
                        repository.saveRecipe(existingRecipe.copy(draft = false))
                    }
                } else {
                    conflicts += "R$slot on card ('${parsed.exportName}') differs from local '${existingRecipe.title}'; local kept — export or card-clear to resolve."
                }
                continue
            }
            val res = resolver.resolve(parsed)
            val draft = !res.ok
            val saved = parsed.copy(draft = draft)
            repository.saveRecipe(saved)
            repository.assignSlot(slot, saved.id)
            repository.markSlotExported(slot, saved.id, cardFp)
            importedRecipes += saved
            importedSlots += slot
            if (draft) {
                conflicts += "R$slot imported as incomplete draft: " + (res.errors + res.unresolved.map { it.message }).joinToString("; ")
            }
        }
        return CardSyncResult(scanned, importedSlots, importedRecipes, importedLuts, conflicts, errors, notes)
    }

    suspend fun preflight(requestedSlots: List<Int>): ExportPreflight {
        val errors = mutableListOf<String>()
        val notes = mutableListOf<String>()
        val selected = requestedSlots.filter { it in 1..8 }.distinct().sorted()
        if (selected.isEmpty()) errors += "Select at least one slot to export"
        if (requestedSlots.any { it !in 1..8 }) errors += "Slots must be between R1 and R8"

        val slotStates = repository.slotStatesNow().associateBy { it.slot }
        val recipes = repository.recipesNow().associateBy { it.id }
        val lutEntities = repository.lutEntitiesNow()
        val assets = lutEntities.map { it.toInfo() }

        val selectedPairs = ArrayList<Pair<Int, Recipe>>()
        for (slot in selected) {
            val state = slotStates[slot]
            val rid = state?.recipeId
            if (rid == null) {
                errors += "R$slot has no local recipe assigned"
                continue
            }
            val recipe = recipes[rid]
            if (recipe == null) {
                errors += "R$slot refers to a recipe that no longer exists"
                continue
            }
            selectedPairs += slot to recipe
        }

        // Required card LUT assets and their target 8.3 names.
        val neededAssets = LinkedHashMap<String, LutAssetEntity>()
        for ((slot, recipe) in selectedPairs) {
            val lut = recipe.lut as? LutRef.Card ?: continue
            val asset = lutEntities.firstOrNull { it.cardStem.equals(lut.stem, ignoreCase = true) }
            if (asset == null) {
                errors += "R$slot references missing card LUT '${lut.stem}.CUB'"
            } else {
                neededAssets[asset.id] = asset
            }
        }

        val lutPlans = ArrayList<LutWritePlan>()
        val stemByAssetId = LinkedHashMap<String, String>()
        val recipeUpdates = ArrayList<Recipe>()
        val hasLutsFolder = cardFs.hasFolder(CardFolder.LUTS)
        var lutFiles = emptyList<CardFile>()
        if (neededAssets.isNotEmpty() && !hasLutsFolder) {
            errors += "Select the card LUTS folder (needed for ${neededAssets.size} card LUT${if (neededAssets.size == 1) "" else "s"})"
        } else if (hasLutsFolder) {
            try {
                lutFiles = cardFs.list(CardFolder.LUTS)
            } catch (e: Exception) {
                errors += "Cannot list the LUTS folder: ${e.message ?: "provider error"}"
            }
        }
        val usedNamesLower = lutFiles.map { it.name.lowercase() }.toMutableSet()
        if (errors.isEmpty()) {
            for ((_, asset) in neededAssets) {
                val otherLocalStems = lutEntities.filter { it.id != asset.id }.map { it.cardStem.lowercase() }.toSet()
                val desiredStem = asset.cardStem.uppercase()
                val desiredName = "$desiredStem.CUB"
                val existing = lutFiles.firstOrNull { it.name.equals(desiredName, ignoreCase = true) }
                var action: LutAction
                var targetStem = desiredStem
                var renamedFrom: String? = null
                if (existing == null) {
                    if (desiredName.lowercase() in usedNamesLower) {
                        targetStem = allocateFreeStem(desiredStem, usedNamesLower, otherLocalStems)
                        renamedFrom = desiredName
                        notes += "Card LUT name '$desiredName' is already planned; allocated '$targetStem.CUB'."
                    }
                    action = LutAction.COPY
                    usedNamesLower.add("$targetStem.CUB".lowercase())
                } else {
                    val existingBytes = try {
                        cardFs.read(CardFolder.LUTS, existing)
                    } catch (e: Exception) {
                        null
                    }
                    if (existingBytes != null && NovaRepository.sha256Hex(existingBytes) == asset.sha256) {
                        action = LutAction.REUSE
                    } else {
                        targetStem = allocateFreeStem(desiredStem, usedNamesLower, otherLocalStems)
                        renamedFrom = desiredName
                        action = LutAction.COPY
                        usedNamesLower.add("$targetStem.CUB".lowercase())
                        notes += "Card LUT collision: '$desiredName' exists with different content; allocated '$targetStem.CUB' and updated the reference."
                    }
                }
                stemByAssetId[asset.id] = targetStem
                if (action == LutAction.COPY) {
                    val bytes = try {
                        repository.readLutBytes(asset)
                    } catch (e: Exception) {
                        errors += "Cannot read local LUT asset '${asset.displayName}': ${e.message}"
                        continue
                    }
                    lutPlans += LutWritePlan(asset, bytes, targetStem, "$targetStem.CUB", LutAction.COPY, renamedFrom)
                } else {
                    lutPlans += LutWritePlan(asset, ByteArray(0), targetStem, "$targetStem.CUB", LutAction.REUSE, null)
                }
            }
        }

        val overrides = HashMap<String, String>()
        for ((id, target) in stemByAssetId) {
            val asset = neededAssets[id] ?: continue
            if (!target.equals(asset.cardStem, ignoreCase = true)) overrides[asset.cardStem.uppercase()] = target
        }
        val resolver = RecipeResolver(catalog, assets, packBuiltinNames, overrides)

        val hasNovaRec = cardFs.hasFolder(CardFolder.NOVAREC)
        var cardFiles = emptyList<CardFile>()
        if (!hasNovaRec) {
            errors += "Select the card NOVAREC folder"
        } else {
            try {
                cardFiles = cardFs.list(CardFolder.NOVAREC)
            } catch (e: Exception) {
                errors += "Cannot list the NOVAREC folder: ${e.message ?: "provider error"}"
            }
        }

        val slotPlans = ArrayList<SlotPlan>()
        for ((slot, original) in selectedPairs) {
            val lutCard = original.lut as? LutRef.Card
            val mappedStem = lutCard?.let { lc ->
                val asset = lutEntities.firstOrNull { it.cardStem.equals(lc.stem, ignoreCase = true) }
                asset?.let { stemByAssetId[it.id] }
            }
            val recipe = if (mappedStem != null && !mappedStem.equals(lutCard!!.stem, ignoreCase = true)) {
                original.copy(lut = LutRef.Card(mappedStem)).also { recipeUpdates += it }
            } else original
            val res = resolver.resolve(recipe)
            if (!res.ok) {
                errors += "R$slot: " + (res.errors + res.unresolved.map { it.message }).joinToString("; ")
                continue
            }
            val bytes = try {
                RecipeCodec.encodeBytes(recipe, resolver)
            } catch (e: Exception) {
                errors += "R$slot: ${e.message}"
                continue
            }
            val targetName = "R$slot.NVR"
            val existing = cardFiles.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
            var existingName: String? = null
            var existingBytes: ByteArray? = null
            if (existing != null) {
                existingBytes = try {
                    cardFs.read(CardFolder.NOVAREC, existing)
                } catch (_: Exception) {
                    null
                }
                existingName = existingBytes?.let { eb ->
                    runCatching { RecipeCodec.decode(eb).exportName }.getOrNull()
                }
            }
            val already = existingBytes != null && existingBytes.contentEquals(bytes)
            slotPlans += SlotPlan(
                slot = slot,
                recipeId = original.id,
                recipe = recipe,
                bytes = bytes,
                fingerprint = NovaRepository.sha256Hex(bytes),
                targetName = targetName,
                occupied = existing != null,
                existingRecipeName = existingName,
                alreadyMatches = already,
                recipeChanged = recipe != original,
            )
        }
        return ExportPreflight(selected, slotPlans, lutPlans, recipeUpdates, notes, errors)
    }

    suspend fun execute(plan: ExportPreflight): ExportReport {
        if (plan.errors.isNotEmpty()) {
            return ExportReport(emptyList(), emptyList(), ok = false, error = plan.errors.joinToString("; "))
        }
        if (!cardFs.hasFolder(CardFolder.NOVAREC)) {
            return ExportReport(emptyList(), emptyList(), ok = false, error = "Select the card NOVAREC folder")
        }
        // Apply any allocated-LUT reference changes once the user has confirmed.
        for (lp in plan.luts) {
            if (lp.action == LutAction.COPY && !lp.targetStem.equals(lp.asset.cardStem, ignoreCase = true)) {
                repository.renameCardStem(lp.asset.id, lp.asset.cardStem, lp.targetStem)
            }
        }
        for (updated in plan.recipeUpdates) {
            repository.saveRecipe(updated)
        }

        val lutResults = ArrayList<CardOpResult>()
        val lutCopyPlans = plan.luts.filter { it.action == LutAction.COPY }
        if (lutCopyPlans.isNotEmpty() && !cardFs.hasFolder(CardFolder.LUTS)) {
            val msg = "Select the card LUTS folder before exporting"
            return ExportReport(
                plan.luts.map { CardOpResult(null, it.targetName, false, msg) },
                plan.slots.map { CardOpResult(it.slot, it.targetName, false, "Not exported: LUT folder missing") },
                ok = false, error = msg,
            )
        }
        for (lp in plan.luts) {
            if (lp.action == LutAction.REUSE) {
                lutResults += CardOpResult(null, lp.targetName, true, "Reused existing identical ${lp.targetName}")
                continue
            }
            var created: CardFile? = null
            try {
                created = cardFs.create(CardFolder.LUTS, lp.targetName, "application/octet-stream")
                if (created.name != lp.targetName) {
                    val actual = created.name
                    runCatching { cardFs.delete(CardFolder.LUTS, created) }
                    lutResults += CardOpResult(null, lp.targetName, false, "Provider created '$actual' instead of '${lp.targetName}'; refused success")
                    continue
                }
                cardFs.write(CardFolder.LUTS, created, lp.bytes)
                val readBack = cardFs.read(CardFolder.LUTS, created)
                if (!readBack.contentEquals(lp.bytes)) {
                    runCatching { cardFs.delete(CardFolder.LUTS, created) }
                    lutResults += CardOpResult(null, lp.targetName, false, "Read-back verification failed for ${lp.targetName}")
                    continue
                }
                lutResults += CardOpResult(null, lp.targetName, true, "Wrote and verified ${lp.targetName}")
            } catch (e: Exception) {
                runCatching { created?.let { cardFs.delete(CardFolder.LUTS, it) } }
                lutResults += CardOpResult(null, lp.targetName, false, "Failed to write ${lp.targetName}: ${e.message ?: "provider error"}")
            }
        }
        if (lutResults.any { !it.ok && plan.luts.any { p -> p.targetName == it.name && p.action == LutAction.COPY } }) {
            return ExportReport(
                lutResults,
                plan.slots.map { CardOpResult(it.slot, it.targetName, false, "Not exported: required LUT copy failed") },
                ok = false, error = "Required LUT copy failed; no recipe files were written",
            )
        }

        val slotResults = ArrayList<CardOpResult>()
        for (sp in plan.slots) {
            val result = exportSlot(sp)
            slotResults += result
        }
        return ExportReport(lutResults, slotResults, ok = slotResults.all { it.ok } && lutResults.all { it.ok })
    }

    private sealed interface Backup {
        data class Renamed(val file: CardFile, val originalName: String) : Backup
        data class Bytes(val key: String, val bytes: ByteArray, val originalName: String) : Backup
    }

    private suspend fun exportSlot(sp: SlotPlan): CardOpResult {
        var backup: Backup? = null
        var createdNew: CardFile? = null
        try {
            val files = cardFs.list(CardFolder.NOVAREC)
            val existing = files.firstOrNull { it.name.equals(sp.targetName, ignoreCase = true) }
            if (sp.alreadyMatches && existing != null) {
                val bytes = cardFs.read(CardFolder.NOVAREC, existing)
                if (bytes.contentEquals(sp.bytes)) {
                    repository.markSlotExported(sp.slot, sp.recipeId, sp.fingerprint)
                    return CardOpResult(sp.slot, sp.targetName, true, "Already up to date on card")
                }
            }
            if (existing != null) {
                val backupName = chooseBackupName(sp.targetName, files.map { it.name })
                val renamed = cardFs.rename(CardFolder.NOVAREC, existing, backupName)
                if (renamed != null && !renamed.name.equals(sp.targetName, ignoreCase = true)) {
                    backup = Backup.Renamed(renamed, sp.targetName)
                } else {
                    val oldBytes = try {
                        cardFs.read(CardFolder.NOVAREC, existing)
                    } catch (e: Exception) {
                        return CardOpResult(sp.slot, sp.targetName, false, "Cannot preserve previous contents of ${sp.targetName}: ${e.message ?: "read failed"}")
                    }
                    val key = "slot_${sp.slot}_${System.currentTimeMillis()}_${sp.targetName}.bak"
                    backups.save(key, oldBytes)
                    backup = Backup.Bytes(key, oldBytes, sp.targetName)
                    // Without a safe rename, remove the old file only after the verified backup exists.
                    val removed = try {
                        cardFs.delete(CardFolder.NOVAREC, existing)
                    } catch (e: Exception) {
                        return CardOpResult(sp.slot, sp.targetName, false, "Cannot remove existing ${sp.targetName} after backup: ${e.message ?: "delete failed"}")
                    }
                    if (!removed) {
                        return CardOpResult(sp.slot, sp.targetName, false, "Cannot remove existing ${sp.targetName} after backup; previous file left intact")
                    }
                }
            }
            val created = cardFs.create(CardFolder.NOVAREC, sp.targetName, "application/octet-stream")
            createdNew = created
            if (created.name != sp.targetName) {
                runCatching { cardFs.delete(CardFolder.NOVAREC, created) }
                createdNew = null
                val restoreMsg = restore(backup)
                return CardOpResult(
                    sp.slot, sp.targetName, false,
                    "Provider created '${created.name}' instead of '${sp.targetName}'; refused success." +
                        if (restoreMsg != null) " $restoreMsg" else ""
                )
            }
            cardFs.write(CardFolder.NOVAREC, created, sp.bytes)
            val readBack = cardFs.read(CardFolder.NOVAREC, created)
            if (!readBack.contentEquals(sp.bytes)) {
                runCatching { cardFs.delete(CardFolder.NOVAREC, created) }
                createdNew = null
                val restoreMsg = restore(backup)
                return CardOpResult(
                    sp.slot, sp.targetName, false,
                    "Read-back verification failed for ${sp.targetName}." + if (restoreMsg != null) " $restoreMsg" else ""
                )
            }
            // Success: discard a safe-rename backup.
            if (backup is Backup.Renamed) {
                runCatching { cardFs.delete(CardFolder.NOVAREC, backup.file) }
            }
            repository.markSlotExported(sp.slot, sp.recipeId, sp.fingerprint)
            val note = if (sp.occupied) "Replaced ${sp.targetName}" else "Wrote and verified ${sp.targetName}"
            return CardOpResult(sp.slot, sp.targetName, true, note)
        } catch (e: Exception) {
            runCatching { createdNew?.let { cardFs.delete(CardFolder.NOVAREC, it) } }
            val restoreMsg = restore(backup)
            val base = "Failed to export ${sp.targetName}: ${e.message ?: "provider error"}"
            return CardOpResult(sp.slot, sp.targetName, false, base + if (restoreMsg != null) " $restoreMsg" else "")
        }
    }

    private suspend fun restore(backup: Backup?): String? {
        if (backup == null) return null
        return when (backup) {
            is Backup.Renamed -> {
                val restored = cardFs.rename(CardFolder.NOVAREC, backup.file, backup.originalName)
                if (restored != null) "Restored previous ${backup.originalName}." else "Previous contents remain at '${backup.file.name}'."
            }
            is Backup.Bytes -> {
                try {
                    val created = cardFs.create(CardFolder.NOVAREC, backup.originalName, "application/octet-stream")
                    cardFs.write(CardFolder.NOVAREC, created, backup.bytes)
                    val rb = cardFs.read(CardFolder.NOVAREC, created)
                    if (rb.contentEquals(backup.bytes)) "Restored previous ${backup.originalName} from app backup."
                    else "Backup restore verification failed for ${backup.originalName}; copy saved in app storage."
                } catch (e: Exception) {
                    "Backup restore failed for ${backup.originalName}; copy saved in app storage."
                }
            }
        }
    }

    /** Explicit separate card-clear action; deletes only named NOVAREC/Rk.NVR files, never LUTs or other files. */
    suspend fun clearCardSlots(slots: List<Int>): List<CardOpResult> {
        if (!cardFs.hasFolder(CardFolder.NOVAREC)) {
            return slots.map { CardOpResult(it, "R$it.NVR", false, "Select the card NOVAREC folder first") }
        }
        val results = ArrayList<CardOpResult>()
        val files = try {
            cardFs.list(CardFolder.NOVAREC)
        } catch (e: Exception) {
            return slots.map { CardOpResult(it, "R$it.NVR", false, "Cannot list NOVAREC: ${e.message}") }
        }
        for (slot in slots.distinct().sorted()) {
            val name = "R$slot.NVR"
            val file = files.firstOrNull { it.name.equals(name, ignoreCase = true) }
            if (file == null) {
                results += CardOpResult(slot, name, true, "No $name on card")
                continue
            }
            try {
                val deleted = cardFs.delete(CardFolder.NOVAREC, file)
                results += CardOpResult(slot, file.name, deleted, if (deleted) "Deleted ${file.name} from card" else "Provider refused to delete ${file.name}")
            } catch (e: Exception) {
                results += CardOpResult(slot, file.name, false, "Cannot delete ${file.name}: ${e.message}")
            }
        }
        return results
    }

    private fun chooseBackupName(targetName: String, existingNames: List<String>): String {
        val lower = existingNames.map { it.lowercase() }.toSet()
        val candidates = listOf("$targetName.bak", "$targetName.bk2", "$targetName.bk3", "$targetName.old")
        return candidates.firstOrNull { it.lowercase() !in lower } ?: "$targetName.bak"
    }

    private fun allocateFreeStem(base: String, usedLower: Set<String>, avoidLocalStems: Set<String> = emptySet()): String {
        val clean = base.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' || it == '_' }.ifEmpty { "LUT" }
        for (n in 2..9999) {
            val suffix = n.toString()
            val prefix = clean.take((8 - suffix.length).coerceAtLeast(0))
            val cand = (prefix + suffix).take(8)
            if ("$cand.CUB".lowercase() !in usedLower && cand.lowercase() !in avoidLocalStems) return cand
        }
        return ("L" + System.nanoTime()).take(8).uppercase()
    }
}
