package id.smartagro.app

import org.junit.Assert.*
import org.junit.Test

class SinarCardTest {
    @Test fun sides() {
        assertFalse(cardBack(42f))
        assertTrue(cardBack(-160f))
        assertFalse(cardBack(360f))
    }

    @Test fun restsOnASideWithinOneTurn() {
        for (from in listOf(-180f, 0f, 540f)) for (dx in -400..400 step 7) for (speed in listOf(-4000f, 0f, 900f)) {
            val rest = cardRest(from, from + dx, speed)
            assertEquals(0f, rest % 180f, 0f)
            assertTrue(rest in from - 180f..from + 180f)
        }
        assertEquals(0f, cardRest(0f, 60f, 0f), 0f)
        assertEquals(180f, cardRest(0f, 40f, 600f), 0f)
    }
}

class ToolStageTest {
    @Test fun labelsNeverTouchAndStayInside() {
        val tall = listOf(40, 40, 58, 40, 40, 40, 58)
        val y = spread(listOf(5f, 60f, 62f, 64f, 200f, 395f, 398f), tall, 400)
        for (i in y.indices) {
            assertTrue(y[i] >= 0 && y[i] + tall[i] <= 401)
            if (i > 0) assertTrue(y[i] >= y[i - 1] + tall[i - 1] - 1)
        }
    }

    @Test fun onlyMeasuredPartsAreMarked() {
        assertTrue(toolParts(null, "2 menit lalu", false, null).none { it.warn })
        assertEquals(listOf("Pengirim kabar", "Baterai"), toolParts(3.2, "kemarin", true, "40%").filter { it.warn }.map { it.name })
    }
}
