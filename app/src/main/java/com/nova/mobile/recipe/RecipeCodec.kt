package com.nova.mobile.recipe

import java.util.zip.CRC32

object RecipeCodec {
    const val MAX_BYTES = 512
    const val VERSION_LINE = "NOVA-RECIPE/1"

    private val NAME_RE = Regex("^[A-Za-z0-9 _-]{1,24}$")
    private val CSV_INT = Regex("^-?(0|[1-9][0-9]*)$")

    fun crc32(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

    fun decodeText(text: String): Recipe = decode(text.toByteArray(Charsets.UTF_8))

    /** Structural decode: version, byte rules, field order, ranges, cross-field contracts. Resolution is separate. */
    fun decode(bytes: ByteArray): Recipe {
        if (bytes.size > MAX_BYTES) fail("file is ${bytes.size} bytes; maximum is $MAX_BYTES")
        if (bytes.isEmpty()) fail("empty file")
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) fail("BOM is not allowed")
        for (i in bytes.indices) if (bytes[i] == 0x0D.toByte()) fail("CR is not allowed (LF only)")
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v != 0x0A && (v < 0x20 || v > 0x7E)) fail("non-ASCII or control byte 0x${v.toString(16)}")
        }
        if (bytes.last() != 0x0A.toByte()) fail("missing final LF")

        val text = String(bytes, Charsets.US_ASCII)
        val lines = text.split('\n').dropLast(1)
        if (lines.any { it.isEmpty() }) fail("blank lines are not allowed")
        if (lines.size != 15) fail("expected 15 lines, got ${lines.size}")
        if (lines[0] != VERSION_LINE) fail("unsupported version line '${lines[0]}'")

        val keys = listOf(
            "name", "film", "variant", "strength", "lut", "base", "lut_opacity",
            "film_wb", "wb", "grain", "tone", "sat", "hue", "crc32"
        )
        val values = HashMap<String, String>()
        for (i in keys.indices) {
            val line = lines[i + 1]
            val key = keys[i]
            val eq = line.indexOf('=')
            if (eq <= 0) fail("line ${i + 2}: expected $key=value")
            val actualKey = line.substring(0, eq)
            val value = line.substring(eq + 1)
            if (actualKey != key) fail("line ${i + 2}: expected key '$key', got '$actualKey'")
            if (value.contains('=')) fail("field '$key' contains '='")
            values[key] = value
        }

        val crcText = values.getValue("crc32")
        if (!crcText.matches(Regex("^[0-9A-F]{8}$"))) fail("crc32 must be 8 uppercase hex digits")
        // CRC covers every byte before the crc32= line, including the LF after hue.
        val crcPrefix = text.substring(0, text.lastIndexOf("crc32=")).toByteArray(Charsets.US_ASCII)
        val expected = crcText.toLong(16)
        val actual = crc32(crcPrefix)
        if (actual != expected) fail("CRC mismatch (expected %08X, got %08X)".format(expected, actual))

        val name = values.getValue("name")
        if (!NAME_RE.matches(name)) fail("name must be 1..24 ASCII letters, digits, spaces, hyphens or underscores")
        if (name != name.trim()) fail("name must not have surrounding whitespace")

        val filmRaw = values.getValue("film")
        val film = if (filmRaw == "-") null else {
            checkToken(filmRaw, "film", 63)
            filmRaw
        }
        val variantRaw = values.getValue("variant")
        val variant = if (variantRaw == "-") null else {
            checkToken(variantRaw, "variant", 19)
            variantRaw
        }
        if (film == null && variant != null) fail("variant must be '-' when film is '-'")

        val strength = parseIntStrict(values.getValue("strength"), "strength").also {
            if (it !in 0L..100L) fail("strength must be 0..100")
        }.toInt()

        val lutRaw = values.getValue("lut")
        val lut = if (lutRaw == "-") null else parseLutWire(lutRaw)
        if (lutRaw != "-" && lut == null) fail("invalid lut value '$lutRaw'")

        val base = LutBase.fromWire(values.getValue("base")) ?: fail("base must be camera or vlog")
        val lutOpacity = parseIntStrict(values.getValue("lut_opacity"), "lut_opacity").also {
            if (it !in 0L..100L) fail("lut_opacity must be 0..100")
        }.toInt()

        val filmWbInt = parseIntStrict(values.getValue("film_wb"), "film_wb")
        if (filmWbInt !in 0L..1L) fail("film_wb must be 0 or 1")

        val wb = parseCsvInts(values.getValue("wb"), 2, "wb")
        if (wb[0] !in -12..12 || wb[1] !in -12..12) fail("wb shifts must be -12..12")

        val grain = parseCsvInts(values.getValue("grain"), 2, "grain")
        if (grain[0] !in 0..4) fail("grain level must be 0..4")
        if (grain[1] !in 0..1) fail("grain type must be 0..1")

        val tone = parseCsvInts(values.getValue("tone"), 6, "tone")
        if (tone[0] !in -50..50 || tone[1] !in -50..50 || tone[2] !in -50..50 || tone[3] !in -50..50) {
            fail("contrast, shadows, highlights and midtones must be -50..50")
        }
        if (tone[4] !in 0..30 || tone[5] !in 0..30) fail("black and white must be 0..30")

        val sat = parseCsvInts(values.getValue("sat"), 8, "sat")
        if (sat.any { it !in -100..100 }) fail("saturation bands must be -100..100")
        val hue = parseCsvInts(values.getValue("hue"), 8, "hue")
        if (hue.any { it !in -24..24 }) fail("hue shifts must be -24..24")

        // Cross-field structural contract.
        if (base == LutBase.VLOG && film != null) fail("vlog base replaces the film; film must be '-'")
        if (base == LutBase.VLOG && lut !is LutRef.Card) fail("only a card LUT may use the vlog base")
        if (lut == null) {
            if (base != LutBase.CAMERA) fail("with no LUT the base must be camera")
            if (lutOpacity != 100) fail("with no LUT lut_opacity must be 100")
        }
        if (film != null && lut is LutRef.Card && base == LutBase.VLOG) fail("vlog card LUT replaces the film")

        return Recipe(
            id = java.util.UUID.randomUUID().toString(),
            title = name,
            exportName = name,
            film = film,
            variant = variant,
            strength = strength,
            lut = lut,
            base = base,
            lutOpacity = lutOpacity,
            filmWb = filmWbInt == 1L,
            wbAmber = wb[0],
            wbGreen = wb[1],
            grainLevel = grain[0],
            grainType = grain[1],
            contrast = tone[0],
            shadows = tone[1],
            highlights = tone[2],
            midtones = tone[3],
            black = tone[4],
            white = tone[5],
            sat = sat,
            hue = hue,
        )
    }

    /** Validate and encode a recipe. Throws RecipeFormatException on any violation or unresolved reference. */
    fun encode(recipe: Recipe, resolver: RecipeResolver): String {
        val res = resolver.resolve(recipe)
        val all = res.errors + res.unresolved.map { it.message }
        if (all.isNotEmpty()) throw RecipeFormatException(all.joinToString("; "))
        validateFields(recipe)
        val body = buildString {
            append(VERSION_LINE).append('\n')
            append("name=").append(recipe.exportName).append('\n')
            append("film=").append(recipe.film ?: "-").append('\n')
            append("variant=").append(recipe.variant ?: "-").append('\n')
            append("strength=").append(recipe.strength).append('\n')
            append("lut=").append(recipe.lut?.wire() ?: "-").append('\n')
            append("base=").append(recipe.base.wire).append('\n')
            append("lut_opacity=").append(recipe.lutOpacity).append('\n')
            append("film_wb=").append(if (recipe.filmWb) 1 else 0).append('\n')
            append("wb=").append(recipe.wbAmber).append(',').append(recipe.wbGreen).append('\n')
            append("grain=").append(recipe.grainLevel).append(',').append(recipe.grainType).append('\n')
            append("tone=").append(listOf(recipe.contrast, recipe.shadows, recipe.highlights, recipe.midtones, recipe.black, recipe.white).joinToString(",")).append('\n')
            append("sat=").append(recipe.sat.joinToString(",")).append('\n')
            append("hue=").append(recipe.hue.joinToString(",")).append('\n')
        }
        val crc = crc32(body.toByteArray(Charsets.US_ASCII))
        val out = body + "crc32=" + "%08X".format(crc) + "\n"
        val bytes = out.toByteArray(Charsets.US_ASCII)
        if (bytes.size > MAX_BYTES) fail("encoded recipe is ${bytes.size} bytes; maximum is $MAX_BYTES")
        // Self-check exact round trip.
        decode(bytes)
        return out
    }

    fun encodeBytes(recipe: Recipe, resolver: RecipeResolver): ByteArray =
        encode(recipe, resolver).toByteArray(Charsets.US_ASCII)

    private fun validateFields(r: Recipe) {
        if (!NAME_RE.matches(r.exportName)) fail("export name must be 1..24 ASCII letters, digits, spaces, hyphens or underscores")
        if (r.exportName != r.exportName.trim()) fail("export name must not have surrounding whitespace")
        if (r.film == null && r.variant != null) fail("variant must be '-' when film is '-'")
        if (r.film != null) checkToken(r.film, "film", 63)
        if (r.variant != null) checkToken(r.variant, "variant", 19)
        if (r.strength !in 0..100) fail("strength must be 0..100")
        if (r.lutOpacity !in 0..100) fail("lut_opacity must be 0..100")
        if (r.wbAmber !in -12..12 || r.wbGreen !in -12..12) fail("wb shifts must be -12..12")
        if (r.grainLevel !in 0..4) fail("grain level must be 0..4")
        if (r.grainType !in 0..1) fail("grain type must be 0..1")
        if (r.contrast !in -50..50 || r.shadows !in -50..50 || r.highlights !in -50..50 || r.midtones !in -50..50) fail("tone first four must be -50..50")
        if (r.black !in 0..30 || r.white !in 0..30) fail("black and white must be 0..30")
        if (r.sat.size != 8 || r.sat.any { it !in -100..100 }) fail("sat must have 8 values in -100..100")
        if (r.hue.size != 8 || r.hue.any { it !in -24..24 }) fail("hue must have 8 values in -24..24")
        if (r.base == LutBase.VLOG && r.film != null) fail("vlog base replaces the film; film must be '-'")
        if (r.base == LutBase.VLOG && r.lut !is LutRef.Card) fail("only a card LUT may use the vlog base")
        if (r.lut == null) {
            if (r.base != LutBase.CAMERA) fail("with no LUT the base must be camera")
            if (r.lutOpacity != 100) fail("with no LUT lut_opacity must be 100")
        }
        val lut = r.lut
        if (lut is LutRef.Builtin) checkToken(lut.name, "builtin LUT", 19)
        if (lut is LutRef.Card && !lut.stem.matches(Regex("[A-Z0-9_]{1,8}"))) fail("card LUT stem must be 1..8 uppercase A-Z, digits or underscores")
    }

    private fun parseLutWire(s: String): LutRef? = when {
        s.startsWith("builtin:") -> {
            val name = s.removePrefix("builtin:")
            if (name.isEmpty() || name.length > 19 || name != name.trim() || name.any { it.code !in 0x20..0x7E }) null
            else LutRef.Builtin(name)
        }
        s.startsWith("card:") -> {
            val rest = s.removePrefix("card:")
            if (rest.matches(Regex("[A-Z0-9_]{1,8}\\.CUB"))) LutRef.Card(rest.removeSuffix(".CUB")) else null
        }
        else -> null
    }

    private fun checkToken(s: String, field: String, max: Int) {
        if (s.isEmpty()) fail("$field must not be empty")
        if (s.toByteArray(Charsets.US_ASCII).size != s.length) fail("$field must be ASCII")
        if (s.length > max) fail("$field is longer than $max bytes")
        if (s != s.trim()) fail("$field must not have surrounding whitespace")
        if (s.any { it.code !in 0x20..0x7E }) fail("$field must be printable ASCII")
    }

    private fun parseIntStrict(s: String, field: String): Long {
        if (!CSV_INT.matches(s)) fail("$field: '$s' is not a canonical decimal integer")
        if (s == "-0") fail("$field: negative zero is not allowed")
        return s.toLongOrNull() ?: fail("$field overflows")
    }

    private fun parseCsvInts(s: String, count: Int, field: String): List<Int> {
        val parts = s.split(',')
        if (parts.size != count) fail("$field must have exactly $count comma-separated integers")
        return parts.map { p ->
            val v = parseIntStrict(p, field)
            if (v !in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) fail("$field overflows")
            v.toInt()
        }
    }

    private fun fail(msg: String): Nothing = throw RecipeFormatException(msg)
}
