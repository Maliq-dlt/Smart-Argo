package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MascotAndStageTest {
    private fun facts(moisture: Double? = 30.0, temperature: Double? = 35.0, ph: Double? = 6.2, species: Int = 1, day: Int? = 40,
                      share: Float? = .62f): PotFacts {
        val ref = referenceFor(species)
        val phases = SpeciesCatalog.all.first { it.speciesId == species }.phases
        return PotFacts("Pot balkon", "Cabai", species, day, day?.let { phaseAt(phases, it) }, moisture, moistureWord(moisture, ref).takeIf { moisture != null },
            temperature, temperature != null && ref != null && temperature >= ref.hotC, ph, phWord(ph, ref), share, "24 jam")
    }

    @Test fun aTapSaysThePotNowInOneSentence() {
        assertTrue(summaryLine(facts(moisture = 30.0)).contains("Siram hari ini"))
        assertTrue(summaryLine(facts(moisture = 60.0)).startsWith("Pot balkon aman"))
        assertTrue(summaryLine(facts(moisture = null, temperature = null, ph = null)).contains("belum dapat kabar"))
    }

    @Test fun nagisFaceAgreesWithWhatHeSays() {
        assertEquals(Face.Worried, moodFace(facts(moisture = 30.0)))
        assertEquals(Face.Neutral, moodFace(facts(moisture = 60.0, temperature = 27.0)))
        assertEquals(Face.Worried, moodFace(facts(moisture = 60.0, temperature = 35.0)))   // hot soil
        assertEquals(Face.Sad, moodFace(facts(moisture = null, temperature = null, ph = null)))
        assertEquals(Face.Sad, moodFace(null))
    }

    @Test fun nagiAndRitsuTakeTurnsAndBothEndWithHowToAsk() {
        val nagi = mascotLines(Speaker.Nagi, facts(moisture = 60.0))
        assertEquals(3, nagi.size)
        assertTrue(nagi[1].contains("berbunga"))
        val ritsu = mascotLines(Speaker.Ritsu, facts())
        assertTrue(ritsu.first().contains("62%"))
        assertTrue(ritsu.last().contains("dua kali"))
        assertEquals(1, mascotLines(Speaker.Nagi, null).size)
    }

    @Test fun answersComeFromThePotsOwnNumbers() {
        assertTrue(answer("Suhu aman?", facts()).contains("teduh"))
        assertTrue(answer("pH tanahnya?", facts()).startsWith("pH tanah 6"))
        assertTrue(answer("Kapan panen?", facts(day = 10)).contains("hari lagi"))
        assertTrue(answer("kapan panen", facts(species = 2, day = 60)).contains("menguning"))
        assertTrue(answer("Kenapa daun layu?", facts(moisture = 30.0, temperature = 35.0)).contains("tanah 30% dan suhu"))
        assertTrue(answer("pupuk apa?", facts()).contains("Pemupukan belum tercatat"))
    }

    @Test fun eachStageHasItsRenderAndThePlantGrows() {
        assertEquals(PlantRender.CabaiAwal, renderFor(1, 0))
        assertEquals(PlantRender.CabaiVegetatif, renderFor(1, 14))
        assertEquals(PlantRender.CabaiBerbunga, renderFor(1, 31))
        assertEquals(PlantRender.CabaiBerbuah, renderFor(1, 80))
        assertEquals(PlantRender.BawangAwal, renderFor(2, 5))
        assertEquals(PlantRender.BawangVegetatif, renderFor(2, 10))
        assertEquals(PlantRender.BawangUmbi, renderFor(2, 26))
        assertEquals(PlantRender.BawangMatang, renderFor(2, 51))
        assertEquals(PlantRender.CabaiBerbunga, renderFor(1, null)) // no planting date: the practice day 35
        assertNull(renderFor(999, 10))
        // Young is small, grown is big (the drooping ripe shallot is the one that shrinks back).
        val cabai = listOf(PlantRender.CabaiAwal, PlantRender.CabaiVegetatif, PlantRender.CabaiBerbunga, PlantRender.CabaiBerbuah)
        assertEquals(cabai.sortedBy { it.reach }, cabai)
        assertTrue(PlantRender.BawangAwal.reach < PlantRender.BawangVegetatif.reach)
        assertTrue(PlantRender.entries.all { it.reach in .1f..PlantRender.FULL_REACH + 1e-6f })
    }

    @Test fun practicePotsAreNotTenCopiesOfOnePlant() {
        val stages = (0 until 10).map { renderFor(1, practiceDay("case-$it")) }.toSet()
        assertTrue("only $stages", stages.size >= 3)
        assertEquals(practiceDay("case-3"), practiceDay("case-3"))
        // Section 15: practice pot names are real pot labels, not scenario descriptions.
        val names = (0 until 10).map { practicePotName(it, if (it == 7) "Bawang merah" else "Cabai") }
        assertEquals(10, names.distinct().size)
        assertTrue(names.none { "mengering" in it || "terkonfirmasi" in it || "menetap" in it })
    }

    @Test fun thePlantComesToRestWithoutSwingingPastIt() {
        val sway = Sway()
        var t = 0.0
        fun run(seconds: Double, check: (Float) -> Unit = {}): Boolean {
            var moving = true
            repeat((seconds * 60).toInt()) { moving = sway.step(1 / 60f, t); t += 1 / 60.0; check(sway.bend) }
            return moving
        }
        sway.hold(.2f)                                   // held past the limit: kept to the limit
        run(2.0) { assertTrue(it <= Sway.MAX + 1e-6f) }
        assertEquals(Sway.MAX, sway.bend, 1e-3f)
        sway.release()
        assertFalse(run(3.0) { assertTrue("passed its rest: $it", it >= -1e-6f) })
        sway.nudge(1f)
        assertFalse(run(3.0) { assertTrue("a nudge swung back: $it", it >= -1e-6f) })
        sway.gust(.01f)
        assertFalse(run(Sway.GUST_SECONDS + 2.0) { assertTrue(it in -1e-6f..(.01f + 1e-6f)) })
    }

    @Test fun theLaunchMarkIsNagisOwnCapingAndHisFlightLandsOnHisSeat() {
        // 12b: the mark is Nagi cut under his eyes, where he is cut when he peeks on Welcome, so landing on him is one shape.
        assertEquals(NAGI_PEEK, markOnNagi.bottom, .01f)
        val mark = androidx.compose.ui.geometry.Rect(40f, 80f, 40f + 88f, 80f + 88f / MARK_RATIO)
        val nagi = nagiAround(mark)
        assertEquals(NAGI_RATIO, nagi.width / nagi.height, .001f)
        val back = markIn(nagi)
        listOf(back.left - mark.left, back.top - mark.top, back.right - mark.right, back.bottom - mark.bottom).forEach { assertEquals(0f, it, .01f) }
        // He leaves exactly from one seat and lands exactly on the other, eased in size, and his arc never climbs past the
        // ceiling under the status bar, however high the hop asked for.
        val from = androidx.compose.ui.geometry.Rect(100f, 300f, 400f, 578f)
        val to = androidx.compose.ui.geometry.Rect(800f, 1900f, 1005f, 2090f)
        fun same(a: androidx.compose.ui.geometry.Rect, b: androidx.compose.ui.geometry.Rect) =
            listOf(a.left - b.left, a.top - b.top, a.right - b.right, a.bottom - b.bottom).forEach { assertEquals(0f, it, .01f) }
        same(from, flightFrame(from, to, 0f, 100f, 150f))
        same(to, flightFrame(from, to, 1f, 100f, 150f))
        (0..60).map { flightFrame(from, to, it / 60f, 5_000f, 150f) }.forEach { assertTrue("${it.center.y} above the ceiling", it.center.y >= 150f - .01f) }
        val mid = flightFrame(from, to, .5f, 100f, 150f)
        assertTrue("his size is between the seats' at mid-flight", mid.width in to.width..from.width)
        // A hop to the next seat is quick, a flight across a tall screen slower, both within 0.62–0.98 s.
        assertEquals(620, flightMs(from, from, 3f))
        assertEquals(980, flightMs(from, to, .5f))
        assertTrue(flightMs(from, to, 2.75f) in 621..979)
    }
}
