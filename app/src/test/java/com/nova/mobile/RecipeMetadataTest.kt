package com.nova.mobile

import com.nova.mobile.recipe.Recipe
import com.nova.mobile.recipe.RecipeMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RecipeMetadataTest {
    private val original = Recipe(title = "Original", description = "Old", tags = listOf("old"), exportName = "Camera", contrast = 12)

    @Test fun importsMetadataWithoutChangingSettings() {
        val result = RecipeMetadata.parse("""{"title":"Sunset","description":"Warm","tags":[" travel ","TRAVEL","warm"]}""").applyTo(original)
        assertEquals(original.copy(title = "Sunset", description = "Warm", tags = listOf("travel", "warm")), result)
    }

    @Test fun omittedFieldsRemainAndEmptyFieldsClear() {
        val result = RecipeMetadata.parse("""{"description":"","tags":[]}""").applyTo(original)
        assertEquals(original.copy(description = "", tags = emptyList()), result)
    }

    @Test fun rejectsInvalidMetadata() {
        listOf("{}", "[]", "{", "{\"title\":null}", "{\"description\":3}",
            "{\"tags\":\"warm\"}", "{\"tags\":[\"warm\",1]}", "{\"title\":\"x\"} trailing").forEach { input ->
            assertThrows("Expected rejection for $input", Exception::class.java) { RecipeMetadata.parse(input) }
        }
    }
}
