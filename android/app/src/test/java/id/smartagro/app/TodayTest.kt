package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TodayTest {
    private data class Pot(val id: String, val attention: Attention, val margin: Double = 0.0, val check: String? = null, val wet: Boolean = false)
    private fun focus(vararg pots: Pot, last: String? = null) =
        pickFocus(pots.toList(), { PotCare(it.attention, it.wet, it.check, it.margin) }, last) { it.id }

    @Test fun theDriestPotLeadsAndADoubtfulReadingWaitsBehindIt() {
        val damp = Pot("a", Attention.NeedsWater, margin = -8.0)
        val driest = Pot("b", Attention.NeedsWater, margin = -20.0)
        val doubtful = Pot("c", Attention.NeedsWater, margin = -30.0, check = "Periksa posisi sensor")
        assertEquals("b", focus(damp, doubtful, driest)?.id)
        assertEquals("c", focus(Pot("w", Attention.Fine, wet = true), doubtful)?.id)
        // Too wet is a need too: it comes before a pot that is merely silent, and before the pot opened last.
        assertEquals("w", focus(Pot("s", Attention.Stale), Pot("f", Attention.Fine), Pot("w", Attention.Fine, wet = true), last = "f")?.id)
    }

    @Test fun aPotToCheckIsNeverToldToWater() {
        assertEquals("Perlu dicek", statusWords(Attention.NeedsWater, check = "Cek aliran air dulu"))
        val line = statusSentence(Attention.NeedsWater, false, false, null, "Cek aliran air dulu")
        assertEquals("Tanah terbaca kering. Cek aliran air dulu.", line)
    }

    @Test fun focusGoesToThePotThatNeedsTheMostCare() {
        assertEquals("b", focus(Pot("a", Attention.Stale), Pot("b", Attention.NeedsWater), Pot("c", Attention.Learning))?.id)
        assertEquals("a", focus(Pot("a", Attention.Stale), Pot("c", Attention.Learning))?.id)
        assertEquals("c", focus(Pot("a", Attention.Fine), Pot("c", Attention.Learning))?.id)
    }

    @Test fun whenAllIsFineTheLastOpenedPotStaysInFocus() {
        assertEquals("b", focus(Pot("a", Attention.Fine), Pot("b", Attention.Fine), last = "b")?.id)
        assertEquals("a", focus(Pot("a", Attention.Fine), Pot("b", Attention.Fine), last = "gone")?.id)
        assertNull(focus())
    }

    @Test fun helloAddsTheFirstNameWhenThereIsOne() {
        assertEquals("Selamat pagi, Maliq", hello(7, "Maliq Athaya"))
        assertEquals("Selamat malam", hello(21, "  "))
    }

    private fun moisture(minute: Long, value: Double?, quality: String = "ok") =
        Reading(Sensor.Moisture, quality, value, java.time.Instant.parse("2026-12-05T00:00:00Z").plusSeconds(minute * 60))

    @Test fun dayTraceDrawsOnlyTrustedReadingsAndNeverFromAFewPoints() {
        assertNull(dayTrace(listOf(moisture(0, 50.0), moisture(30, 51.0), moisture(60, 52.0))))
        // A morning of practice data: a bar per reading, and it does not claim a full day.
        val morning = dayTrace((0L..5L).map { moisture(it * 30, 40.0 + it) } + moisture(200, 99.0, quality = "suspect"))!!
        assertEquals(listOf(40.0, 41.0, 42.0, 43.0, 44.0, 45.0), morning.values)
        assertEquals(false, morning.fullDay)
        // Two days every 30 minutes: only the last 24 hours, folded into 24 slices.
        val day = dayTrace((0L..96L).map { moisture(it * 30, it.toDouble()) })!!
        assertEquals(24, day.values.size)
        assertEquals(true, day.fullDay)
        assertEquals(java.time.Instant.parse("2026-12-06T00:00:00Z"), day.from)
        assertEquals(95.5, day.values.last()!!, 1e-9)
    }

    @Test fun greetingFollowsTheHour() {
        assertEquals("Selamat pagi", greeting(4))
        assertEquals("Selamat pagi", greeting(7))
        assertEquals("Selamat siang", greeting(12))
        assertEquals("Selamat sore", greeting(16))
        assertEquals("Selamat malam", greeting(21))
        assertEquals("Selamat malam", greeting(2))
    }

    @Test fun statusWordsArePlain() {
        assertEquals("Perlu air", statusWords(Attention.NeedsWater))
        assertEquals("Belum ada kabar", statusWords(Attention.Stale))
        assertEquals("Belajar", statusWords(Attention.Learning))
        assertEquals("Cukup lembap", statusWords(Attention.Fine))
        assertEquals("Terlalu basah", statusWords(Attention.Fine, wet = true))
    }

    @Test fun attentionReadsCareStateBeforeTheSensors() {
        assertEquals(Attention.NeedsWater, attentionOf(care = "below", word = null, ready = true))
        assertEquals(Attention.NeedsWater, attentionOf(care = null, word = Word("Kering", Tone.Dry), ready = true))
        assertEquals(Attention.Stale, attentionOf(care = "no_reading", word = null, ready = false))
        assertEquals(Attention.Stale, attentionOf(care = null, word = null, ready = false))
        assertEquals(Attention.Learning, attentionOf(care = "learning", word = null, ready = true))
        assertEquals(Attention.Fine, attentionOf(care = "ok", word = null, ready = true))
    }
}
