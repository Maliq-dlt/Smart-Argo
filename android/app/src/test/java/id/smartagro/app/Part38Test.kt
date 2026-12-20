package id.smartagro.app

import org.junit.Assert.*
import org.junit.Test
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

    @Test fun gardenFitsAndRoundTrips() {
        val edges = FloatArray(YEAR_WEEKS + 1)
        for (width in listOf(220f, 296f, 640f)) for (focus in 0 until YEAR_WEEKS) for (open in listOf(0f, .3f, 1f)) {
            fanEdges(edges, width, focus, 26f, open)
            assertEquals(width, edges.last(), .001f)
            assertEquals(focus, fanWeek(edges, width * (focus + .5f) / YEAR_WEEKS))
            for (i in 0 until YEAR_WEEKS) {
                assertTrue(edges[i] < edges[i + 1])
                assertEquals(i, fanWeek(edges, (edges[i] + edges[i + 1]) / 2))
            }
            if (open == 1f) assertEquals(26f, edges[focus + 1] - edges[focus], .001f)
        }
    }

    @Test fun weekUsesMondayAndExcludesFutureDays() {
        val year = YearOfWatering(java.time.LocalDate.of(2025, 9, 8), intArrayOf(1, 2, 9), 2)
        assertEquals("Minggu 8 September, disiram 3 kali", weekSummary(year, 0))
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
