package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class ChartBarsTest {
    private val start = Instant.parse("2026-12-05T07:00:00Z")
    private fun at(minute: Long) = start.plusSeconds(minute * 60)
    private fun read(sensor: Sensor, minute: Long, value: Double, quality: String = "ok") = Reading(sensor, quality, value, at(minute))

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
