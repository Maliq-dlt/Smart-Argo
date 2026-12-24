package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class GardenNotesTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val today = LocalDate.of(2026, 12, 23) // a Wednesday

    private fun note(daysAgo: Long, ml: Double?, kind: String = "watering", hour: Int = 7) =
        today.minusDays(daysAgo).atTime(hour, 0).atZone(zone).toInstant().let { CareEntry("$daysAgo-$hour-$kind", "u", kind, it, it, ml, "") }

    @Test fun theWeekRunsFromMondayToSundayAndCountsOnlyWatering() {
        val week = weekOfWater(listOf(note(0, 250.0), note(0, 150.0, hour = 23), note(0, null, "pruning"), note(2, null), note(3, 900.0)), today, zone)
        assertEquals(java.time.DayOfWeek.MONDAY, week.first().day.dayOfWeek)
        assertEquals(java.time.DayOfWeek.SUNDAY, week.last().day.dayOfWeek)
        assertEquals(listOf(1, 0, 2, 0, 0, 0, 0), week.map { it.times })
        assertEquals(400.0, week[2].ml, 0.0)
        val before = weekOfWater(listOf(note(3, 900.0)), today, zone, back = 1)
        assertEquals(900.0, before.last().ml, 0.0)
        assertEquals("Minggu lalu 1 kali menyiram, 900 mL.", waterSentence(before, today))
    }

    @Test fun onlyWeeksKnownInFullCanBeLookedBackOn() {
        assertEquals(1, weeksOfWater(emptyList(), today, zone, true))
        assertEquals(3, weeksOfWater(listOf(note(12, 100.0)), today, zone, true))
        assertEquals(2, weeksOfWater(listOf(note(12, 100.0)), today, zone, false))
    }

    @Test fun theSentenceNeverInventsAnAmount() {
        assertEquals("Minggu ini belum ada siraman.", waterSentence(weekOfWater(emptyList(), today, zone), today))
        assertEquals("Minggu ini 1 kali menyiram.", waterSentence(weekOfWater(listOf(note(2, null)), today, zone), today))
        val week = weekOfWater(listOf(note(0, 250.0), note(1, 1000.0)), today, zone)
        assertEquals("Minggu ini 2 kali menyiram, 1,25 liter.", waterSentence(week, today))
        assertEquals("Rabu disiram 1 kali, 250 mL.", waterSentence(week, today, today))
        assertEquals("21 sampai 27 Desember", weekSpan(LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 27)))
        assertEquals("28 Desember sampai 3 Januari", weekSpan(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3)))
        assertEquals("Senin tidak disiram.", waterSentence(week, today, today.minusDays(2)))
    }

    @Test fun amountsReadNaturally() {
        assertEquals("999 mL", litres(999.4))
        assertEquals("1 liter", litres(999.6))
        assertEquals("1,5 liter", litres(1500.0))
    }

    @Test fun holdingPoursMoreButNeverMoreThanHalfALitre() {
        assertEquals(250, pouredMl(100))
        assertEquals(500, pouredMl(60_000))
        assertEquals(0, pouredMl(1500) % 10)
    }

    @Test fun plantsWithoutASensorKeepTheirOwnJournalId() {
        assertEquals("abc", cycleOf(cycleTarget("abc")))
        assertNull(cycleOf("abc"))
    }

    @Test fun theFullestWeekFitsUnderTheBrimAndIsNeverLostAtTheBottom() {
        for (ml in listOf(1.0, 420.0, 2_200.0, 9_400.0, 63_000.0, 400_000.0)) {
            val (holds, step) = jugScale(ml)
            assertTrue("$ml", ml <= holds)
            assertTrue("$ml", holds == step * 4.6)
        }
        assertTrue(9_400 / jugScale(9_400.0).first > .6)
    }
}
