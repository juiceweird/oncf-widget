package io.github.juiceweird.oncfwidget

import io.github.juiceweird.oncfwidget.data.Brand
import io.github.juiceweird.oncfwidget.data.DeparturePlanner
import io.github.juiceweird.oncfwidget.data.MOROCCO
import io.github.juiceweird.oncfwidget.data.OncfApi
import io.github.juiceweird.oncfwidget.data.OncfApiException
import io.github.juiceweird.oncfwidget.data.ScheduleParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ScheduleParserTest {

    @Test
    fun `outbound fixture yields 43 direct legs and drops multi-segment itineraries`() {
        val legs = ScheduleParser.parseLegs(Fixtures.load("schedule_250_237.json"), "250", "237")

        assertEquals(43, legs.size)
        val trains = legs.map { it.train }.toSet()
        // These three itineraries have changes (and broken segment times) and must not show up.
        assertFalse("2009" in trains)
        assertFalse("602" in trains)
        assertFalse("608" in trains)

        assertEquals(24, legs.count { Brand.fromGamme(it.gamme) == Brand.TNR })
        assertEquals(19, legs.count { Brand.fromGamme(it.gamme) == Brand.AL_ATLAS })
        assertTrue(legs.all { it.arriveMs > it.departMs })
        assertEquals(legs.map { it.departMs }.sorted(), legs.map { it.departMs })

        val first = legs.first()
        assertEquals("TM", first.train)
        assertEquals(Brand.AL_ATLAS, Brand.fromGamme(first.gamme))
        assertEquals(casablanca(2026, 12, 20, 4, 50), first.departMs)
        assertEquals(casablanca(2026, 12, 20, 5, 12), first.arriveMs)

        val last = legs.last()
        assertEquals("138", last.train)
        assertEquals("23:00", DeparturePlanner.formatTime(last.departMs))
    }

    @Test
    fun `return fixture yields 44 direct legs starting at 00_13`() {
        val legs = ScheduleParser.parseLegs(Fixtures.load("schedule_237_250.json"), "237", "250")

        assertEquals(44, legs.size)
        assertEquals(25, legs.count { Brand.fromGamme(it.gamme) == Brand.TNR })
        assertEquals(19, legs.count { Brand.fromGamme(it.gamme) == Brand.AL_ATLAS })
        assertTrue(legs.all { it.arriveMs > it.departMs })
        assertEquals(legs.map { it.departMs }.sorted(), legs.map { it.departMs })

        assertEquals("MT", legs.first().train)
        assertEquals(casablanca(2026, 12, 20, 0, 13), legs.first().departMs)
        assertEquals("00:13", DeparturePlanner.formatTime(legs.first().departMs))
        assertEquals("139", legs.last().train)
        assertEquals("23:28", DeparturePlanner.formatTime(legs.last().departMs))
    }

    @Test
    fun `legs for a different direction are ignored`() {
        val legs = ScheduleParser.parseLegs(Fixtures.load("schedule_250_237.json"), "237", "250")
        assertTrue(legs.isEmpty())
    }

    @Test
    fun `wall clock parsing ignores the bogus plus zero offset`() {
        val ms = ScheduleParser.parseWallClock("2026-12-20T18:00:00+00:00")!!
        assertEquals(casablanca(2026, 12, 20, 18, 0), ms)
        assertEquals("18:00", DeparturePlanner.formatTime(ms, MOROCCO))
        assertNull(ScheduleParser.parseWallClock("garbage"))
        assertNull(ScheduleParser.parseWallClock(null))
    }

    @Test
    fun `oncf error envelope becomes a readable exception`() {
        val error = """{"head":{"errorCode":"990","errorMessage":"Problème technique"},"body":null}"""
        val e = assertThrows(OncfApiException::class.java) {
            ScheduleParser.parseLegs(error, "250", "237")
        }
        assertEquals("Problème technique", e.message)

        val ok = """{"head":{"errorCode":0,"errorMessage":"Success"},"body":{}}"""
        assertTrue(ScheduleParser.parseLegs(ok, "250", "237").isEmpty())
    }

    @Test
    fun `schedule request body matches what oncf expects`() {
        val body = OncfApi.scheduleBody("250", "237", LocalDate.of(2026, 12, 20))

        assertEquals("250", body.getString("codeGareDepart"))
        assertEquals("237", body.getString("codeGareArrivee"))
        assertEquals(2, body.getInt("codeNiveauConfort"))
        assertEquals("2026-12-20T00:01:50+00:00", body.getString("dateDepartAller"))
        assertEquals(1, body.getInt("adulte"))
        assertEquals(0, body.getInt("kids"))
        assertTrue(body.getBoolean("isTarifReduit"))
        assertFalse(body.getBoolean("booking"))
        assertFalse(body.getBoolean("isEntreprise"))
        assertTrue(body.isNull("dateDepartAllerMax"))
        assertTrue(body.isNull("isTrainDirect"))
        assertTrue(body.isNull("dateDepartRetour"))
        assertEquals("3", body.getJSONArray("listVoyageur").getJSONObject(0).getString("codeProfilDemographique"))
        assertTrue(body.getJSONArray("listVoyageur").getJSONObject(0).isNull("numeroClient"))

        val expectedKeys = setOf(
            "codeGareDepart", "codeGareArrivee", "codeNiveauConfort", "dateDepartAller", "dateDepartAllerMax",
            "dateDepartRetour", "dateDepartRetourMax", "isTrainDirect", "isPreviousTrainAller", "isTarifReduit",
            "adulte", "kids", "listVoyageur", "booking", "isEntreprise", "token", "numeroContract", "codeTiers",
            "iTravel", "isActive",
        )
        assertEquals(expectedKeys, body.keys().asSequence().toSet())
        assertEquals(
            setOf("numeroClient", "codeTarif", "codeProfilDemographique", "dateNaissance"),
            body.getJSONArray("listVoyageur").getJSONObject(0).keys().asSequence().toSet(),
        )
    }

    @Test
    fun `endpoint order tries the official host before the community mirror`() {
        val first = OncfApi.DEFAULT_BASES.first()
        assertEquals("https://www.oncf-voyages.ma", first)
        assertEquals("https://shortora.duckdns.org/oncf", OncfApi.DEFAULT_BASES.last())
    }
}
