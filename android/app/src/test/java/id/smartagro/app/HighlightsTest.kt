package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class HighlightsTest {
    private val start = Instant.parse("2026-12-05T07:00:00Z")
    private val utc = ZoneOffset.UTC
    private fun at(minute: Long) = start.plusSeconds(minute * 60)
    private fun read(sensor: Sensor, minute: Long, value: Double, quality: String = "ok") = Reading(sensor, quality, value, at(minute))
    private fun water(minute: Long, ml: Double? = 250.0) = CareEntry("c$minute", "u1", "watering", at(minute), at(minute), ml, "")

    @Test fun nothingIsSaidWithoutData() {
        assertEquals(emptyList<String>(), highlights(emptyList(), emptyList(), at(0), utc))
    }

    @Test fun moistureMovementIsReadFromTrustedReadingsOnly() {
        val falling = listOf(60.0, 58.0, 55.0, 52.0, 50.0).mapIndexed { i, v -> read(Sensor.Moisture, i * 30L, v) } +
            read(Sensor.Moisture, 150, 99.0, quality = "suspect")
        assertEquals(listOf("Kelembapan turun 10% sejak pukul 07.00."), highlights(falling, emptyList(), at(300), utc))
        val steady = listOf(50.0, 51.0, 50.0, 52.0).mapIndexed { i, v -> read(Sensor.Moisture, i * 30L, v) }
        assertEquals(listOf("Kelembapan stabil sejak pukul 07.00."), highlights(steady, emptyList(), at(300), utc))
        // Seen the next day, the time says so.
        assertEquals("Kelembapan turun 10% sejak kemarin pukul 07.00.", highlights(falling, emptyList(), at(24 * 60 + 60), utc).first())
    }

    @Test fun theLastWateringSaysWhatItDidWhenTheReadingsShowIt() {
        val readings = listOf(read(Sensor.Moisture, 150, 31.0), read(Sensor.Moisture, 210, 50.0))
        assertEquals(listOf("Siraman hari ini pukul 10.00 menaikkan kelembapan 19%."),
            highlights(readings, listOf(water(60), water(180)), at(300), utc))
        assertEquals(listOf("Terakhir disiram hari ini pukul 10.00, 250 mL."), highlights(emptyList(), listOf(water(180)), at(300), utc))
        assertEquals(listOf("Terakhir disiram 3 hari lalu."), highlights(emptyList(), listOf(water(180, null)), at(3 * 24 * 60), utc))
        // Practice: the note is from today while the readings (and so "now") are from the scenario's earlier day.
        assertEquals(listOf("Terakhir disiram hari ini pukul 10.00, 250 mL."), highlights(emptyList(), listOf(water(180 + 21 * 24 * 60)), at(300), utc))
    }

    @Test fun theWarmestHourNeedsADayOfFourReadings() {
        val warm = listOf(24.0, 27.5, 31.2, 29.0).mapIndexed { i, v -> read(Sensor.Temperature, i * 120L, v) }
        assertEquals(listOf("Tanah paling hangat 31,2 °C pukul 11.00."), highlights(warm, emptyList(), at(480), utc))
        assertEquals(emptyList<String>(), highlights(warm.take(3), emptyList(), at(480), utc))
        val flat = listOf(27.0, 27.2, 27.4, 27.1).mapIndexed { i, v -> read(Sensor.Temperature, i * 120L, v) }
        assertEquals(emptyList<String>(), highlights(flat, emptyList(), at(480), utc))
    }

    @Test fun barsAreOnePerReadingOrTheMeanOfEachSlice() {
        val few = (0L..4L).map { read(Sensor.Moisture, it * 30, 40.0 + it) }
        val window = HistoryWindow(at(0), at(24 * 60))
        assertEquals(listOf(40.0, 41.0, 42.0, 43.0, 44.0), barsOver(few, Sensor.Moisture, window, 24).map { it?.value })
        // Every 30 minutes for a day: two readings per hourly bar; an hour without readings stays empty.
        val day = (0L until 48L).filter { it !in 10L..11L }.map { read(Sensor.Moisture, it * 30, it.toDouble()) }
        val bars = barsOver(day, Sensor.Moisture, window, 24)
        assertEquals(24, bars.size)
        assertEquals(.5, bars[0]!!.value, 1e-9)
        assertNull(bars[5])
        assertEquals(at(47 * 30), bars[23]!!.at)
    }
}
