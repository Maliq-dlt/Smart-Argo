package id.smartagro.app

import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.*
import org.junit.Test

class TanePopupTest {
    @Test fun listStaysAtItsButtonAndInsideSmallScreens() {
        val window = IntSize(320, 620)
        for (anchor in listOf(IntRect(16, 96, 130, 144), IntRect(240, 516, 292, 568))) {
            val space = menuSpace(anchor, window, 40, 44, 224)
            assertEquals(anchor.top > 400, space.above)
            val size = IntSize(284, minOf(space.height, 366))
            for (end in listOf(true, false)) for (direction in LayoutDirection.entries) {
                val origin = MenuPosition(space.above, end, 12).calculatePosition(anchor, window, direction, size)
                assertTrue(origin.x >= 12 && origin.x + size.width <= window.width - 12)
                assertTrue(origin.y >= 40 && origin.y + size.height <= window.height - 44)
                if (space.above) assertEquals(anchor.top, origin.y + size.height)
                else assertEquals(anchor.bottom, origin.y)
            }
        }
    }

    @Test fun openingDoesNotBounceOrRunPastTheMenuEdge() {
        val samples = (0..120).map { stretchAt(it / 120f) }
        assertEquals(0f, samples.first(), .0001f)
        assertEquals(1f, samples.last(), .0001f)
        assertTrue(samples.zipWithNext().all { (a, b) -> a <= b && b <= 1f })
    }

    @Test fun slowFramesCannotSkipOpeningAndEarlyDismissReversesImmediately() {
        val first = menuStep(0f, 750, true, 1f)
        assertEquals(34f / 500, first, .0001f)
        val closing = menuStep(first, 8, false, 1f)
        assertTrue(closing in 0f..first && closing < first)
        assertEquals(0f, menuStep(closing, 16, false, 1f), 0f)
        assertEquals(1f, menuStep(0f, 16, true, 0f), 0f)
        assertEquals(0f, menuStep(1f, 16, false, 0f), 0f)
        assertEquals(first / 2f, menuStep(0f, 34, true, 2f), .0001f)
    }

    @Test fun pooledWaterReturnsToMeasuredLevelWithoutInventingMissingValues() {
        for (value in listOf(null, Double.NaN, -1.0, 101.0)) assertNull(poolLevel(value, .5f))
        assertEquals(.31f, poolLevel(31.0, 0f)!!, .0001f)
        assertTrue(poolLevel(31.0, .5f)!! > .31f)
        assertEquals(.31f, poolLevel(31.0, 1f)!!, .0001f)
        assertEquals(1f, poolLevel(99.0, .5f)!!, .0001f)
    }
}
