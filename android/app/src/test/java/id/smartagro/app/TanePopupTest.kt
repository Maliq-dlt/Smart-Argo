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

    @Test fun pooledWaterReturnsToMeasuredLevelWithoutInventingMissingValues() {
        for (value in listOf(null, Double.NaN, -1.0, 101.0)) assertNull(poolLevel(value, .5f))
        assertEquals(.31f, poolLevel(31.0, 0f)!!, .0001f)
        assertTrue(poolLevel(31.0, .5f)!! > .31f)
        assertEquals(.31f, poolLevel(31.0, 1f)!!, .0001f)
        assertEquals(1f, poolLevel(99.0, .5f)!!, .0001f)
    }
}
