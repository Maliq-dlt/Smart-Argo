package id.smartagro.app

import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class SinarCoinTest {
    @Test fun sides() {
        assertFalse(coinBack(42f))
        assertTrue(coinBack(-160f))
        assertFalse(coinBack(360f))
    }

    @Test fun noOvershoot() {
        for (start in listOf(-268f, -84f, 38f, 115f, 313f)) {
            val end = coinFront(start)
            val settle = TargetBasedAnimation(Motion.element(), Float.VectorConverter, start, end)
            var last = start
            for (time in 0L..settle.durationNanos step 8_000_000L) {
                val next = settle.getValueFromNanos(time)
                assertTrue(next in minOf(last, end)..maxOf(last, end))
                last = next
            }
            assertEquals(end, settle.getValueFromNanos(settle.durationNanos), 0f)
        }
    }

    @Test fun nearestFront() {
        for (i in -720..720) {
            val a = i.toFloat()
            assertTrue(abs(coinFront(a) - a) <= 180f)
            assertEquals(0f, coinFront(a) % 360f, 0f)
            assertTrue(coinThickness(a) in 0f..0.1f)
        }
    }
}
