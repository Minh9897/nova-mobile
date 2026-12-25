package com.nova.mobile.data

import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeSimilarity

internal data class RecipeGroup(val primary: Recipe, val members: List<Recipe>)

internal data class RecipeGroups(
    val byRecipe: Map<String, RecipeGroup> = emptyMap(),
    val suggestions: Map<String, Recipe> = emptyMap(),
    val separate: Set<String> = emptySet(),
) {
    companion object {
        fun build(recipes: List<Recipe>, choices: List<GroupChoice>): RecipeGroups {
            // Changes to favorites, titles and recent activity must not pick a new primary.
            val ordered = recipes.sortedWith(compareBy(Recipe::createdAt, Recipe::id))
            val overrides = choices.associateBy { it.recipeId }
            val separate = mutableSetOf<String>()
            val pinned = linkedMapOf<String, MutableList<Recipe>>()
            val automatic = mutableListOf<Recipe>()
            for (recipe in ordered) {
                val choice = overrides[recipe.id]
                when {
                    choice == null -> automatic.add(recipe)
                    choice.groupId == null -> separate.add(recipe.id)
                    else -> {
                        val members = pinned.getOrPut(choice.groupId) { mutableListOf() }
                        if (choice.isPrimary) members.add(0, recipe) else members.add(recipe)
                    }
                }
            }

            val clusters = pinned.values.toMutableList()
            val suggestions = mutableMapOf<String, Recipe>()
            // Only compare to representatives: A near B and B near C must not chain A to C.
            for (recipe in automatic) {
                var best: MutableList<Recipe>? = null
                var score = 0
                for (cluster in clusters) {
                    val candidate = RecipeSimilarity.score(recipe, cluster.first())
                    if (candidate > score) {
                        score = candidate
                        best = cluster
                        // First fit keeps later exact copies together even when another
                        // representative closer to the copy was added in the meantime.
                        if (score >= RecipeSimilarity.NEAR) break
                    }
                }
                if (best != null && score >= RecipeSimilarity.NEAR) {
                    best.add(recipe)
                } else {
                    if (best != null && score >= RecipeSimilarity.SUGGEST) suggestions[recipe.id] = best.first()
                    clusters.add(mutableListOf(recipe))
                }
            }
            val groups = mutableMapOf<String, RecipeGroup>()
            for (members in clusters) {
                if (members.size < 2) continue
                val group = RecipeGroup(members.first(), members)
                for (member in members) groups[member.id] = group
            }
            return RecipeGroups(groups, suggestions, separate)
        }
    }
}
