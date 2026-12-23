package com.nova.mobile.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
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
