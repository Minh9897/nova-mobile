package com.nova.mobile.share

import com.nova.mobile.data.NovaRepository
import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeCodec
import com.nova.mobile.recipe.RecipeFormatException
import com.nova.mobile.recipe.RecipeResolver
import com.nova.mobile.recipe.UnresolvedRef

sealed interface NvrImportOutcome {
    data class Imported(val recipe: Recipe, val unresolved: List<UnresolvedRef>, val errors: List<String>) : NvrImportOutcome
    data class Invalid(val message: String) : NvrImportOutcome
}

object NvrImport {
    const val MAX_IMPORT_BYTES = 513

    /** Decodes a shared/picked .NVR and always stores it as a new recipe (never replaces by name). */
    suspend fun importBytes(
        bytes: ByteArray,
        repository: NovaRepository,
        resolver: RecipeResolver,
    ): NvrImportOutcome {
        if (bytes.size > RecipeCodec.MAX_BYTES) {
            return NvrImportOutcome.Invalid("Invalid .NVR: ${bytes.size} bytes exceeds the 512-byte limit")
        }
        val recipe = try {
            RecipeCodec.decode(bytes)
        } catch (e: RecipeFormatException) {
            return NvrImportOutcome.Invalid("Invalid .NVR: ${e.message}")
        }
        val res = resolver.resolve(recipe)
        val draft = !res.ok
        val saved = recipe.copy(draft = draft)
        repository.saveRecipe(saved)
        return NvrImportOutcome.Imported(saved, res.unresolved, res.errors)
    }
}
