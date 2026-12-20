package id.smartagro.app

import org.junit.Assert.*
import org.junit.Test

class DetailPullTest {
    @Test fun resistance() {
        var last = 0f
        for (i in 0..10000) {
            val y = detailPullResistance(i.toFloat())
            assertTrue(y in last..220f)
            last = y
        }
        assertEquals(1f, detailPullResistance(1f), .01f)
    }

    @Test fun release() {
        assertFalse(detailRelease(95f, 900f))
        assertTrue(detailRelease(96f, 0f))
        assertTrue(detailRelease(10f, 901f))
    }
}
