package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SinarLightTest {
    @Test fun positionsFiniteAndInsideRadius() {
        val seeds = sinarSeeds()
        assertEquals(450, seeds.size)
        for (i in seeds.indices step 3) {
            val x = seeds[i]
            val y = seeds[i + 1]
            assertTrue(x.isFinite() && y.isFinite() && x * x + y * y <= 1.000001f)
        }
    }

    @Test fun symmetricMonotoneAndClamped() {
        for (i in 0..360) {
            val tilt = i * .1f
            val offset = sinarLightResponse(tilt)
            assertTrue(offset in 0f..1f)
            assertEquals(-offset, sinarLightResponse(-tilt), 0f)
            assertTrue(offset <= sinarLightResponse(tilt + .1f))
        }
        assertEquals(1f, sinarLightResponse(18f), 0f)
    }

    @Test fun deadZone() {
        assertEquals(0f, sinarLightResponse(.49f), 0f)
        assertEquals(.5f, sinarLightResponse(9.49f, .5f), 0f)
        assertTrue(sinarLightResponse(9.51f, .5f) > .5f)
    }
}
