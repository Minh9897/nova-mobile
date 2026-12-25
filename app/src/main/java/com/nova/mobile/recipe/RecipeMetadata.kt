package com.nova.mobile.recipe

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** A partial update: omitted fields leave the existing recipe unchanged. */
internal data class RecipeMetadata(
    val title: String?,
    val description: String?,
    val tags: List<String>?,
) {
    fun applyTo(recipe: Recipe): Recipe = recipe.copy(
        title = title ?: recipe.title,
        description = description ?: recipe.description,
        tags = tags ?: recipe.tags,
    )

    companion object {
        const val MAX_BYTES = 1024 * 1024

        fun parse(text: String): RecipeMetadata {
            val tokener = JSONTokener(text)
            val json = tokener.nextValue() as? JSONObject
                ?: throw IllegalArgumentException("Expected a JSON object")
            require(tokener.nextClean() == '\u0000') { "Unexpected content after JSON object" }
            require(listOf("title", "description", "tags").any(json::has)) {
                "Expected at least one of title, description or tags"
            }
            fun stringField(name: String): String? {
                if (!json.has(name)) return null
                return json.get(name) as? String ?: throw IllegalArgumentException("$name must be a string")
            }
            val tags = if (json.has("tags")) {
                val array = json.get("tags") as? JSONArray
                    ?: throw IllegalArgumentException("tags must be an array of strings")
                buildList<String> {
                    for (i in 0 until array.length()) {
                        val tag = (array.get(i) as? String
                            ?: throw IllegalArgumentException("tags must be an array of strings")).trim()
                        if (tag.isNotEmpty() && none { it.equals(tag, ignoreCase = true) }) add(tag)
                    }
                }
            } else null
            return RecipeMetadata(stringField("title"), stringField("description"), tags)
        }
    }
}
