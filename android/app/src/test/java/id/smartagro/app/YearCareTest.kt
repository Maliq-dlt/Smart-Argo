package id.smartagro.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YearCareTest {
    private val zone = ZoneOffset.UTC

    @Test fun waterings_land_on_their_day_and_the_grid_starts_on_a_monday() {
        val today = LocalDate.of(2026, 12, 13) // Sunday
        val at = Instant.parse("2026-12-10T08:00:00Z")
        val entries = listOf(
            CareEntry("a", "p", "watering", at, at, 200.0, ""),
            CareEntry("b", "p", "watering", at, at, 200.0, ""),
            CareEntry("c", "p", "fertilizing", at, at, null, ""),
        )
        val year = yearOfWatering(entries, today, zone)
        assertEquals(java.time.DayOfWeek.MONDAY, year.start.dayOfWeek)
        assertEquals(YEAR_WEEKS * 7, year.days) // a Sunday closes the last column
        assertEquals(2, year.counts[year.days - 4])
        assertEquals(2, year.counts.sum())
    }

    @Test fun the_example_year_is_stable_and_waters_more_in_the_dry_season() {
        val now = Instant.parse("2026-12-13T12:00:00Z")
        val a = exampleYear("cabai-teras", now, zone)
        assertEquals(a.map { it.observedAt }, exampleYear("cabai-teras", now, zone).map { it.observedAt })
        val dry = a.count { it.observedAt.atZone(zone).monthValue == 8 }
        val wet = a.count { it.observedAt.atZone(zone).monthValue == 2 }
        assertTrue("dry $dry wet $wet", dry > wet)
    }
}
