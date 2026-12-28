package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.widget.WidgetConfig
import io.github.juiceweird.oncfwidget.widget.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetConfigTest {

    @Test
    fun `light glass keeps its opacity when saved or swapped`() {
        val config = WidgetConfig.DEFAULT.copy(origin = "250", dest = "237", opacity = 20)
        val restored = WidgetConfig.fromJson(config.toJson())!!
        assertEquals(config, restored)
        assertEquals(WidgetTheme.LIGHT, restored.swapped().theme)
        assertEquals(20, restored.swapped().opacity)
    }

    @Test
    fun `default has no stations and includes every train type`() {
        assertEquals("", WidgetConfig.DEFAULT.origin)
        assertEquals("", WidgetConfig.DEFAULT.dest)
        assertFalse(WidgetConfig.DEFAULT.hasStations)
        assertEquals(setOf(Brand.TNR, Brand.AL_ATLAS, Brand.AL_BORAQ), WidgetConfig.DEFAULT.brands)
        assertEquals(WidgetTheme.LIGHT, WidgetConfig.DEFAULT.theme)
        assertEquals(70, WidgetConfig.DEFAULT.opacity)
        assertTrue(Brand.OTHER !in WidgetConfig.ALL_BRANDS)
    }

    @Test
    fun `config survives a json round trip`() {
        val config = WidgetConfig(
            origin = "200",
            dest = "231",
            brands = setOf(Brand.AL_BORAQ, Brand.TNR),
            theme = WidgetTheme.DARK,
            opacity = 55,
            showTrainDestination = true,
        )
        val json = config.toJson()
        val restored = WidgetConfig.fromJson(json)!!
        assertEquals(config, restored)
        assertEquals(config.toJson(), restored.toJson())

        val parsed = org.json.JSONObject(json)
        assertEquals("200", parsed.getString("origin"))
        assertEquals("231", parsed.getString("dest"))
        assertEquals("dark", parsed.getString("theme"))
        assertEquals(55, parsed.getInt("opacity"))
        val brands = parsed.getJSONArray("brands")
        assertEquals(listOf("boraq", "tnr"), (0 until brands.length()).map { brands.getString(it) })
    }

    @Test
    fun `theme and opacity have safe defaults and limits`() {
        val legacy = WidgetConfig.fromJson("""{"origin":"250","dest":"237"}""")!!
        assertEquals(WidgetTheme.LIGHT, legacy.theme)
        assertEquals(WidgetConfig.DEFAULT_OPACITY, legacy.opacity)
        assertFalse(legacy.showTrainDestination)

        val unknown = WidgetConfig.fromJson("""{"origin":"250","dest":"237","theme":"neon"}""")!!
        assertEquals(WidgetTheme.LIGHT, unknown.theme)

        for (oldTheme in listOf("auto", "glass")) {
            val saved = WidgetConfig.fromJson("""{"origin":"250","dest":"237","theme":"$oldTheme","opacity":35}""")!!
            assertEquals(WidgetTheme.LIGHT, saved.theme)
            assertEquals(35, saved.opacity)
        }

        assertEquals(WidgetConfig.MIN_OPACITY, WidgetConfig.fromJson("""{"origin":"250","dest":"237","opacity":0}""")!!.opacity)
        assertEquals(WidgetConfig.MAX_OPACITY, WidgetConfig.fromJson("""{"origin":"250","dest":"237","opacity":999}""")!!.opacity)

        // The slider only produces multiples of 5; stored values are snapped to that grid.
        assertEquals(70, WidgetConfig.snapOpacity(69))
        assertEquals(100, WidgetConfig.snapOpacity(98))
        assertEquals(20, WidgetConfig.snapOpacity(-10))
        assertEquals(65, WidgetConfig.snapOpacity(63))
    }

    @Test
    fun `swap flips the direction and keeps the filters and look`() {
        val config = WidgetConfig("250", "237", setOf(Brand.AL_ATLAS), WidgetTheme.LIGHT, 45)
        val swapped = config.swapped()
        assertEquals("237", swapped.origin)
        assertEquals("250", swapped.dest)
        assertEquals(config.brands, swapped.brands)
        assertEquals(WidgetTheme.LIGHT, swapped.theme)
        assertEquals(45, swapped.opacity)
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

    @Test
    fun `an incomplete setup draft keeps its selected station and preferences`() {
        val draft = WidgetConfig.DEFAULT.copy(dest = "237", opacity = 35)
        val json = draft.toJson()
        assertEquals(draft, WidgetConfig.fromJson(json, allowIncomplete = true))
        assertNull(WidgetConfig.fromJson(json))
    }
}
