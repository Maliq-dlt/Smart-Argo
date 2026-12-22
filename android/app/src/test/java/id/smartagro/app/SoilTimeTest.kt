package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class SoilTimeTest {
    private val end = Instant.parse("2026-12-22T08:00:00Z")
    private fun read(back: Long, value: Double, quality: String = "ok") = Reading(Sensor.Moisture, quality, value, end.minusSeconds(back * 60))

    @Test fun theHourIsReadBetweenItsNeighboursAndNeverAcrossAGap() {
        val day = SoilDay(listOf(read(300, 80.0), read(270, 70.0), read(60, 50.0), read(30, 44.0)), read(0, 40.0))
        assertTrue(day.ready)
        assertEquals(40f, day.at(0f)!!, .01f)
        assertEquals(42f, day.at(15f)!!, .01f)
        assertEquals(75f, day.at(285f)!!, .01f)
        assertNull(day.at(150f))
        assertNull(day.at(400f))
    }

    @Test fun onlyADayOfTrustedReadingsCanBeTravelled() {
        assertFalse(SoilDay(emptyList(), null).ready)
        assertFalse(SoilDay(listOf(read(30, 50.0)), read(0, 49.0)).ready)
        val old = SoilDay((0L..60L).map { read(it * 30, 50.0) } + read(45, 99.0, "error"), null)
        assertEquals(DAY_MINUTES, old.back.first(), .01f)
        assertEquals(50f, old.at(45f)!!, .01f)
    }

    @Test fun wordsFollowTheSoilOfThatHour() {
        val ref = referenceFor(1)
        val day = SoilDay(listOf(read(120, 34.0), read(90, 35.0), read(60, 78.0), read(30, 76.0)), read(0, 74.0))
        assertTrue(day.watered(55f))
        assertFalse(day.watered(0f))
        assertEquals("Air baru masuk ke tanah.", pastSentence(78f, ref, true))
        assertEquals("Tanah kering saat itu.", pastSentence(34f, ref, false))
        assertEquals("Tidak ada bacaan saat itu.", pastSentence(null, ref, false))
        assertEquals("Sampai sekarang naik 40%.", sinceThen(34f, 74f))
        assertEquals("Sampai sekarang hampir sama.", sinceThen(75f, 74f))
        assertTrue(hourLabel(end.minusSeconds(86_400), end, ZoneOffset.UTC).startsWith("Kemarin "))
    }
}
