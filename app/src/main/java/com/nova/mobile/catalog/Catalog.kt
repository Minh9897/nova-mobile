package com.nova.mobile.catalog

import org.json.JSONObject

data class FilmInfo(
    val name: String,
    val description: String,
    val brand: String,
    val stock: String,
    val process: String,
    val kind: String,
    val iso: Int,
    val group: String,
    val mono: Boolean,
    val defaultGrain: Int,
    val punch: Int,
    val colour: Int,
    val warmth: Int,
    val canonicalLut: String?,
    val variants: List<String>,
    val vlogCompanion: String?,
    val filmWbAb: Int = 0,
    val filmWbGm: Int = 0,
) {
    val hasLut: Boolean get() = canonicalLut != null
}

data class Catalog(
    val revision: String,
    val commitDate: String,
    val packLutCount: Int,
    val packSha256: String,
    val builtinLuts: List<String>,
    val builtinLutSet: Set<String>,
    val vlogBuiltinLuts: Set<String>,
    val films: List<FilmInfo>,
    val filmsByName: Map<String, FilmInfo>,
) {
    fun builtinAvailability(name: String): Boolean = name in builtinLutSet

    companion object {
        fun fromJson(text: String): Catalog {
            val root = JSONObject(text)
            val pack = root.getJSONObject("pack")
            val builtinsJson = root.getJSONArray("builtin_luts")
            val builtins = buildList { for (i in 0 until builtinsJson.length()) add(builtinsJson.getString(i)) }
            val vlogJson = root.getJSONArray("vlog_builtin_luts")
            val vlog = buildSet { for (i in 0 until vlogJson.length()) add(vlogJson.getString(i)) }
            val filmsJson = root.getJSONArray("films")
            val films = buildList {
                for (i in 0 until filmsJson.length()) {
                    val o = filmsJson.getJSONObject(i)
                    val vars = o.optJSONArray("variants")?.let { a ->
                        buildList { for (k in 0 until a.length()) add(a.getString(k)) }
                    } ?: emptyList()
                    add(
                        FilmInfo(
                            name = o.getString("name"),
                            description = o.optString("description", ""),
                            brand = o.optString("brand", ""),
                            stock = o.optString("stock", ""),
                            process = o.optString("process", ""),
                            kind = o.optString("kind", ""),
                            iso = o.optInt("iso", 0),
                            group = o.optString("group", ""),
                            mono = o.optBoolean("mono", false),
                            defaultGrain = o.optInt("default_grain", 0),
                            punch = o.optInt("punch", 3),
                            colour = o.optInt("colour", 3),
                            warmth = o.optInt("warmth", 3),
                            canonicalLut = if (o.isNull("canonical_lut")) null else o.getString("canonical_lut"),
                            variants = vars,
                            vlogCompanion = if (o.isNull("vlog_companion")) null else o.getString("vlog_companion"),
                            filmWbAb = o.optInt("film_wb_ab", 0),
                            filmWbGm = o.optInt("film_wb_gm", 0),
                        )
                    )
                }
            }
            return Catalog(
                revision = root.getString("nova_revision"),
                commitDate = root.optString("nova_commit_date", ""),
                packLutCount = pack.optInt("record_count", 326),
                packSha256 = pack.optString("sha256", ""),
                builtinLuts = builtins,
                builtinLutSet = builtins.toSet(),
                vlogBuiltinLuts = vlog,
                films = films,
                filmsByName = films.associateBy { it.name },
            )
        }
    }
}
