package com.nova.mobile.recipe

import com.nova.mobile.catalog.Catalog

/** Resolves film/variant/LUT references against the pinned catalog and locally imported LUTs. */
class RecipeResolver(
    val catalog: Catalog,
    val lutAssets: List<LutAssetInfo> = emptyList(),
    /** Extra built-in names discovered in a user-selected NOVALUTS.BIN. */
    val packBuiltinNames: Set<String> = emptySet(),
    /** Export-time planned card stems: local asset stem (uppercase) -> allocated card stem. */
    val cardStemOverrides: Map<String, String> = emptyMap(),
) {
    fun resolve(recipe: Recipe): RecipeResolution {
        val unresolved = mutableListOf<UnresolvedRef>()
        val errors = mutableListOf<String>()

        structuralErrors(recipe).forEach { errors += it }

        val filmInfo = recipe.film?.let { catalog.filmsByName[it] }
        if (recipe.film != null && filmInfo == null && recipe.film !in packBuiltinNames) {
            unresolved += UnresolvedRef("film", recipe.film, "Unknown film '${recipe.film}' in catalog revision ${catalog.revision.take(8)}")
        }
        if (filmInfo != null) {
            val variant = recipe.variant
            if (variant != null && variant !in filmInfo.variants) {
                unresolved += UnresolvedRef("variant", variant, "Unknown variant '$variant' for film '${filmInfo.name}'")
            }
        }

        when (val lut = recipe.lut) {
            null -> Unit
            is LutRef.Builtin -> {
                val known = catalog.builtinAvailability(lut.name) || lut.name in packBuiltinNames
                if (!known) unresolved += UnresolvedRef("lut", lut.wire(), "Unknown built-in LUT '${lut.name}'")
            }
            is LutRef.Card -> {
                val match = lutAssets.firstOrNull {
                    it.cardStem.equals(lut.stem, ignoreCase = true) ||
                        cardStemOverrides[it.cardStem.uppercase()]?.equals(lut.stem, ignoreCase = true) == true
                }
                if (match == null) unresolved += UnresolvedRef("lut", lut.wire(), "Missing card LUT '${lut.stem}.CUB'; import the matching .cube asset")
            }
        }

        if (filmInfo?.vlogCompanion != null) {
            val required = LutRef.Builtin(filmInfo.vlogCompanion)
            if (recipe.lut != required) {
                errors += "V-Log film '${filmInfo.name}' requires its matching built-in companion LUT '${filmInfo.vlogCompanion}'"
            }
        }
        return RecipeResolution(unresolved, errors)
    }

    fun structuralErrors(recipe: Recipe): List<String> {
        val e = mutableListOf<String>()
        if (recipe.film == null && recipe.variant != null) e += "variant must be '-' when film is '-'"
        if (recipe.base == LutBase.VLOG && recipe.film != null) e += "vlog base replaces the film; film must be '-'"
        if (recipe.base == LutBase.VLOG && recipe.lut !is LutRef.Card) e += "only a card LUT may use the vlog base"
        if (recipe.lut == null) {
            if (recipe.base != LutBase.CAMERA) e += "with no LUT the base must be camera"
            if (recipe.lutOpacity != 100) e += "with no LUT lut_opacity must be 100"
        }
        val filmInfo = recipe.film?.let { catalog.filmsByName[it] }
        if (filmInfo != null && recipe.variant != null && recipe.variant !in filmInfo.variants) {
            // reported as unresolved too; keep errors limited to contract conflicts
        }
        if (recipe.exportName.isBlank()) e += "export name is blank"
        if (!recipe.exportName.matches(Regex("[A-Za-z0-9 _-]{1,24}"))) e += "export name must be 1..24 ASCII letters, digits, spaces, hyphens or underscores"
        if (recipe.exportName != recipe.exportName.trim()) e += "export name must not have surrounding whitespace"
        return e
    }
}

/** UI transition rules; return the new recipe and an explanation when a V-Log/card choice clears something. */
object RecipeRules {
    fun selectFilm(recipe: Recipe, filmName: String?, catalog: Catalog): Pair<Recipe, String?> {
        if (filmName == null) {
            val prev = recipe.film?.let { catalog.filmsByName[it] }
            val companion = prev?.vlogCompanion
            val clearing = companion != null && recipe.lut == LutRef.Builtin(companion)
            val msg = if (clearing) "Cleared the V-Log companion LUT '${companion}' while clearing the film." else null
            return recipe.copy(
                film = null,
                variant = null,
                lut = if (clearing) null else recipe.lut,
                base = if (clearing) LutBase.CAMERA else recipe.base,
            ) to msg
        }
        val film = catalog.filmsByName[filmName] ?: return recipe to "Unknown film '$filmName'"
        val messages = mutableListOf<String>()
        var next = recipe.copy(film = film.name, variant = null)
        if (next.base == LutBase.VLOG || next.lut is LutRef.Card && recipe.base == LutBase.VLOG) {
            next = next.copy(lut = null, base = LutBase.CAMERA, lutOpacity = 100)
            messages += "The V-Log card LUT was turned off because the film replaces it."
        }
        val prevCompanion = recipe.film?.let { catalog.filmsByName[it]?.vlogCompanion }
        if (prevCompanion != null && next.lut == LutRef.Builtin(prevCompanion) && film.vlogCompanion != prevCompanion) {
            next = next.copy(lut = null)
            messages += "Cleared the previous V-Log companion LUT '$prevCompanion'."
        }
        val companion = film.vlogCompanion
        if (companion != null) {
            if (next.lut != LutRef.Builtin(companion)) {
                next = next.copy(lut = LutRef.Builtin(companion), base = LutBase.CAMERA, lutOpacity = 100)
                messages += "V-Log film '${film.name}' requires its built-in companion LUT '$companion'; selected explicitly."
            }
        }
        return next to messages.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    fun selectLut(recipe: Recipe, lut: LutRef?, catalog: Catalog): Pair<Recipe, String?> {
        if (lut == null) return recipe.copy(lut = null, base = LutBase.CAMERA, lutOpacity = 100) to null
        var next = recipe.copy(lut = lut)
        val messages = mutableListOf<String>()
        if (lut is LutRef.Builtin) {
            val companion = recipe.film?.let { catalog.filmsByName[it]?.vlogCompanion }
            if (companion != null && lut.name != companion) {
                messages += "V-Log film '${recipe.film}' requires companion LUT '$companion'; clearing the film to use '${lut.name}'."
                next = next.copy(film = null, variant = null)
            }
            if (companion == lut.name) next = next.copy(base = LutBase.CAMERA, lutOpacity = recipe.lutOpacity.takeIf { it in 0..100 } ?: 100)
        }
        if (next.base == LutBase.VLOG && lut !is LutRef.Card) {
            next = next.copy(base = LutBase.CAMERA)
            messages += "Only card LUTs can use the V-Log base; switched base to camera."
        }
        if (lut is LutRef.Card && next.base == LutBase.VLOG && next.film != null) {
            messages += "V-Log base card LUT replaces the film '${next.film}'; clearing the film."
            next = next.copy(film = null, variant = null)
        }
        return next to messages.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    fun setBase(recipe: Recipe, base: LutBase): Pair<Recipe, String?> {
        if (base == LutBase.VLOG) {
            if (recipe.lut !is LutRef.Card) return recipe to "Only a card LUT can use the V-Log base. Select a card .cube LUT first."
            val msg = if (recipe.film != null) "V-Log base replaces the film '${recipe.film}'; clearing the film." else null
            return recipe.copy(base = LutBase.VLOG, film = null, variant = null) to msg
        }
        return recipe.copy(base = LutBase.CAMERA) to null
    }

    fun setVariant(recipe: Recipe, variant: String?, catalog: Catalog): Pair<Recipe, String?> {
        if (variant == null) return recipe.copy(variant = null) to null
        val film = recipe.film?.let { catalog.filmsByName[it] } ?: return recipe to "Select a film before choosing a variant"
        if (variant !in film.variants) return recipe to "Variant '$variant' is not available for ${film.name}"
        return recipe.copy(variant = variant) to null
    }
}
