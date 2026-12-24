package id.smartagro.app

import org.junit.Assert.*
import org.junit.Test

class SensorFormsTest {
    @Test fun gapsBreakEvenInsideASlot() {
        val links = slotLinks(listOf(listOf(0, 1, 2), listOf(2, 3), listOf(4, 6, 7)), 8) { it }
        assertArrayEquals(booleanArrayOf(true, false, true, false, false, false, true, false), links)
    }

    @Test fun monotoneCubicStaysInsideBothEndpoints() {
        for (a in -4..4) for (b in -4..4) for (c in -4..4) {
            val m = tangent(a.toFloat(), b.toFloat())
            val n = tangent(b.toFloat(), c.toFloat())
            for (i in 0..100) {
                val t = i / 100.0
                val u = 1 - t
                val v = u * u * t * m + u * t * t * (3 * b - n) + t * t * t * b
                assertTrue(v >= minOf(0, b) - 1e-6 && v <= maxOf(0, b) + 1e-6)
            }
        }
    }

    @Test fun oneSentenceSumsUpThePeriod() {
        val zone = java.time.ZoneId.of("Asia/Jakarta")
        val start = java.time.Instant.parse("2026-01-01T00:00:00Z")
        fun run(sensor: Sensor, vararg v: Double) = v.mapIndexed { i, x -> Reading(sensor, "ok", x, start.plusSeconds(i * 3600L)) }
        val ref = Reference(39.0, 88.0)
        assertEquals("Tanah mulai kering.", periodHeadline(Sensor.Moisture, run(Sensor.Moisture, 70.0, 45.0), 45.0, ref, false, zone))
        assertEquals("Paling hangat pukul 09.00.", periodHeadline(Sensor.Temperature, run(Sensor.Temperature, 24.0, 26.0, 29.0, 27.0), null, ref, false, zone))
        assertEquals("Suhu tanah stabil.", periodHeadline(Sensor.Temperature, run(Sensor.Temperature, 24.0, 24.5), null, ref, false, zone))
        assertEquals("pH turun 0,6 dalam 24 jam.", periodHeadline(Sensor.Ph, run(Sensor.Ph, 6.8, 6.2), null, null, false, zone))
        assertEquals("Tidak ada bacaan saat itu.", momentHeadline(Sensor.Ph, null, emptyList(), ref, false))
    }

    @Test fun theLineEndsAtTheNewestReading() {
        val to = java.time.Instant.parse("2026-12-24T06:00:00Z")
        val window = HistoryWindow(to.minusSeconds(86_400), to)
        fun r(value: Double, after: Long) = Reading(Sensor.Moisture, "ok", value, to.plusSeconds(after))
        val history = listOf(r(49.0, -1_800))
        assertEquals(listOf(49.0, 37.0), withLatest(history, r(37.0, 60), window).map { it.value })
        assertEquals(to, withLatest(history, r(37.0, 60), window).last().at)
        assertEquals(history, withLatest(history, r(37.0, 7_200), window))
        assertEquals(history, withLatest(history, r(49.0, -1_800), window))
    }
}
