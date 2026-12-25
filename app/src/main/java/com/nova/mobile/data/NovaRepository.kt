package com.nova.mobile.data

import com.nova.mobile.catalog.Catalog
import com.nova.mobile.lut.CubeParser
import com.nova.mobile.recipe.LutAssetInfo
import com.nova.mobile.recipe.Recipe
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.security.MessageDigest
import java.util.UUID

interface LutBlobStore {
    /** Persists bytes in app-private storage and returns a relative path key. */
    fun write(id: String, bytes: ByteArray): String
    fun read(path: String): ByteArray
    fun exists(path: String): Boolean
    fun delete(path: String)
}

class AndroidLutBlobStore(private val dir: File) : LutBlobStore {
    override fun write(id: String, bytes: ByteArray): String {
        dir.mkdirs()
        val f = File(dir, "$id.cube")
        f.writeBytes(bytes)
        return f.name
    }

    fun file(path: String) = File(dir, path)
    override fun read(path: String): ByteArray = file(path).readBytes()
    override fun exists(path: String): Boolean = file(path).isFile
    override fun delete(path: String) {
        java.nio.file.Files.deleteIfExists(file(path).toPath())
    }
}

data class LutImportResult(
    val asset: LutAssetInfo,
    val deduplicated: Boolean,
    val allocatedStem: String,
    val note: String? = null,
)

data class DeletePlan(
    val recipeId: String,
    val affectedSlots: List<Int>,
)

class NovaRepository(
    private val dao: NovaDao,
    private val blobs: LutBlobStore,
    private val catalog: Catalog,
) {
    fun observeRecipes(): Flow<List<Recipe>> = dao.observeRecipes().map { list -> list.map { it.toDomain() } }
    fun observeLutAssets(): Flow<List<LutAssetEntity>> = dao.observeLuts()
    fun observeSlots(): Flow<List<SlotState>> = dao.observeSlots().map { list ->
        val bySlot = list.associateBy { it.slot }
        (1..8).map { slot ->
            val e = bySlot[slot]
            SlotState(slot, e?.recipeId, e?.exportedFingerprint, e?.exportedAt)
        }
    }

    suspend fun recipe(id: String): Recipe? = dao.recipe(id)?.toDomain()
    suspend fun recipesNow(): List<Recipe> = dao.recipesNow().map { it.toDomain() }
    suspend fun lutAssetsNow(): List<LutAssetInfo> = dao.lutsNow().map { it.toInfo() }
    suspend fun lutEntitiesNow(): List<LutAssetEntity> = dao.lutsNow()
    suspend fun slotStatesNow(): List<SlotState> {
        val bySlot = dao.slotsNow().associateBy { it.slot }
        return (1..8).map { s -> bySlot[s]?.let { SlotState(s, it.recipeId, it.exportedFingerprint, it.exportedAt) } ?: SlotState(s) }
    }

    suspend fun saveRecipe(recipe: Recipe) {
        dao.upsertRecipe(RecipeEntity.fromDomain(recipe.copy(updatedAt = System.currentTimeMillis())))
    }

    suspend fun duplicateRecipe(id: String): Recipe? {
        val original = dao.recipe(id)?.toDomain() ?: return null
        val copy = original.neutralCopy(newId = true)
        dao.upsertRecipe(RecipeEntity.fromDomain(copy))
        return copy
    }

    fun observeGroupChoices() = dao.observeGroupChoices()

    suspend fun groupRecipes(primaryId: String, members: Set<String>) {
        require(primaryId in members && members.size >= 2)
        val groupId = UUID.randomUUID().toString()
        dao.saveGroupChoices(members.map { GroupChoice(it, groupId, it == primaryId) })
    }

    suspend fun keepSeparate(ids: Collection<String>) {
        dao.saveGroupChoices(ids.map { GroupChoice(it, null) })
    }

    suspend fun resetGrouping(id: String) = dao.resetGrouping(id)

    suspend fun mergeRecipes(keep: Recipe, remove: Recipe) = dao.mergeRecipes(keep, remove)

    suspend fun setFavorite(id: String, favorite: Boolean) {
        val r = dao.recipe(id) ?: return
        dao.upsertRecipe(r.copy(favorite = favorite, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deletePlan(id: String): DeletePlan {
        val slots = dao.slotsNow().filter { it.recipeId == id }.map { it.slot }.sorted()
        return DeletePlan(id, slots)
    }

    /** Deletes only the recipe and its local slot references. Shared/imported LUT assets are never deleted here. */
    suspend fun deleteRecipeConfirmed(plan: DeletePlan) {
        dao.clearSlotsForRecipe(plan.recipeId)
        dao.deleteRecipeById(plan.recipeId)
    }

    suspend fun assignSlot(slot: Int, recipeId: String?) {
        val existing = dao.slot(slot)
        if (recipeId == null) {
            dao.upsertSlot(SlotEntity(slot, null, null, null))
        } else {
            val keepExported = if (existing?.recipeId == recipeId) existing.exportedFingerprint else null
            val keepAt = if (existing?.recipeId == recipeId) existing.exportedAt else null
            dao.upsertSlot(SlotEntity(slot, recipeId, keepExported, keepAt))
        }
    }

    suspend fun markSlotExported(slot: Int, recipeId: String, fingerprint: String) {
        val existing = dao.slot(slot)
        dao.upsertSlot(SlotEntity(slot, recipeId, fingerprint, System.currentTimeMillis()))
    }

    suspend fun clearSlot(slot: Int) {
        dao.upsertSlot(SlotEntity(slot, null, null, null))
    }

    /**
     * Card export allocated a free 8.3 name for an asset whose desired name collided
     * with different content. Keep local asset + every local card reference in sync
     * with the name that will actually exist on the card.
     */
    suspend fun renameCardStem(assetId: String, oldStem: String, newStem: String) {
        val asset = dao.lut(assetId) ?: return
        if (asset.cardStem.equals(newStem, ignoreCase = true)) return
        dao.upsertLut(asset.copy(cardStem = newStem))
        val now = System.currentTimeMillis()
        dao.recipesNow().filter { it.lutKind == "card" && it.lutValue.equals(oldStem, ignoreCase = true) }
            .forEach { dao.upsertRecipe(it.copy(lutValue = newStem, updatedAt = now)) }
    }

    suspend fun lut(id: String): LutAssetEntity? = dao.lut(id)

    suspend fun cardLutByStem(stem: String): LutAssetEntity? = dao.lutByStem(stem)

    suspend fun lutBySha(sha: String): LutAssetEntity? = dao.lutBySha(sha)

    fun readLutBytes(entity: LutAssetEntity): ByteArray = blobs.read(entity.storedPath)

    suspend fun removeLut(id: String) = dao.removeLut(id, blobs)

    /**
     * Validates, deduplicates and stores an imported .cube file in app-private storage.
     * No dependency on the original URI remains after this call.
     */
    suspend fun importCube(fileName: String, bytes: ByteArray, requestedStem: String? = null): Result<LutImportResult> {
        return runCatching {
            val cube = CubeParser.parse(bytes)
            val sha = sha256Hex(bytes)
            val existing = dao.lutBySha(sha)
            if (existing != null) {
                var asset = existing
                var note: String? = null
                if (requestedStem != null && !requestedStem.equals(existing.cardStem, ignoreCase = true)) {
                    val req = requestedStem.uppercase()
                    if (!req.matches(Regex("[A-Z0-9_]{1,8}"))) {
                        error("Card stem must be 1-8 uppercase A-Z, digits or underscores")
                    }
                    val clash = dao.lutByStem(req)
                    val referenced = dao.recipesNow().any {
                        it.lutKind == "card" && it.lutValue.equals(existing.cardStem, ignoreCase = true)
                    }
                    if ((clash != null && clash.id != existing.id) || referenced) {
                        note = "Identical LUT content is already imported as '${existing.cardStem}.CUB'."
                    } else {
                        asset = existing.copy(cardStem = req)
                        dao.upsertLut(asset)
                    }
                }
                return@runCatching LutImportResult(asset.toInfo(), deduplicated = true, allocatedStem = asset.cardStem, note = note)
            }
            val cleanFile = fileName.substringAfterLast('/').substringAfterLast('\\').ifBlank { "LUT.cube" }
            val baseStem = if (requestedStem != null) {
                val req = requestedStem.uppercase()
                if (!req.matches(Regex("[A-Z0-9_]{1,8}"))) error("Card stem must be 1-8 uppercase A-Z, digits or underscores")
                req
            } else deriveStem(cleanFile)
            val stem = allocateStem(baseStem)
            val stemChanged = !stem.equals(baseStem, ignoreCase = true)
            val displayName = allocateDisplayName(cleanFile.substringBeforeLast('.').ifBlank { "LUT" })
            val id = UUID.randomUUID().toString()
            val path = blobs.write(id, bytes)
            val entity = LutAssetEntity(
                id = id,
                displayName = displayName,
                fileName = cleanFile,
                cardStem = stem,
                sha256 = sha,
                size = bytes.size.toLong(),
                dim = cube.size,
                domainMinCsv = cube.domainMin.joinToString(","),
                domainMaxCsv = cube.domainMax.joinToString(","),
                storedPath = path,
                title = cube.title,
                createdAt = System.currentTimeMillis(),
            )
            dao.upsertLut(entity)
            val notes = mutableListOf<String>()
            if (stemChanged) notes += "Card LUT name '$baseStem' was in use with different content; allocated '$stem.CUB'."
            if (displayName != cleanFile.substringBeforeLast('.')) notes += "Displayed as '$displayName' to distinguish it from another file with the same name."
            LutImportResult(entity.toInfo(), deduplicated = false, allocatedStem = stem, note = notes.takeIf { it.isNotEmpty() }?.joinToString(" "))
        }
    }

    private suspend fun allocateStem(base: String): String {
        if (base.matches(Regex("[A-Z0-9_]{1,8}")) && dao.lutByStem(base) == null) return base
        val clean = base.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' || it == '_' }.ifEmpty { "LUT" }
        for (n in 2..9999) {
            val suffix = n.toString()
            val prefix = clean.take((8 - suffix.length).coerceAtLeast(0))
            val candidate = (prefix + suffix).take(8)
            if (dao.lutByStem(candidate) == null) return candidate
        }
        return UUID.randomUUID().toString().replace("-", "").take(8).uppercase()
    }

    private suspend fun allocateDisplayName(base: String): String {
        val existingNames = dao.lutsNow().map { it.displayName.lowercase() }.toSet()
        if (base.lowercase() !in existingNames) return base
        for (n in 2..9999) {
            val cand = "$base ($n)"
            if (cand.lowercase() !in existingNames) return cand
        }
        return "$base (${UUID.randomUUID().toString().take(4)})"
    }

    private fun deriveStem(fileName: String): String {
        val raw = fileName.substringBeforeLast('.').uppercase()
        val clean = raw.filter { it in 'A'..'Z' || it in '0'..'9' || it == '_' }
        return clean.take(8).ifEmpty { "LUT" }
    }

    companion object {
        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
