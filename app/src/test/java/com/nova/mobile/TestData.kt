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

    /** Synthetic NLUT pack containing one 9x9x9 identity table under the given record name. */
    fun identityPackBytes(recordName: String = "Identity (test)", recordSize: Int = 2212): ByteArray {
        val bytes = ByteArray(8 + recordSize)
        "NLUT".toByteArray(Charsets.US_ASCII).copyInto(bytes, 0)
        bytes[4] = 1; bytes[5] = 0
        bytes[6] = (recordSize and 0xFF).toByte(); bytes[7] = ((recordSize shr 8) and 0xFF).toByte()
        recordName.toByteArray(Charsets.US_ASCII).copyInto(bytes, 8, 0, minOf(recordName.length, 19))
        var ti = 8 + 24
        for (iy in 0 until 9) for (ib in 0 until 9) for (ir in 0 until 9) {
            bytes[ti++] = minOf(iy * 8, 63).toByte()
            bytes[ti++] = minOf(ib * 8, 63).toByte()
            bytes[ti++] = minOf(ir * 8, 63).toByte()
        }
        return bytes
    }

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
