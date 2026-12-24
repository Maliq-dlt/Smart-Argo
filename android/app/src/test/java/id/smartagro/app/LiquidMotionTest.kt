package id.smartagro.app

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Maliq (12 Des): springs are welcome if they settle smoothly; a fast, stiff bounce is not. The glass spring may pass
 * its place once by a hair, never wobble, and be still within half a second.
 */
class LiquidMotionTest {
    @Test fun liquidSpringPassesOnceSoftlyAndSettlesInHalfASecond() {
        val spec = Motion.liquid<Float>().vectorize(Float.VectorConverter)
        val from = AnimationVector1D(0f); val to = AnimationVector1D(1f); val v0 = AnimationVector1D(0f)
        val samples = (0..1000).map { ms -> spec.getValueFromNanos(ms * 1_000_000L, from, to, v0).value }
        val peak = samples.max()
        val peakAt = samples.indexOf(peak)
        assertTrue("passes its place by at most 3 %, as the source's own spring does (was ${(peak - 1) * 100} %)", peak <= 1.03f)
        assertTrue("no fast bounce: the peak comes after 200 ms (was $peakAt ms)", peakAt >= 200)
        // After the one soft pass it never dips back below its place by more than a hair: no wobble.
        assertTrue("no second swing", samples.drop(peakAt).min() >= .997f)
        assertTrue("still by 500 ms", samples.drop(500).all { kotlin.math.abs(it - 1f) < .01f })
    }
}
