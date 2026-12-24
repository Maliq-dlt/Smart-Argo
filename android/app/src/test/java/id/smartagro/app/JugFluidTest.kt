package id.smartagro.app

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class JugFluidTest {
    private fun JugFluid.run(seconds: Float, each: () -> Unit = {}) = repeat((seconds * 60).toInt()) { advance(1f / 60, .46f) {}; each() }

    @Test fun everyDropAddsItsDayAndTheWaterComesToRest() {
        val f = JugFluid()
        val days = ArrayList<Int>()
        repeat(3) { f.drops += JugFluid.Drop(-.2f + .2f * it, .09f, .2f * it, .1f, it) }
        var most = 0f
        repeat(60 * 12) { f.advance(1f / 60, .46f) { d -> days += d.day }; most = maxOf(most, abs(f.height(0f, 0f)), abs(f.height(.9f, 0f))) }
        assertEquals(listOf(0, 1, 2), days)
        assertEquals(.3f, f.level, .002f)
        assertTrue("ripple $most", most in .02f..0.35f)
        assertTrue("calm ${f.calm}", f.calm > 1f)
        assertTrue(abs(f.height(.5f, .2f)) < .004f)
    }

    @Test fun leaningPilesWaterUpOnTheLowSideAndKeepsItsAmount() {
        val f = JugFluid()
        f.fill(.4f); f.lean = .16f
        f.run(12f)
        // The right side of the phone is up, so the water stands higher on the left.
        assertEquals(.16f * .8f, f.height(-.8f, 0f), .03f)
        assertEquals(-.16f * .8f, f.height(.8f, 0f), .03f)
        assertEquals(0f, f.height(0f, 0f), .01f)
    }

    @Test fun hardStirringStaysBounded() {
        val f = JugFluid()
        f.fill(.5f)
        f.run(4f) { f.stir(.3f, .4f) }
        assertTrue(f.height(.3f, .3f).isFinite() && abs(f.height(.3f, .3f)) <= .4f)
        f.run(14f)
        assertTrue(abs(f.height(.3f, .3f)) < .01f)
    }

    @Test fun leavesLeanWithTheWindAndFallAsleep() {
        val b = Breeze()
        b.gust()
        var most = 0f
        repeat(60 * 3) { b.advance(1f / 60, 0f); most = maxOf(most, abs(b.lean)) }
        assertTrue("$most", most in .008f..0.05f)
        repeat(60 * 6) { b.advance(1f / 60, 0f) }
        assertTrue(b.asleep)
    }
}
