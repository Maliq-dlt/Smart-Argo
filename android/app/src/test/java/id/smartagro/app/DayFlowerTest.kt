package id.smartagro.app

import org.junit.Assert.*
import org.junit.Test

class DayFlowerTest {
    @Test fun clock() {
        for (n in listOf(7, 24)) for (i in 0 until n)
            assertEquals(i, flowerIndex(flowerAngle(i, n) - 360f, n))
        assertEquals(0, flowerIndex(89f, 24))
        assertEquals(6, flowerIndex(180f, 24))
        assertEquals(12, flowerIndex(-90f, 24))
        assertEquals(18, flowerIndex(0f, 24))
    }

    @Test fun missingHours() {
        val means = flowerHours(listOf(23 to 20.0, 0 to 50.0, 23 to 40.0))
        assertEquals(30.0, means[23], 0.0)
        assertEquals(50.0, means[0], 0.0)
        assertEquals(22, means.count { it.isNaN() })
    }

    @Test fun grouping() {
        val groups = (0..23).groupBy { flowerGroup(it) % 7 }
        assertEquals(7, groups.size)
        assertTrue(groups.values.all { it.size in 3..4 })
        assertEquals(listOf(0, 1, 23), groups[0])
    }

    @Test fun empty() { assertTrue(flowerHours(emptyList()).all { it.isNaN() }) }

    @Test fun theFlowerSpeaksInHours() {
        val h = 3_600_000L
        assertEquals("Tanah pas sekitar 6 dari 24 jam.", fitSentence(Sensor.Moisture, ZoneSplit(18 * h, 6 * h, 0), false))
        assertEquals("Suhu selalu pas.", fitSentence(Sensor.Temperature, ZoneSplit(0, 24 * h, 0), false))
        assertEquals("pH belum pas.", fitSentence(Sensor.Ph, ZoneSplit(3 * h, 0, 0), false))
        assertEquals("Tanah pas kurang dari 1 jam.", fitSentence(Sensor.Moisture, ZoneSplit(20 * h, h / 4, 0), false))
        assertEquals("Tanah pas sekitar 2 dari 7 hari.", fitSentence(Sensor.Moisture, ZoneSplit(120 * h, 48 * h, 0), true))
        // A pause in sending is left out, never counted as bad time.
        assertEquals("Tanah pas sekitar 5 dari 10 jam.", fitSentence(Sensor.Moisture, ZoneSplit(5 * h, 5 * h, 0), false))
    }
}
