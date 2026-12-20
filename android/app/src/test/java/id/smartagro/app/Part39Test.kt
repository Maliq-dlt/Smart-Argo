package id.smartagro.app

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class Part39Test {
    @Test fun measurements() {
        assertEquals("20" to "%", splitMeasurement(valueWithUnit(Sensor.Moisture, 20.0)))
        assertEquals("27,0" to "°C", splitMeasurement(valueWithUnit(Sensor.Temperature, 27.0)))
        assertEquals("6,2" to "pH", splitMeasurement(valueWithUnit(Sensor.Ph, 6.2)))
        assertEquals("-1,2" to "°C", splitMeasurement("-1,2 °C"))
    }

    @Test fun hold() {
        assertEquals(Hold.Rest, holdAt(119, false))
        assertEquals(Hold.Pull, holdAt(120, false))
        assertEquals(Hold.Pull, holdAt(449, false))
        assertEquals(Hold.Cancel, holdAt(449, true))
        assertEquals(Hold.Open, holdAt(450, false))
    }

    @Test fun actionsAndHit() {
        assertEquals(listOf(PotAction.Water, PotAction.Pin, PotAction.Open), potActions(true, false, false))
        assertEquals(listOf(PotAction.Unpin, PotAction.Open), potActions(true, true, true))
        assertEquals(listOf(PotAction.Pin, PotAction.Open), potActions(false, false, false))
        val rows = mapOf(PotAction.Open to androidx.compose.ui.geometry.Rect(0f, 30f, 90f, 60f))
        assertEquals(PotAction.Open, hitAction(rows, androidx.compose.ui.geometry.Offset(45f, 30f)))
        assertNull(hitAction(rows, androidx.compose.ui.geometry.Offset(45f, 60f)))
    }

    @Test fun nearestMoment() {
        val at = Instant.parse("2026-01-01T01:00:00Z")
        val w = HistoryWindow(at.minusSeconds(3600), at.plusSeconds(23 * 3600))
        val readings = listOf(at.minusSeconds(3000), at.plusSeconds(300))
        assertEquals(readings.last(), nearestReading(readings, at, w) { it })
        assertNull(nearestReading(readings.take(1), at, w) { it })
        assertEquals(at, nearestReading(listOf(at), at.plusSeconds(1800), w) { it })
        assertNull(nearestReading(listOf(at), at.plusSeconds(1801), w) { it })
        assertEquals("— · —", chartHeader("—", null, false))
        assertEquals("pH 6,2 · Pukul ${hhmm(at)}", chartHeader(valueWithUnit(Sensor.Ph, 6.2), at, false))
        val week = HistoryWindow(at, at.plusSeconds(7 * 86400))
        assertEquals(at, nearestReading(listOf(at), at.plusSeconds(14400), week) { it })
        assertNull(nearestReading(listOf(at), at.plusSeconds(14401), week) { it })
        assertEquals("Pukul ${hhmm(at)}", chartTime(at, false))
        assertTrue(chartTime(at, true).contains(", "))
    }

    @Test fun adviceProgress() {
        for (reading in listOf(false, true)) for (weather in listOf(false, true)) {
            val steps = adviceSteps(reading, weather)
            assertEquals(reading, steps.first().done)
            assertEquals(weather, steps.any { it.text == "Melihat cuaca" && it.done })
            assertEquals(false, steps.last().done)
            assertEquals("Menyusun saran", steps.last().text)
            assertEquals(steps.indices.map { it * 240L }, steps.map { it.delayMs })
        }
    }

    @Test fun firstLinkPerDevice() {
        val all = Sensor.entries.toSet()
        val seen = mutableSetOf<String>()
        assertNull(firstLinkKey("a", true, all, seen::contains))
        for (sensor in all) assertNull(firstLinkKey("a", false, all - sensor, seen::contains))
        seen.add(requireNotNull(firstLinkKey("a", false, all, seen::contains)))
        assertNull(firstLinkKey("a", false, all, seen::contains))
        assertEquals("first-link-b", firstLinkKey("b", false, all, seen::contains))
    }

    @Test fun batteryEstimate() {
        fun check(days: Double?, fraction: Float, band: BatteryBand?, text: String) {
            assertEquals(fraction, batteryFraction(days), .0001f)
            assertEquals(band, batteryBand(days))
            assertEquals(text, batteryText(days))
        }
        check(null, 0f, null, "Belum cukup data")
        check(.4, .4f / 14, BatteryBand.Low, "± 0,4 hari lagi")
        check(2.5, 2.5f / 14, BatteryBand.Medium, "± 2,5 hari lagi")
        check(12.0, 12f / 14, BatteryBand.High, "± 12 hari lagi")
        check(30.0, 1f, BatteryBand.High, "± 30 hari lagi")
        assertEquals(BatteryBand.Medium, batteryBand(2.0))
        assertEquals(BatteryBand.High, batteryBand(5.0))
    }
}
