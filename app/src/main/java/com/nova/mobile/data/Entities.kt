package com.nova.mobile.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import com.nova.mobile.recipe.LutAssetInfo
import com.nova.mobile.recipe.LutBase
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import org.json.JSONArray

@Entity(tableName = "recipes")
data class RecipeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val exportName: String,
    val film: String?,
    val variant: String?,
    val strength: Int,
    val lutKind: String?,
    val lutValue: String?,
    val base: String,
    val lutOpacity: Int,
    val filmWb: Boolean,
    val wbAmber: Int,
    val wbGreen: Int,
    val grainLevel: Int,
    val grainType: Int,
    val contrast: Int,
    val shadows: Int,
    val highlights: Int,
    val midtones: Int,
    val black: Int,
    val white: Int,
    val satCsv: String,
    val hueCsv: String,
    val favorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val draft: Boolean,
    @ColumnInfo(defaultValue = "''") val description: String = "",
    @ColumnInfo(defaultValue = "'[]'") val tagsJson: String = "[]",
) {
    fun toDomain(): Recipe = Recipe(
        id = id,
        title = title,
        exportName = exportName,
        film = film,
        variant = variant,
        strength = strength,
        lut = when (lutKind) {
            "builtin" -> LutRef.Builtin(lutValue ?: "")
            "card" -> LutRef.Card(lutValue ?: "")
            else -> null
        },
        base = LutBase.fromWire(base) ?: LutBase.CAMERA,
        lutOpacity = lutOpacity,
        filmWb = filmWb,
        wbAmber = wbAmber,
        wbGreen = wbGreen,
        grainLevel = grainLevel,
        grainType = grainType,
        contrast = contrast,
        shadows = shadows,
        highlights = highlights,
        midtones = midtones,
        black = black,
        white = white,
        sat = satCsv.split(',').mapNotNull { it.toIntOrNull() }.let { if (it.size == 8) it else List(8) { 0 } },
        hue = hueCsv.split(',').mapNotNull { it.toIntOrNull() }.let { if (it.size == 8) it else List(8) { 0 } },
        favorite = favorite,
        createdAt = createdAt,
        updatedAt = updatedAt,
        draft = draft,
        description = description,
        tags = JSONArray(tagsJson).let { array -> List(array.length()) { array.getString(it) } },
    )

    companion object {
        fun fromDomain(r: Recipe): RecipeEntity = RecipeEntity(
            id = r.id,
            title = r.title,
            exportName = r.exportName,
            film = r.film,
            variant = r.variant,
            strength = r.strength,
            lutKind = when (r.lut) {
                is LutRef.Builtin -> "builtin"
                is LutRef.Card -> "card"
                null -> null
            },
            lutValue = when (r.lut) {
                is LutRef.Builtin -> r.lut.name
                is LutRef.Card -> r.lut.stem
                null -> null
            },
            base = r.base.wire,
            lutOpacity = r.lutOpacity,
            filmWb = r.filmWb,
            wbAmber = r.wbAmber,
            wbGreen = r.wbGreen,
            grainLevel = r.grainLevel,
            grainType = r.grainType,
            contrast = r.contrast,
            shadows = r.shadows,
            highlights = r.highlights,
            midtones = r.midtones,
            black = r.black,
            white = r.white,
            satCsv = r.sat.joinToString(","),
            hueCsv = r.hue.joinToString(","),
            favorite = r.favorite,
            createdAt = r.createdAt,
            updatedAt = r.updatedAt,
            draft = r.draft,
            description = r.description,
            tagsJson = JSONArray(r.tags).toString(),
        )
    }
}

/** No row means automatic matching; a null group explicitly keeps this recipe separate. */
@Entity(
    tableName = "recipe_groups",
    foreignKeys = [ForeignKey(
        entity = RecipeEntity::class, parentColumns = ["id"], childColumns = ["recipeId"],
        onDelete = ForeignKey.CASCADE,
    )],
)
data class GroupChoice(
    @PrimaryKey val recipeId: String,
    val groupId: String?,
    val isPrimary: Boolean = false,
)

@Entity(tableName = "luts")
data class LutAssetEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val fileName: String,
    val cardStem: String,
    val sha256: String,
    val size: Long,
    val dim: Int,
    val domainMinCsv: String,
    val domainMaxCsv: String,
    val storedPath: String,
    val title: String?,
    val createdAt: Long,
) {
    fun toInfo(): LutAssetInfo = LutAssetInfo(
        id = id,
        displayName = displayName,
        fileName = fileName,
        cardStem = cardStem,
        sha256 = sha256,
        size = size,
    )
}

@Entity(tableName = "slots")
data class SlotEntity(
    @PrimaryKey val slot: Int,
    val recipeId: String?,
    val exportedFingerprint: String?,
    val exportedAt: Long?,
)

data class SlotState(
    val slot: Int,
    val recipeId: String? = null,
    val exportedFingerprint: String? = null,
    val exportedAt: Long? = null,
)
