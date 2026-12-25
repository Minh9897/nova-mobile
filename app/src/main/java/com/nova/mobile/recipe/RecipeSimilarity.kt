package com.nova.mobile.recipe

import kotlin.math.abs

internal val colorBands = listOf("Red", "Orange / Skin", "Yellow", "Green", "Cyan", "Blue", "Violet", "Magenta")

internal data class SettingDifference(val label: String, val left: String, val right: String)

internal object RecipeSimilarity {
    const val NEAR = 92
    const val SUGGEST = 75

    // Distances are in tenths of a point. Every slider step costs at least one unit,
    // so only equal settings can score 100, even for a single color-band change.
    fun score(a: Recipe, b: Recipe): Int {
        if (a.film != b.film || a.variant != b.variant || a.lut != b.lut || a.base != b.base) return 0
        var cost = 5 * (abs(a.strength - b.strength) + abs(a.lutOpacity - b.lutOpacity))
        if (a.filmWb != b.filmWb) cost += 100
        cost += 30 * (abs(a.wbAmber - b.wbAmber) + abs(a.wbGreen - b.wbGreen))
        cost += 20 * abs(a.grainLevel - b.grainLevel)
        if (a.grainType != b.grainType) cost += 30
        cost += 4 * (abs(a.contrast - b.contrast) + abs(a.shadows - b.shadows) +
            abs(a.highlights - b.highlights) + abs(a.midtones - b.midtones))
        cost += 10 * (abs(a.black - b.black) + abs(a.white - b.white))
        for (i in colorBands.indices) {
            cost += 3 * abs(a.sat[i] - b.sat[i]) + 12 * abs(a.hue[i] - b.hue[i])
        }
        return (100 - (cost + 9) / 10).coerceAtLeast(0)
    }

    fun differences(a: Recipe, b: Recipe): List<SettingDifference> = buildList {
        fun field(label: String, left: Any?, right: Any?) {
            if (left != right) add(SettingDifference(label, left?.toString() ?: "None", right?.toString() ?: "None"))
        }
        field("Film", a.film, b.film)
        field("Variant", a.variant, b.variant)
        field("Strength", "${a.strength}%", "${b.strength}%")
        field("LUT", a.lut?.wire(), b.lut?.wire())
        field("Base", a.base.wire, b.base.wire)
        field("Opacity", "${a.lutOpacity}%", "${b.lutOpacity}%")
        field("Film WB", a.filmWb, b.filmWb)
        field("Blue / Amber", a.wbAmber, b.wbAmber)
        field("Magenta / Green", a.wbGreen, b.wbGreen)
        field("Grain level", a.grainLevel, b.grainLevel)
        field("Grain type", if (a.grainType == 0) "Lumix" else "Rough", if (b.grainType == 0) "Lumix" else "Rough")
        field("Contrast", a.contrast, b.contrast)
        field("Shadows", a.shadows, b.shadows)
        field("Highlights", a.highlights, b.highlights)
        field("Midtones", a.midtones, b.midtones)
        field("Black", a.black, b.black)
        field("White", a.white, b.white)
        colorBands.forEachIndexed { i, name ->
            field("$name saturation", a.sat[i], b.sat[i])
            field("$name hue", a.hue[i], b.hue[i])
        }
    }
}
