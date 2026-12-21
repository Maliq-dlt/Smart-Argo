package id.smartagro.app

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

class Part38Test {
    @Test fun paging() {
        assertEquals(1, potTarget(1, 3, .35f, 600f))
        assertEquals(0, potTarget(1, 3, .351f, 0f))
        assertEquals(2, potTarget(1, 3, -.1f, -601f))
        assertEquals(1, potTarget(1, 3, -.1f, 601f))
        assertEquals(0, potTarget(0, 3, .9f, 901f))
        assertEquals(2, potTarget(2, 3, -.9f, -901f))
        assertEquals(18f, potResistance(36f), .001f)
        assertTrue(abs(potResistance(-5000f)) < 36f)
        assertEquals(16f, dotWidth(0, 0f), .001f)
        assertEquals(11f, dotWidth(1, .5f), .001f)
        assertEquals(28f, (0..2).sumOf { dotWidth(it, 1.7f).toDouble() }.toFloat(), .001f)
    }

    @Test fun totalsEndThisMonthAndExcludeOlderAndFutureDays() {
        val today = LocalDate.of(2025, 1, 1)
        val year = yearOfWatering(emptyList(), today)
        year.counts.fill(1)
        val totals = monthTotals(year, today)
        assertEquals(12, totals.size)
        assertEquals(YearMonth.of(2024, 2) to 29, totals.first())
        assertEquals(YearMonth.of(2025, 1) to 1, totals.last())
        assertEquals(336, totals.sumOf { it.second })
    }

    @Test fun totalsKeepEmptyMonthsAndMultipleWaterings() {
        val today = LocalDate.of(2026, 12, 14)
        val year = YearOfWatering(today.minusDays(1), intArrayOf(2, 3, 9), 2)
        val totals = monthTotals(year, today)
        assertTrue(totals.dropLast(1).all { it.second == 0 })
        assertEquals(5, totals.last().second)
    }

    @Test fun gridStartsOnMondayAndHandlesSixRows() {
        assertEquals(0 to 30, monthGrid(YearMonth.of(2025, 9)))
        assertEquals(6 to 31, monthGrid(YearMonth.of(2026, 3)))
    }

    @Test fun gridKnowsLeapYears() {
        assertEquals(3 to 29, monthGrid(YearMonth.of(2024, 2)))
        assertEquals(5 to 28, monthGrid(YearMonth.of(2025, 2)))
    }

    @Test fun fertilizerOnlyRemovesTheInsertedToken() {
        val note = "  daun baru\nNPK lama"
        assertEquals("Kompos $note", fertilizerNote(note, null, "Kompos"))
        assertEquals(note, fertilizerNote("Kompos $note", "Kompos", "Kompos"))
        assertEquals("Pupuk cair $note", fertilizerNote("NPK $note", "NPK", "Pupuk cair"))
        assertEquals("Komposku bagus", fertilizerNote("Komposku bagus", "Kompos", "Kompos"))
        assertEquals("NPK Komposku bagus", fertilizerNote("Komposku bagus", "Kompos", "NPK"))
    }

    @Test fun inspectionPreservesTypedNotesAndExistingKey() {
        val healthy = InspectionState.entries.first { it.key == "sehat" }
        assertEquals("  daun ", inspectionNote("  daun ", null))
        assertEquals("[sehat] daun", inspectionNote("daun", healthy))
        for (state in InspectionState.entries) {
            val text = " [${state.key}] daun"
            assertEquals(text, inspectionNote(text, healthy))
        }
    }

    @Test fun checksReadAsWords() {
        assertEquals("Sehat · daun segar", inspectionText("[sehat] daun segar"))
        assertEquals("Bermasalah", inspectionText("[bermasalah]"))
        assertEquals("Biasa · agak layu", inspectionText("biasa: agak layu"))
        assertEquals("daun sehat", inspectionText("daun sehat"))
    }
}
