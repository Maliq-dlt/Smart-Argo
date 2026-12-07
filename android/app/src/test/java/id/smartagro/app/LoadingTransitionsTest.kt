package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LoadingTransitionsTest {
    @Test fun mascotPlayRotationCyclesAllFiveSetsWithoutImmediateRepeats() {
        MascotPlayRotation.resetForTest()
        val firstRound = List(5) { MascotPlayRotation.next() }
        assertEquals(5, firstRound.toSet().size)
        assertEquals(MascotPlaySet.entries.toSet(), firstRound.toSet())
        val secondRound = List(5) { MascotPlayRotation.next() }
        assertEquals(firstRound, secondRound)
        val combined = firstRound + secondRound
        for (i in 1 until combined.size) {
            assertNotEquals("adjacent login sets must differ", combined[i - 1], combined[i])
        }
    }
}
