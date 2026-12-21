package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.StationCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StationCatalogTest {

    private val json = """
        [
          {"code":"250","fr":"KENITRA","en":"KENITRA","ar":"القنيطرة","city":"43"},
          {"code":"237","fr":"SALE","en":"SALE","ar":"سلا","city":"40"},
          {"code":"200","fr":"CASA VOYAGEURS","en":"CASA VOYAGEURS","ar":"الدار البيضاء المسافرون","city":"33"},
          {"code":"231","fr":"RABAT VILLE","en":"RABAT VILLE","ar":"الرباط المدينة","city":"39"},
          {"code":"229","fr":"RABAT AGDAL","en":"RABAT AGDAL","ar":"الرباط أكدال","city":"39"},
          {"code":"190","fr":"AEROPORT Med V","en":"AEROPORT Med V","ar":"مطار محمد الخامس","city":"30"},
          {"code":"745","fr":"AGADIR  (SUPRAT.)","en":"AGADIR (SUPRAT.)","ar":"أكادير سوبراتور","city":"158"},
          {"code":"250","fr":"DUPLICATE","en":"DUPLICATE","ar":"","city":"43"}
        ]
    """.trimIndent()

    private val catalog = StationCatalog(StationCatalog.parseStations(json))

    @Test
    fun `duplicate codes are ignored`() {
        assertEquals(7, catalog.all().size)
        assertEquals("Kénitra", catalog.label("250"))
        assertEquals("Salé Ville", catalog.label("237"))
        assertNull(catalog.station("000"))
    }

    @Test
    fun `search is case and accent insensitive in latin script`() {
        assertEquals(listOf("250"), catalog.search("keni").map { it.code })
        assertEquals(listOf("250"), catalog.search("  KENITRA ").map { it.code })
        assertEquals(listOf("250"), catalog.search("Kénitra").map { it.code })
        assertEquals(listOf("229"), catalog.search("agdal").map { it.code })
    }

    @Test
    fun `search works in arabic and ignores hamza and ta marbuta variants`() {
        assertEquals(listOf("231", "229"), catalog.search("الرباط").map { it.code })
        assertEquals(listOf("229"), catalog.search("الرباط اكدال").map { it.code })
        assertEquals(listOf("250"), catalog.search("القنيطره").map { it.code })
        assertEquals(listOf("190"), catalog.search("مطار").map { it.code })
        // Arabic search also finds stations by their Latin name.
        assertEquals(listOf("200"), catalog.search("casa voyageurs").map { it.code })
    }

    @Test
    fun `every token must match and punctuation is ignored`() {
        assertEquals(listOf("200"), catalog.search("casa voyage").map { it.code })
        assertEquals(listOf("200"), catalog.search("casa-voyageurs").map { it.code })
        assertTrue(catalog.search("casa rabat").isEmpty())
        assertTrue(catalog.search("zzz").isEmpty())
    }

    @Test
    fun `empty query lists every station`() {
        assertEquals(7, catalog.search("").size)
        assertEquals(7, catalog.search("   ").size)
        assertEquals(7, catalog.search("!!").size)
    }

    @Test
    fun `labels are prettified oncf shouting`() {
        assertEquals("Kénitra", StationCatalog.prettify("KENITRA"))
        assertEquals("Fès", StationCatalog.prettify("FES"))
        assertEquals("Meknès", StationCatalog.prettify("MEKNES"))
        assertEquals("Salé Tabriquet", StationCatalog.prettify("SALE TABRIQUET"))
        assertEquals("Casa Voyageurs", StationCatalog.prettify("CASA VOYAGEURS"))
        assertEquals("Aéroport Med V", StationCatalog.prettify("AEROPORT Med V"))
        assertEquals("Agadir (Supratours)", StationCatalog.prettify("AGADIR  (SUPRAT.)"))
        assertEquals("Kénitra", catalog.label("250"))
        assertEquals("999", catalog.label("999"))
    }
}
