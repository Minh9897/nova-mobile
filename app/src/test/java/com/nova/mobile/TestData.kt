package com.nova.mobile

import com.nova.mobile.catalog.Catalog
import java.io.File

object TestData {
    val catalog: Catalog by lazy {
        val candidates = listOf(
            File("src/main/assets/catalog.json"),
            File("app/src/main/assets/catalog.json"),
            File("../app/src/main/assets/catalog.json"),
        )
        val f = candidates.firstOrNull { it.isFile } ?: error("catalog.json not found from ${File(".").absolutePath}")
        Catalog.fromJson(f.readText())
    }

    val fixtureA: String = """NOVA-RECIPE/1
name=Tokyo Sunset
film=Portrait 400
variant=-
strength=85
lut=-
base=camera
lut_opacity=100
film_wb=1
wb=3,-1
grain=2,0
tone=-10,12,-15,0,0,0
sat=8,0,0,-15,0,0,0,0
hue=0,0,0,0,0,-5,0,0
crc32=9EC1CD77
"""

    val fixtureB: String = """NOVA-RECIPE/1
name=Warm Test
film=Portrait 400
variant=-
strength=85
lut=card:WARM.CUB
base=camera
lut_opacity=35
film_wb=1
wb=3,-1
grain=2,0
tone=-10,12,-15,0,0,0
sat=8,0,0,-15,0,0,0,0
hue=0,0,0,0,0,-5,0,0
crc32=501DF89F
"""

    val warmCube: String = """LUT_3D_SIZE 2
0 0 0
1 0 0
0 1 0
1 1 0
0 0 0.75
1 0 0.75
0 1 0.75
1 1 0.75
"""
}
