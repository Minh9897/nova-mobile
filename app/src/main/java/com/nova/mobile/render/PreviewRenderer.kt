package com.nova.mobile.render

import com.nova.mobile.catalog.Catalog
import com.nova.mobile.catalog.FilmInfo
import com.nova.mobile.lut.CubeData
import com.nova.mobile.lut.CubeParser
import com.nova.mobile.lut.NovaPack
import com.nova.mobile.recipe.LutBase
import com.nova.mobile.recipe.LutRef
import com.nova.mobile.recipe.Recipe
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class RenderResult(
    val pixels: IntArray,
    val warnings: List<String>,
    /** Always true for this phone-side approximation of the camera pipeline. */
    val approximate: Boolean = true,
)

/**
 * Pure pixel renderer. Runs on ARGB pixels in sRGB; keeps the base at 0% LUT and
 * uses the full table at 100%. Film LUTs/tables come from a user-selected
 * NOVALUTS.BIN; card LUTs come from imported .cube data.
 */
class PreviewRenderer(private val catalog: Catalog) {

    fun render(
        source: IntArray,
        width: Int,
        height: Int,
        recipe: Recipe,
        pack: NovaPack?,
        cubes: Map<String, CubeData>,
    ): RenderResult {
        require(source.size == width * height) { "pixel buffer size mismatch" }
        val warnings = LinkedHashSet<String>()
        val film = recipe.film?.let { catalog.filmsByName[it] }
        val filmLutName: String? = when {
            film == null -> null
            recipe.variant != null -> recipe.variant
            else -> film.canonicalLut
        }
        val usePackFilm = filmLutName != null && pack != null && pack.contains(filmLutName)
        if (film != null && filmLutName != null && !usePackFilm) {
            warnings += "Film LUT '$filmLutName' is unavailable in the selected NOVALUTS.BIN; approximate film colour is shown."
        }

        val lut = recipe.lut
        var lutCube: CubeData? = null
        val usePackLut: Boolean
        when (lut) {
            null -> usePackLut = false
            is LutRef.Builtin -> {
                usePackLut = pack != null && pack.contains(lut.name)
                if (!usePackLut) warnings += "Built-in LUT '${lut.name}' preview asset is unavailable: select a matching NOVALUTS.BIN."
            }
            is LutRef.Card -> {
                lutCube = cubes[lut.stem.uppercase()]
                usePackLut = false
                if (lutCube == null) warnings += "Card LUT '${lut.stem}.CUB' preview asset is unavailable: import the matching .cube file."
            }
        }

        val grainLevel = when (recipe.grainLevel) {
            0 -> film?.defaultGrain ?: 0
            else -> recipe.grainLevel - 1
        }.coerceIn(0, 3)
        val grainAmount = when (grainLevel) {
            1 -> 0.020f
            2 -> 0.038f
            3 -> 0.062f
            else -> 0f
        } * if (recipe.grainType == 1) 1.55f else 1f

        val seed = recipe.id.hashCode()
        val filmAb = if (recipe.filmWb && film != null) film.filmWbAb else 0
        val filmGm = if (recipe.filmWb && film != null) film.filmWbGm else 0
        val ab = filmAb + recipe.wbAmber
        val gm = filmGm + recipe.wbGreen
        val filmStrength = recipe.strength / 100f
        val lutOpacity = recipe.lutOpacity / 100f
        val out = IntArray(source.size)
        val scratch = FloatArray(3)

        for (i in source.indices) {
            val argb = source[i]
            val alpha = argb ushr 24
            var r = ((argb shr 16) and 0xFF) / 255f
            var g = ((argb shr 8) and 0xFF) / 255f
            var b = (argb and 0xFF) / 255f

            // 1. Characteristic film WB + manual WB (pre-LUT linear WB, per camera formula).
            if (ab != 0 || gm != 0) {
                r *= (1f + 0.02f * ab - 0.01f * gm)
                g *= (1f + 0.01f * gm)
                b *= (1f - 0.02f * ab - 0.01f * gm)
                r = r.coerceIn(0f, 1f); g = g.coerceIn(0f, 1f); b = b.coerceIn(0f, 1f)
            }

            // 2. Film at its strength first (real pack table if available, otherwise metadata approximation).
            if (film != null && filmStrength > 0f) {
                var fr: Float; var fg: Float; var fb: Float
                if (usePackFilm && filmLutName != null) {
                    val sampled = pack!!.sampleRgb(filmLutName, r * 255f, g * 255f, b * 255f)
                    fr = sampled?.get(0) ?: r; fg = sampled?.get(1) ?: g; fb = sampled?.get(2) ?: b
                } else {
                    applyFilmApprox(film, r, g, b, scratch)
                    fr = scratch[0]; fg = scratch[1]; fb = scratch[2]
                }
                r += (fr - r) * filmStrength
                g += (fg - g) * filmStrength
                b += (fb - b) * filmStrength
            }

            // 3. LUT at its opacity, with camera base (blend from current) or V-Log base (blend from lift).
            if (lut != null) {
                var baseR = r; var baseG = g; var baseB = b
                if (recipe.base == LutBase.VLOG) {
                    liftVlog(r, g, b, scratch)
                    baseR = scratch[0]; baseG = scratch[1]; baseB = scratch[2]
                }
                var lr = baseR; var lg = baseG; var lb = baseB
                if (usePackLut && lut is LutRef.Builtin) {
                    val sampled = pack!!.sampleRgb(lut.name, baseR * 255f, baseG * 255f, baseB * 255f)
                    lr = sampled?.get(0) ?: baseR; lg = sampled?.get(1) ?: baseG; lb = sampled?.get(2) ?: baseB
                } else if (lut is LutRef.Card && lutCube != null) {
                    val sampled = CubeParser.sample(lutCube, baseR, baseG, baseB)
                    lr = sampled[0]; lg = sampled[1]; lb = sampled[2]
                }
                r = baseR + (lr - baseR) * lutOpacity
                g = baseG + (lg - baseG) * lutOpacity
                b = baseB + (lb - baseB) * lutOpacity
            }

            // 4. Tone: contrast, shadows, highlights, midtones, black/white.
            if (recipe.contrast != 0 || recipe.shadows != 0 || recipe.highlights != 0 ||
                recipe.midtones != 0 || recipe.black != 0 || recipe.white != 0
            ) {
                val l = 0.299f * r + 0.587f * g + 0.114f * b
                var nl = (l - 0.5f) * (1f + recipe.contrast / 100f) + 0.5f
                val shadowW = (1f - l).coerceIn(0f, 1f).pow(2)
                val highW = l.coerceIn(0f, 1f).pow(2)
                nl += recipe.shadows / 50f * 0.22f * shadowW
                nl += recipe.highlights / 50f * 0.22f * highW
                nl += recipe.midtones / 50f * 0.18f * (4f * l * (1f - l))
                nl -= recipe.black / 30f * 0.12f * shadowW * (1f - l)
                nl += recipe.white / 30f * 0.12f * highW * l
                nl = nl.coerceIn(0f, 1f)
                if (l > 0.001f) {
                    val k = nl / l
                    r = (r * k).coerceIn(0f, 1f)
                    g = (g * k).coerceIn(0f, 1f)
                    b = (b * k).coerceIn(0f, 1f)
                } else {
                    r = (r + nl).coerceIn(0f, 1f)
                    g = (g + nl).coerceIn(0f, 1f)
                    b = (b + nl).coerceIn(0f, 1f)
                }
            }

            // 5. Colour mixer: eight hue bands, saturation and hue shifts.
            if (recipe.sat.any { it != 0 } || recipe.hue.any { it != 0 }) {
                applyColorMixer(r, g, b, recipe.sat, recipe.hue, scratch)
                r = scratch[0]; g = scratch[1]; b = scratch[2]
            }

            // 6. Labelled still-grain approximation.
            if (grainAmount > 0f) {
                val px = i % width
                val py = i / width
                val cellSize = if (recipe.grainType == 1) 2 else 1
                val n = hashNoise(px / cellSize, py / cellSize, seed) * grainAmount *
                    (1f - 0.5f * (0.299f * r + 0.587f * g + 0.114f * b))
                r = (r + n).coerceIn(0f, 1f)
                g = (g + n).coerceIn(0f, 1f)
                b = (b + n).coerceIn(0f, 1f)
            }

            val ir = (r * 255f + 0.5f).toInt().coerceIn(0, 255)
            val ig = (g * 255f + 0.5f).toInt().coerceIn(0, 255)
            val ib = (b * 255f + 0.5f).toInt().coerceIn(0, 255)
            out[i] = (alpha shl 24) or (ir shl 16) or (ig shl 8) or ib
        }
        return RenderResult(out, warnings.toList())
    }

    private fun applyFilmApprox(film: FilmInfo, r: Float, g: Float, b: Float, out: FloatArray) {
        var rr = r; var gg = g; var bb = b
        if (film.mono) {
            val l = 0.299f * rr + 0.587f * gg + 0.114f * bb
            rr = l; gg = l; bb = l
        }
        // Punch -> contrast, colour -> saturation, warmth -> channel balance.
        val contrast = 1f + (film.punch - 3) * 0.07f
        rr = (rr - 0.5f) * contrast + 0.5f
        gg = (gg - 0.5f) * contrast + 0.5f
        bb = (bb - 0.5f) * contrast + 0.5f
        val l = 0.299f * rr + 0.587f * gg + 0.114f * bb
        val sat = if (film.mono) 1f else 1f + (film.colour - 3) * 0.10f
        rr = l + (rr - l) * sat
        gg = l + (gg - l) * sat
        bb = l + (bb - l) * sat
        if (!film.mono) {
            val warm = (film.warmth - 3) * 0.025f
            rr += warm; bb -= warm
        }
        out[0] = rr.coerceIn(0f, 1f)
        out[1] = gg.coerceIn(0f, 1f)
        out[2] = bb.coerceIn(0f, 1f)
    }

    private fun liftVlog(r: Float, g: Float, b: Float, out: FloatArray) {
        val y = 0.299f * r + 0.587f * g + 0.114f * b
        val cb = 0.5f + (b - y) / 1.772f
        val cr = 0.5f + (r - y) / 1.402f
        val ny = 32f / 255f + 0.875f * y
        val ncb = 0.5f + 0.875f * (cb - 0.5f)
        val ncr = 0.5f + 0.875f * (cr - 0.5f)
        val yc = ny; val cbc = ncb - 0.5f; val crc = ncr - 0.5f
        out[0] = (yc + 1.402f * crc).coerceIn(0f, 1f)
        out[1] = (yc - 0.344136f * cbc - 0.714136f * crc).coerceIn(0f, 1f)
        out[2] = (yc + 1.772f * cbc).coerceIn(0f, 1f)
    }

    private fun applyColorMixer(r: Float, g: Float, b: Float, sat: List<Int>, hue: List<Int>, out: FloatArray) {
        val maxc = max(r, max(g, b))
        val minc = min(r, min(g, b))
        val delta = maxc - minc
        val v = maxc
        val s = if (maxc <= 0.0001f) 0f else delta / maxc
        var h = when {
            delta <= 0.0001f -> 0f
            maxc == r -> 60f * (((g - b) / delta) % 6f)
            maxc == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        if (h < 0f) h += 360f

        val centers = CENTERS
        var wsum = 0f
        var dh = 0f
        var satAmt = 0f
        val weights = FloatArray(8)
        for (k in 0..7) {
            val d = abs(h - centers[k]).let { if (it > 180f) 360f - it else it }
            val w = max(0f, 1f - d / 60f)
            weights[k] = w
            wsum += w
        }
        if (wsum < 0.0001f) {
            var best = 0; var bestD = 999f
            for (k in 0..7) {
                val d = abs(h - centers[k]).let { if (it > 180f) 360f - it else it }
                if (d < bestD) { bestD = d; best = k }
            }
            weights[best] = 1f; wsum = 1f
        }
        for (k in 0..7) {
            val w = weights[k] / wsum
            dh += hue[k] * w
            satAmt += sat[k] * w
        }
        h = (h + dh) % 360f
        if (h < 0f) h += 360f
        val ns = (s * (1f + satAmt / 100f)).coerceIn(0f, 1f)

        val c = v * ns
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = v - c
        var rr: Float; var gg: Float; var bb: Float
        when (h.toInt() / 60) {
            0 -> { rr = c; gg = x; bb = 0f }
            1 -> { rr = x; gg = c; bb = 0f }
            2 -> { rr = 0f; gg = c; bb = x }
            3 -> { rr = 0f; gg = x; bb = c }
            4 -> { rr = x; gg = 0f; bb = c }
            else -> { rr = c; gg = 0f; bb = x }
        }
        out[0] = (rr + m).coerceIn(0f, 1f)
        out[1] = (gg + m).coerceIn(0f, 1f)
        out[2] = (bb + m).coerceIn(0f, 1f)
    }

    private fun hashNoise(x: Int, y: Int, seed: Int): Float {
        var h = x * 374761393 + y * 668265263 + seed * 1274126177
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0xFFFF) / 32767.5f) - 1f
    }

    companion object {
        // red, orange/skin, yellow, green, cyan, blue, violet, magenta
        private val CENTERS = floatArrayOf(0f, 30f, 60f, 120f, 180f, 240f, 285f, 330f)
        private val BAND_NAMES = listOf("Red", "Orange/Skin", "Yellow", "Green", "Cyan", "Blue", "Violet", "Magenta")
    }
}
