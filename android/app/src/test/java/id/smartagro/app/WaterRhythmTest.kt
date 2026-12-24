package id.smartagro.app

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WaterRhythmTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val start = LocalDate.of(2026, 12, 2)
    private fun at(day: Int) = start.plusDays(day.toLong()).atStartOfDay(zone).toInstant()
    private fun rhythm(vararg days: Int) = waterRhythm(days.map(::at), zone)

    @Test fun localDatesAndSentences() {
        val dates = listOf(at(6), at(3), at(1).minusSeconds(1), at(0))
        assertNull(waterRhythm(dates.drop(1), zone))
        val rhythm = waterRhythm(dates, zone)!!
        assertEquals(WaterRhythm(3, start.plusDays(6), start.plusDays(9)), rhythm)
        assertEquals("Biasanya tiap 3 hari. Berikutnya Jumat.", rhythmSentence(rhythm, start.plusDays(7)))
        assertEquals("Biasanya tiap 3 hari. Hari ini waktunya.", rhythmSentence(rhythm, rhythm.next))
        assertEquals("Biasanya tiap 3 hari. Lewat 2 hari.", rhythmSentence(rhythm, rhythm.next.plusDays(2)))
    }

    @Test fun lastEightGapsAndUnroundedCutoff() {
        assertEquals(3, rhythm(0, 2, 5)?.everyDays)
        assertNull(rhythm(0, 2, 4, 11))
        assertNull(rhythm(0, 1, 3, 6, 14))
        assertEquals(2, rhythm(0, 2, 4, 10)?.everyDays)
        assertEquals(1, rhythm(0, 12, 13, 14, 15, 16, 17, 18, 19, 20)?.everyDays)
    }
}
