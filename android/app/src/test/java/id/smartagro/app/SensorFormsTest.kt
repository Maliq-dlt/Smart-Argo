package id.smartagro.app

import org.junit.Assert.*
import org.junit.Test

class SensorFormsTest {
    @Test fun soilBoundaryIsLegible() {
        for (p in listOf(LightPalette, DarkPalette)) {
            val ratio = contrast(p.water, drySoil(p))
            assertTrue("water line/dry soil $ratio", ratio >= 3.0)
        }
    }

    @Test fun onlyIntervalsInsideSegmentsCount() {
        val segments = listOf(listOf(0L to 6.2, 50L to 7.0), listOf(1000L to 5.0, 1020L to 6.2))
        val shares = phDurations(segments, { it.first }, { it.second })
        assertEquals(1.0, shares.sum(), 1e-9)
        assertEquals(5.0 / 7, shares[11], 1e-9)
        assertEquals(2.0 / 7, shares[5], 1e-9)
        assertEquals(0.0, shares[15], 1e-9)
        assertEquals(0.0, phDurations(listOf(listOf(1L)), { it }, { 6.2 }).sum(), 1e-9)
    }

    @Test fun gapsBreakEvenInsideASlot() {
        val links = slotLinks(listOf(listOf(0, 1, 2), listOf(2, 3), listOf(4, 6, 7)), 8) { it }
        assertArrayEquals(booleanArrayOf(true, false, true, false, false, false, true, false), links)
    }

    @Test fun monotoneCubicStaysInsideBothEndpoints() {
        for (a in -4..4) for (b in -4..4) for (c in -4..4) {
            val m = tangent(a.toFloat(), b.toFloat())
            val n = tangent(b.toFloat(), c.toFloat())
            for (i in 0..100) {
                val t = i / 100.0
                val u = 1 - t
                val v = u * u * t * m + u * t * t * (3 * b - n) + t * t * t * b
                assertTrue(v >= minOf(0, b) - 1e-6 && v <= maxOf(0, b) + 1e-6)
            }
        }
    }
}
