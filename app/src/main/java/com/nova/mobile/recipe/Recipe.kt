package com.nova.mobile.recipe

import java.util.UUID

enum class LutBase(val wire: String) {
    CAMERA("camera"),
    VLOG("vlog");

    companion object {
        fun fromWire(s: String): LutBase? = entries.firstOrNull { it.wire == s }
    }
}

sealed interface LutRef {
    data class Builtin(val name: String) : LutRef
    data class Card(val stem: String) : LutRef

    fun wire(): String = when (this) {
        is Builtin -> "builtin:$name"
        is Card -> "card:$stem.CUB"
    }

    companion object {
        fun parse(s: String): LutRef? = when {
            s == "-" -> null
            s.startsWith("builtin:") -> Builtin(s.removePrefix("builtin:"))
            s.startsWith("card:") && s.endsWith(".CUB") -> {
                val stem = s.removePrefix("card:").removeSuffix(".CUB")
                if (stem.matches(Regex("[A-Z0-9_]{1,8}"))) Card(stem) else null
            }
            else -> null
        }
    }
}

data class Recipe(
    val id: String = UUID.randomUUID().toString(),
    /** Local phone title (may be long/localized). */
    val title: String = "",
    /** ASCII 1..24 export alias written to the card as `name=`. */
    val exportName: String = "",
    val film: String? = null,
    val variant: String? = null,
    val strength: Int = 100,
    val lut: LutRef? = null,
    val base: LutBase = LutBase.CAMERA,
    val lutOpacity: Int = 100,
    val filmWb: Boolean = true,
    val wbAmber: Int = 0,
    val wbGreen: Int = 0,
    val grainLevel: Int = 0,
    val grainType: Int = 0,
    val contrast: Int = 0,
    val shadows: Int = 0,
    val highlights: Int = 0,
    val midtones: Int = 0,
    val black: Int = 0,
    val white: Int = 0,
    val sat: List<Int> = List(8) { 0 },
    val hue: List<Int> = List(8) { 0 },
    val favorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val draft: Boolean = false,
    val description: String = "",
    val tags: List<String> = emptyList(),
) {
    fun neutralCopy(newId: Boolean = false, newExportName: String = exportName): Recipe = copy(
        id = if (newId) UUID.randomUUID().toString() else id,
        title = if (newId) "$title copy" else title,
        exportName = newExportName,
        createdAt = if (newId) System.currentTimeMillis() else createdAt,
        updatedAt = System.currentTimeMillis(),
        favorite = false,
        draft = false,
    )

    companion object {
        fun neutral(): Recipe = Recipe()
    }
}

class RecipeFormatException(message: String) : Exception(message)

data class UnresolvedRef(val field: String, val value: String, val message: String)

data class RecipeResolution(
    val unresolved: List<UnresolvedRef> = emptyList(),
    val errors: List<String> = emptyList(),
) {
    val ok: Boolean get() = unresolved.isEmpty() && errors.isEmpty()
}

/** Minimal LUT asset identity used by resolution (kept UI/Android independent). */
data class LutAssetInfo(
    val id: String,
    val displayName: String,
    val fileName: String,
    val cardStem: String,
    val sha256: String,
    val size: Long,
)

fun Recipe.sanitizeExportName(fallback: String = "Recipe"): String {
    val raw = exportName.ifBlank { title }.uppercase().let { it }
    val cleaned = raw.map { ch ->
        when {
            ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == ' ' || ch == '-' || ch == '_' -> ch
            ch.code in 0x80..0xFFFF -> ' '
            else -> ' '
        }
    }.joinToString("").trim().replace(Regex("\\s+"), " ").take(24).trim()
    return cleaned.ifBlank { fallback }.take(24)
}
