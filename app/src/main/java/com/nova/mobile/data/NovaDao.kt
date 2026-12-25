package com.nova.mobile.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeSimilarity
import kotlinx.coroutines.flow.Flow

@Dao
interface NovaDao {
    @Query("SELECT * FROM recipes ORDER BY updatedAt DESC")
    fun observeRecipes(): Flow<List<RecipeEntity>>

    @Query("SELECT * FROM recipes WHERE id = :id")
    suspend fun recipe(id: String): RecipeEntity?

    @Query("SELECT * FROM recipes")
    suspend fun recipesNow(): List<RecipeEntity>

    @Upsert
    suspend fun upsertRecipe(entity: RecipeEntity)

    @Query("DELETE FROM recipes WHERE id = :id")
    suspend fun deleteRecipeById(id: String)

    @Query("SELECT * FROM recipe_groups")
    fun observeGroupChoices(): Flow<List<GroupChoice>>

    @Upsert
    suspend fun saveGroupChoices(choices: List<GroupChoice>)

    @Query("DELETE FROM recipe_groups WHERE recipeId = :id")
    suspend fun resetGrouping(id: String)

    @Transaction
    suspend fun mergeRecipes(keep: Recipe, remove: Recipe): Boolean {
        // Reject stale confirmations, including metadata changes since comparison, and
        // anything below the similarity floor that the comparison UI offers to merge.
        if (keep.id == remove.id || recipe(keep.id)?.toDomain() != keep ||
            recipe(remove.id)?.toDomain() != remove ||
            RecipeSimilarity.score(keep, remove) < RecipeSimilarity.SUGGEST
        ) return false
        for (slot in slotsNow()) {
            // Fingerprints describe the actual card file. A new export name will show as pending.
            if (slot.recipeId == remove.id) upsertSlot(slot.copy(recipeId = keep.id))
        }
        resetGrouping(remove.id)
        deleteRecipeById(remove.id)
        return true
    }

    @Query("SELECT * FROM luts ORDER BY displayName COLLATE NOCASE")
    fun observeLuts(): Flow<List<LutAssetEntity>>

    @Query("SELECT * FROM luts")
    suspend fun lutsNow(): List<LutAssetEntity>

    @Query("SELECT * FROM luts WHERE sha256 = :sha")
    suspend fun lutBySha(sha: String): LutAssetEntity?

    @Query("SELECT * FROM luts WHERE id = :id")
    suspend fun lut(id: String): LutAssetEntity?

    @Query("SELECT * FROM luts WHERE cardStem = :stem COLLATE NOCASE")
    suspend fun lutByStem(stem: String): LutAssetEntity?

    @Query("SELECT * FROM luts WHERE fileName = :name COLLATE NOCASE")
    suspend fun lutsByFileName(name: String): List<LutAssetEntity>

    @Upsert
    suspend fun upsertLut(entity: LutAssetEntity)

    // A recipe may have been saved since the confirmation dialog opened.
    @Query("""
        DELETE FROM luts WHERE id = :id AND NOT EXISTS (
            SELECT 1 FROM recipes WHERE lutKind = 'card' AND lutValue = luts.cardStem COLLATE NOCASE
        )
    """)
    suspend fun deleteUnusedLut(id: String): Int

    @Transaction
    suspend fun removeLut(id: String, blobs: LutBlobStore) {
        val asset = lut(id) ?: return
        check(deleteUnusedLut(id) == 1) { "A recipe uses this LUT. Change its LUT before removing it." }
        // Roll back the row if the private file could not be deleted.
        blobs.delete(asset.storedPath)
    }

    @Query("SELECT * FROM slots")
    fun observeSlots(): Flow<List<SlotEntity>>

    @Query("SELECT * FROM slots")
    suspend fun slotsNow(): List<SlotEntity>

    @Query("SELECT * FROM slots WHERE slot = :slot")
    suspend fun slot(slot: Int): SlotEntity?

    @Upsert
    suspend fun upsertSlot(entity: SlotEntity)

    @Query("UPDATE slots SET recipeId = NULL, exportedFingerprint = NULL, exportedAt = NULL WHERE recipeId = :recipeId")
    suspend fun clearSlotsForRecipe(recipeId: String)

    @Query("UPDATE slots SET exportedFingerprint = :fingerprint, exportedAt = :at WHERE slot = :slot")
    suspend fun markSlotExported(slot: Int, fingerprint: String, at: Long)
}
