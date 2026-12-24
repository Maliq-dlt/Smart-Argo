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

    @Test fun wordsReadOnEveryPotColour() {
        for (ground in listOf(Ground.Terakota, Ground.Seladon, Ground.Biru, Ground.Gandum, Ground.Mawar).flatMap { listOf(it, it.reading) }) for (base in listOf(LightPalette, DarkPalette)) {
            val p = base.on(ground)
            for (end in if (p.dark) listOf(ground.darkTop, ground.darkBottom) else listOf(ground.top, ground.bottom)) {
                check("ink/latar", contrast(p.ink, end), 7.0)
                check("secondary/latar", contrast(p.secondary, end), 4.5)
            }
        }
    }

    /** Green belongs to leaves: no action, selection or status colour leans that way. */
    @Test fun inkIsWarmNotGreen() {
        for (p in listOf(LightPalette, DarkPalette)) for (c in listOf(p.ink, p.secondary, p.tertiary, p.tint, p.soft, p.onSoft, p.okInk, p.cell, p.canvas))
            assertTrue(c.red >= c.green && c.green >= c.blue)
    }

    @Test fun contrastMatchesWcagExtremes() {
        assertEquals(21.0, contrast(Color.Black, Color.White), .01)
        assertEquals(1.0, contrast(Color.White, Color.White), .001)
    }
}
