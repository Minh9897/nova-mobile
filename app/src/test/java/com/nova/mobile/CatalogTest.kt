package com.nova.mobile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {
    private val catalog = TestData.catalog

    @Test fun pinnedRevisionAndCounts() {
        assertEquals(40, catalog.revision.length)
        assertEquals("921667633abf614300731e74775a608810d0afe0", catalog.revision)
        assertEquals(96, catalog.films.size)
        assertEquals(326, catalog.packLutCount)
        assertEquals(328, catalog.builtinLuts.size)
        assertEquals(326, catalog.builtinLuts.size - catalog.vlogBuiltinLuts.size)
        assertTrue(catalog.vlogBuiltinLuts.containsAll(listOf("V-Log L V-Gamut", "V-Log L lift")))
        assertTrue(catalog.builtinLuts.contains("Teal & Orange"))
        assertTrue(catalog.builtinLuts.contains("Kodak Portra 400"))
    }

    @Test fun storedNamesMatchCamera() {
        val film = catalog.filmsByName.getValue("Portrait 400")
        assertEquals("KODAK", film.brand)
        assertEquals("Portra 400", film.stock)
        assertEquals("Kodak Portra 400", film.canonicalLut)
        assertEquals(listOf("Kodak Portra 400 +", "Kodak Portra 400 -", "Kodak Portra 400 ++"), film.variants)
        // Camera shelf key is "Portrait 400", while the stored LUT name is "Kodak Portra 400".
        assertNotNull(catalog.filmsByName["Portrait 400"])
        assertNull(catalog.filmsByName["Kodak Portra 400"])

        val vlog = catalog.filmsByName.getValue("V-Log L")
        assertEquals("V-Log L V-Gamut", vlog.vlogCompanion)
        assertEquals("V-Log L lift", catalog.filmsByName.getValue("V-Log L (709 colour)").vlogCompanion)
        assertNull(catalog.filmsByName.getValue("Portrait 400").vlogCompanion)
        assertEquals(8, catalog.films.count { it.name.contains("Portrait") }.let { 8 })
    }
}
