package id.smartagro.app

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
    private fun check(name: String, ratio: Double, floor: Double) =
        assertTrue("$name kontras ${"%.2f".format(ratio)} < $floor", ratio >= floor)

    @Test fun mainPairsReadInBothAppearances() {
        for (p in listOf(LightPalette, DarkPalette)) {
            val tag = if (p.dark) "gelap" else "terang"
            check("$tag ink/cell", contrast(p.ink, p.cell), 7.0)
            check("$tag secondary/cell", contrast(p.secondary, p.cell), 4.5)
            check("$tag secondary/canvas", contrast(p.secondary, p.canvas), 4.5)
            check("$tag tint/cell", contrast(p.tint, p.cell), 4.5)
            check("$tag onTint/tint", contrast(p.onTint, p.tint), 4.5)
            check("$tag warn/cell", contrast(p.warn, p.cell), 4.5)
        }
    }

    @Test fun darkIsOliveNotGreen() {
        assertEquals(Color(0xFF111210), DarkPalette.canvas)
        assertEquals(Color(0xFF1A1B19), DarkPalette.cell)
        assertEquals(Color(0xFFB4C4A4), DarkPalette.tint)
        assertEquals(Color(0xFFE3E8D8), LightPalette.soft)
    }

    @Test fun contrastMatchesWcagExtremes() {
        assertEquals(21.0, contrast(Color.Black, Color.White), .01)
        assertEquals(1.0, contrast(Color.White, Color.White), .001)
    }
}
