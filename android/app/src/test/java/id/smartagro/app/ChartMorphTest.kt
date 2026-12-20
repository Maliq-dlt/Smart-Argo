package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartMorphTest {
    private fun marks(vararg values: Double) = Array(values.size + 1) { ChartMark(values.getOrNull(it) ?: Double.NaN) }

    @Test fun equalLength() {
        val chart = ChartMorph(marks(10.0, 30.0))
        chart.retarget(marks(20.0, 60.0), 1f)
        assertEquals(15.0, chart.mean(0, .5f), 0.0)
        assertEquals(45.0, chart.mean(1, .5f), 0.0)
    }

    @Test fun resample() {
        val chart = ChartMorph(marks(*DoubleArray(24) { it.toDouble() }))
        chart.retarget(marks(*DoubleArray(28)), 1f)
        for (i in 0..27) assertEquals(i * 23.0 / 27, chart.mean(i, 0f), .00001)
    }

    @Test fun missing() {
        val chart = ChartMorph(marks(Double.NaN, 70.0))
        chart.retarget(marks(25.0, Double.NaN), 1f)
        assertEquals(25.0, chart.mean(0, .25f), 0.0)
        assertEquals(70.0, chart.mean(1, .25f), 0.0)
        assertEquals(.25f, chart.alpha(0, .25f), 0f)
        assertEquals(.75f, chart.alpha(1, .25f), 0f)
    }

    @Test fun interruption() {
        val chart = ChartMorph(marks(10.0, Double.NaN))
        chart.retarget(marks(60.0, 20.0), 1f)
        val value = chart.mean(0, .43f)
        val alpha = chart.alpha(1, .43f)
        chart.retarget(marks(0.0, 30.0), .43f)
        assertEquals(value, chart.mean(0, 0f), 0.0)
        assertEquals(alpha, chart.alpha(1, 0f), 0f)
    }

    @Test fun skies() {
        assertEquals(PlotSky(Sky.Night.top, Sky.Night.bottom, 0f), plotSky(0))
        assertEquals(PlotSky(Sky.Day.top, Sky.Day.bottom, 1f), plotSky(720))
        for (m in 1..1440) {
            val a = plotSky(m - 1)
            val b = plotSky(m)
            for ((x, y) in listOf(a.top to b.top, a.bottom to b.bottom)) {
                assertTrue(kotlin.math.abs(x.red - y.red) <= 3.0001f / 255)
                assertTrue(kotlin.math.abs(x.green - y.green) <= 3.0001f / 255)
                assertTrue(kotlin.math.abs(x.blue - y.blue) <= 3.0001f / 255)
            }
        }
    }
}
