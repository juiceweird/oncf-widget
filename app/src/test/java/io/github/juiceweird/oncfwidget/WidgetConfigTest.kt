package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetConfigTest {

    @Test
    fun `default is kenitra to sale with every train type`() {
        assertEquals("250", WidgetConfig.DEFAULT.origin)
        assertEquals("237", WidgetConfig.DEFAULT.dest)
        assertEquals(setOf(Brand.TNR, Brand.AL_ATLAS, Brand.AL_BORAQ), WidgetConfig.DEFAULT.brands)
        assertTrue(Brand.OTHER !in WidgetConfig.ALL_BRANDS)
    }

    @Test
    fun `config survives a json round trip`() {
        val config = WidgetConfig(origin = "200", dest = "231", brands = setOf(Brand.AL_BORAQ, Brand.TNR))
        val json = config.toJson()
        val restored = WidgetConfig.fromJson(json)!!
        assertEquals(config, restored)
        assertEquals(config.toJson(), restored.toJson())

        val parsed = org.json.JSONObject(json)
        assertEquals("200", parsed.getString("origin"))
        assertEquals("231", parsed.getString("dest"))
        val brands = parsed.getJSONArray("brands")
        assertEquals(listOf("boraq", "tnr"), (0 until brands.length()).map { brands.getString(it) })
    }

    @Test
    fun `swap flips the direction and keeps the filters`() {
        val config = WidgetConfig("250", "237", setOf(Brand.AL_ATLAS))
        val swapped = config.swapped()
        assertEquals("237", swapped.origin)
        assertEquals("250", swapped.dest)
        assertEquals(config.brands, swapped.brands)
        assertEquals(config, swapped.swapped())
    }

    @Test
    fun `missing brands mean all brands and unknown keys are dropped`() {
        assertEquals(
            WidgetConfig.ALL_BRANDS,
            WidgetConfig.fromJson("""{"origin":"250","dest":"237"}""")!!.brands,
        )
        assertEquals(
            setOf(Brand.TNR),
            WidgetConfig.fromJson("""{"origin":"250","dest":"237","brands":["tnr","other","bogus"]}""")!!.brands,
        )
        assertEquals(
            emptySet<Brand>(),
            WidgetConfig.fromJson("""{"origin":"250","dest":"237","brands":[]}""")!!.brands,
        )
    }

    @Test
    fun `broken or incomplete config is rejected`() {
        assertNull(WidgetConfig.fromJson("not json"))
        assertNull(WidgetConfig.fromJson("""{"origin":"","dest":"237"}"""))
        assertNull(WidgetConfig.fromJson("""{"origin":"250"}"""))
    }
}
