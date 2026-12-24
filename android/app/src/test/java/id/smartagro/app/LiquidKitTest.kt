package id.smartagro.app

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidKitTest {
    private fun rest(limit: Int = 400, step: (Float) -> Boolean): Int { var n = 0; while (step(1f / 60) && n < limit) n++; assertTrue("never rests", n < limit); return n }
    private val slots = List(3) { LensSlot(50f + 100 * it, 100f) }

    @Test fun lensSlidesClearsAndLandsAsAPill() {
        val lens = SlidingLens()
        lens.layout(slots, 0); rest { lens.step(it) }
        assertEquals(0f, lens.clear, .01f)
        lens.select(2)
        var clear = 0f
        rest { lens.step(it).also { clear = maxOf(clear, lens.clear) } }
        assertTrue("clear $clear", clear > .5f)
        assertEquals(250f, lens.x.x, .6f)
        assertEquals(0f, lens.clear, .01f)
    }

    @Test fun lensDragChoosesWhereItEnds() {
        val lens = SlidingLens()
        lens.layout(slots, 0); rest { lens.step(it) }
        lens.press(50f)
        for (x in 50..255 step 5) { lens.drag(x.toFloat()); lens.step(1f / 60) }
        assertEquals(2, lens.release(true))
    }

    @Test fun barLiftsUnderAPressFollowsAndRests() {
        val bar = TabBarMotion()
        bar.layout(300f, 62f, slots, 0); rest { bar.step(it) }
        bar.press(Offset(50f, 31f))
        repeat(20) { bar.step(1f / 60) }
        assertTrue("up ${bar.up}", bar.up > .8f)
        for (x in 50..250 step 8) { bar.move(Offset(x.toFloat(), 31f)); bar.step(1f / 60) }
        bar.release(true)
        assertEquals(2, bar.index)
        rest { bar.step(it) }
        assertEquals(0f, bar.up, .01f)
        assertEquals(250f, bar.lensX, .6f)
        assertEquals(1f, bar.barSx, .002f)
    }

    @Test fun switchSwellsWhileItCrosses() {
        val motion = SwitchMotion(false)
        var clear = 0f
        rest { motion.step(true, it).also { clear = maxOf(clear, motion.clear) } }
        assertTrue("clear $clear", clear > .5f)
        assertEquals(1f, motion.x, .01f)
        assertEquals(0f, motion.clear, .01f)
    }

    @Test fun slideConfirmsOnceAndGoesHomeAfterAFailure() {
        var arrived = 0
        val slide = SlideMotion().apply { width = 300f; onArrive = { arrived++ } }
        slide.drag(200f); repeat(10) { slide.step(1f / 60, false, false) }; slide.release()
        rest { slide.step(it, false, false) }
        assertEquals(0, arrived); assertEquals(0f, slide.x.x, .6f)
        slide.drag(300f)
        rest { slide.step(it, false, true) }
        assertEquals(1, arrived); assertEquals(1f, slide.drawn, .02f); assertEquals(1f, slide.spin.x, .02f)
        slide.reopen()
        rest { slide.step(it, false, false) }
        assertEquals(1, arrived); assertTrue(!slide.locked); assertEquals(0f, slide.x.x, .6f); assertEquals(0f, slide.drawn, .02f)
    }

    @Test fun theDropletLeavesOnceAndComesBackWhole() {
        val m = DropMotion()
        val out = (1..180).map { m.step(1f, 1f / 60); m.apart }
        assertEquals(1f, out.last(), .001f)
        assertTrue(out.max() in 1f..1.06f)
        assertTrue("still leaving at a third of a second", out[19] < .7f)
        assertEquals("no bridge once it is apart", 0f, m.bridge(58f), .01f)
        repeat(90) { m.step(0f, 1f / 60) }
        assertEquals(0f, m.apart, 0f)
    }

    @Test fun aBridgeJoinsTheTwoAndThenBreaks() {
        assertEquals("far from the other, a shape stays itself", -3f, melt(-3f, 40f, 10f), .0001f)
        assertEquals("where both end, the bridge reaches a quarter of its softness out", -2.5f, melt(0f, 0f, 10f), .0001f)
    }
}
