package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class ChartsTest {
    private val t0 = Instant.parse("2026-12-05T00:00:00Z")
    private fun at(minute: Long) = t0.plusSeconds(minute * 60)
    private fun moisture(minute: Long, value: Double) = Reading(Sensor.Moisture, "ok", value, at(minute))
    private val cabai = referenceFor(1)!!

    @Test fun zoneTimeIsHeldByEachReadingUntilTheNextAndGapsCountNowhere() {
        val window = HistoryWindow(at(-60), at(600))
        // Dry for 30 minutes, pas for 60; the last reading of a stroke holds nothing, and the 150-minute pause counts nowhere.
        val split = zoneSplit(listOf(moisture(0, 20.0), moisture(30, 50.0), moisture(60, 50.0), moisture(90, 95.0), moisture(240, 50.0)),
            Sensor.Moisture, cabai, window)
        assertEquals(Duration.ofMinutes(30).toMillis(), split.low)
        assertEquals(Duration.ofMinutes(60).toMillis(), split.ok)
        assertEquals(0L, split.high)
        assertEquals(2f / 3, split.share(split.ok), 1e-6f)
        assertEquals(0f, ZoneSplit(0, 0, 0).share(0), 0f)
    }

    @Test fun rangeCapsulesHoldTheLowestHighestAndMeanOfEachSlotAndLeaveSilentSlotsEmpty() {
        val window = HistoryWindow(at(0), at(240))
        // Four one-hour slots: two readings in the first, none in the second, one at the very end of the last.
        val slots = slotsOf(listOf(listOf(moisture(5, 40.0), moisture(50, 60.0)), listOf(moisture(239, 30.0))), window, 4)
        assertEquals(40.0, slots.low[0], 0.0)
        assertEquals(60.0, slots.high[0], 0.0)
        assertEquals(50.0, slots.mean[0], 0.0)
        assertTrue(slots.mean[1].isNaN() && slots.low[1].isNaN())
        assertEquals(30.0, slots.low[3], 0.0)
        assertEquals(30.0, slots.high[3], 0.0)
    }

    @Test fun axisKeepsBothEndsAndOmitsOnlyLabelsThatWouldOverlap() {
        val fractions = listOf(0f, 3f / 7, 1f)
        assertEquals(listOf(0, 97, 250), axisLabelOffsets(300, fractions, listOf(62, 64, 50), 6))
        assertEquals(listOf(0, null, 208), axisLabelOffsets(296, fractions, listOf(100, 108, 88), 6))
        assertEquals(listOf(0, 80, null, 159), axisLabelOffsets(240, listOf(0f, .4f, .7f, 1f), listOf(36, 32, 50, 81), 6))
        assertTrue(axisLabelOffsets(0, emptyList(), emptyList(), 6).isEmpty())
    }

    @Test fun temperatureHasOnlyAHotSide() {
        assertEquals(1, zoneOf(Sensor.Temperature, 35.0, cabai))
        assertEquals(0, zoneOf(Sensor.Temperature, 12.0, cabai))
        assertEquals(-1, zoneOf(Sensor.Ph, 5.0, cabai))
        assertEquals(1, zoneOf(Sensor.Moisture, cabai.wet, cabai))
    }

    @Test fun dayRowsAverageEachHourOfTheSevenDaysThatEndTheWindow() {
        val end = Instant.parse("2026-12-08T00:00:00Z")
        val window = HistoryWindow(end.minus(Duration.ofDays(7)), end)
        val day7 = Instant.parse("2026-12-07T13:10:00Z")
        val rows = dayRows(listOf(
            Reading(Sensor.Moisture, "ok", 40.0, day7), Reading(Sensor.Moisture, "ok", 60.0, day7.plusSeconds(30 * 60)),
            Reading(Sensor.Moisture, "ok", 70.0, end.minus(Duration.ofDays(8))), // before the window: left out
        ), Sensor.Moisture, window, 24, ZoneOffset.UTC)
        assertEquals(7, rows.size)
        assertEquals("2026-12-01", rows.first().day.toString())
        assertEquals("2026-12-07", rows.last().day.toString())
        assertEquals(50.0, rows.last().values[13], 1e-9)
        assertTrue(rows.last().values[12].isNaN())
        assertTrue(rows.dropLast(1).all { row -> row.values.all { it.isNaN() } })
    }

    @Test fun theRhythmLineNamesTheDriestHour() {
        val values = DoubleArray(24) { 60.0 }.also { it[14] = 41.0; it[3] = Double.NaN }
        val rows = List(7) { DayRow(java.time.LocalDate.of(2026, 12, 1 + it), values) }
        assertEquals("Tanah paling kering sekitar pukul 14.00", rhythmSummary(rows, Sensor.Moisture))
        assertEquals("Belum ada bacaan pada tujuh hari ini.", rhythmSummary(List(7) { DayRow(rows[it].day, DoubleArray(24) { Double.NaN }) }, Sensor.Moisture))
    }

    @Test fun spansReadInHoursAndMinutes() {
        assertEquals("45 menit", spanText(Duration.ofMinutes(45).toMillis()))
        assertEquals("5 jam 20 menit", spanText(Duration.ofMinutes(320).toMillis()))
        assertEquals("76 jam", spanText(Duration.ofMinutes(76 * 60 + 15).toMillis()))
    }

    @Test fun practiceWeekIsTheSameEachTimeAndMeetsTheScenarioWithoutAStep() {
        val case = listOf(Reading(Sensor.Moisture, "ok", 50.0, t0), Reading(Sensor.Temperature, "ok", 28.0, t0), Reading(Sensor.Ph, "ok", 6.5, t0),
            Reading(Sensor.Moisture, "ok", 49.0, at(30)))
        val week = practiceWeek(case, 1)
        assertEquals(week, practiceWeek(case, 1))
        assertNotEquals(week, practiceWeek(case, 2))
        assertEquals(3 * 7 * 48, week.size)
        assertTrue(week.all { it.at.isBefore(t0) && !it.at.isBefore(t0.minus(Duration.ofDays(7))) })
        val joining = week.filter { it.at == at(-30) }.associate { it.sensor to it.value!! }
        assertEquals(50.0, joining.getValue(Sensor.Moisture), 1.1)
        assertEquals(28.0, joining.getValue(Sensor.Temperature), 2.0)
        assertEquals(6.5, joining.getValue(Sensor.Ph), .2)
        assertTrue(week.filter { it.sensor == Sensor.Moisture }.all { it.value!! in 30.0..90.0 })
    }
}
