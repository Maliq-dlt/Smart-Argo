package id.smartagro.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AirTest {
    private fun sky(condition: String, rain: Double = 0.0, wind: Double = 1.0) = WeatherSnapshot("2026-12-24T10:00", condition, 25.0, 80.0, 50.0, wind, rain, emptyList())

    @Test fun wordsFollowRainAndWind() {
        assertEquals("Gerimis", skyWords(sky("hujan", .3)))
        assertEquals("Hujan", skyWords(sky("hujan", 2.0)))
        assertEquals("Hujan deras", skyWords(sky("hujan", 9.0)))
        assertEquals("Hujan petir", skyWords(sky("badai", 9.0, 12.0)))
        assertEquals("Berangin", skyWords(sky("cerah", wind = 9.0)))
        assertEquals("Mendung", skyWords(sky("mendung")))
    }

    @Test fun moreRainIsMoreRain() {
        val amounts = listOf(0.0, .3, 2.0, 8.0, 40.0).map { airOf(sky("hujan", it)).rain }
        assertEquals(amounts.sorted(), amounts)
        assertTrue(amounts.first() > 0f && amounts.last() <= 1f)
        assertEquals(0f, airOf(sky("mendung", 3.0)).rain)
        assertEquals(Air.None, airOf(null))
    }

    @Test fun oneRealPotAndEveryKindOfSkyAmongTheOthers() {
        val words = listOf("Cabai teras", "Sirih balkon", "Cabai pagar", "Anggrek beranda", "Melati genteng", REAL_SKY_POT).mapNotNull(::practiceSky).map { it.label }
        assertEquals(setOf("Mendung", "Gerimis", "Berangin", "Hujan deras", "Hujan petir", "Cerah"), words.toSet())
        assertNull(practiceSky("Monstera sudut"))
        assertNull(practiceMinute(REAL_SKY_POT))
        assertEquals(setOf("pagi", "siang", "sore", "malam"), listOf("Cabai teras", "Sirih balkon", "Cabai pagar", "Anggrek beranda", "Melati genteng").map { partOfDay(practiceMinute(it)!!) }.toSet())
    }

    @Test fun openMeteoReadsLikeOurServer() {
        val hours = (0..23).joinToString(",") { "\"2026-12-24T%02d:00\"".format(it) }
        val json = JSONObject("""{"current":{"time":"2026-12-24T10:15","temperature_2m":24.5,"relative_humidity_2m":88,"precipitation":1.2,"weather_code":80,"cloud_cover":90,"wind_speed_10m":2.5,"wind_direction_10m":280},
            "hourly":{"time":[$hours],"temperature_2m":[${(0..23).joinToString(",")}],"precipitation":[${(0..23).joinToString(",") { if (it == 12) "2.5" else "0" }}],"weather_code":[${(0..23).joinToString(",") { if (it == 12) "95" else "3" }}]}}""")
        val w = fromOpenMeteo(json)
        assertEquals("Hujan", w.label)
        assertEquals(280.0, w.windFrom!!, 0.0)
        assertEquals(6, w.forecast.size)
        assertEquals("mendung", w.forecast[0].condition)
        assertEquals(ForecastHour(2, "badai", 2.5, 12.0), w.forecast[1])
    }

    @Test fun rainAndLeavesGoWhereTheWindGoes() {
        assertEquals(1f, windWay(270.0), .01f) // from the west: to the right
        assertEquals(-1f, windWay(90.0), .01f)
        assertEquals(0f, windWay(180.0), .01f)
        assertEquals("dari barat", windName(270.0))
        assertEquals("dari utara", windName(350.0))
        val windy = airOf(practiceSky("Cabai pagar"))
        assertTrue(windy.push < -.5f && airOf(practiceSky("Melati genteng")).push > .5f)
        assertEquals(windy.way, lerp(Air.None, windy, .3f).way)
    }

    @Test fun wordsStayReadableInEveryLight() {
        fun ratio(a: Color, b: Color): Float { val x = a.luminance() + .05f; val y = b.luminance() + .05f; return maxOf(x, y) / minOf(x, y) }
        val skies = listOf(Air.None, airOf(sky("cerah")), airOf(sky("mendung")), airOf(sky("hujan", 9.0)), airOf(sky("badai", 9.0)))
        for (id in listOf(1, 2, 3, 4, 5, 101, 102, 103, 104, 105)) for (base in listOf(LightPalette, DarkPalette)) {
            val ground = PotArt.of(id).ground
            val ink = base.on(ground).ink
            for (minute in 0 until 1440 step 15) for (air in skies) {
                val light = lightOf(minute, air, if (base.dark) 1f else 0f)
                for (page in if (base.dark) listOf(ground.darkTop, ground.darkBottom) else listOf(ground.top, ground.bottom)) {
                    val seen = Color(page.red * light.red, page.green * light.green, page.blue * light.blue)
                    assertTrue("pot $id menit $minute ${base.dark}: ${ratio(seen, ink)}", ratio(seen, ink) >= 4.5f)
                }
            }
        }
    }

    @Test fun lightningIsRareAndNeverFlickers() {
        val seen = (0..12_000).mapNotNull { boltAt(it / 20f)?.number }.distinct()
        assertTrue(seen.size in 30..43)
        for (n in seen.take(5)) {
            val glow = (0..160).map { Bolt(n, it / 100f).glow }
            val top = glow.indexOf(glow.max())
            assertEquals(glow.take(top + 1).sorted(), glow.take(top + 1))
            assertEquals(glow.drop(top).sortedDescending(), glow.drop(top))
        }
    }
}
