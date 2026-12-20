package id.smartagro.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PourPotTest {
    @Test fun snapsAndClamps() {
        assertEquals(50.0, snappedWater(-1f), 0.0)
        assertEquals(1000.0, snappedWater(2f), 0.0)
        assertEquals(1f, waterFraction(2000.0), 0f)
        assertEquals(200.0, snappedWater(.224f), 0.0)
        assertEquals(250.0, snappedWater(.225f), 0.0)
        for (ml in 50..1000 step 50) assertEquals(ml.toDouble(), snappedWater(waterFraction(ml.toDouble())), 0.0)
    }

    @Test fun field() {
        for (text in listOf("", "-", "0", "NaN", "Infinity", "-1", "100001", "1,2.3")) assertNull(waterAmount(text))
        assertEquals(250.5, waterAmount("250,5")!!, 0.0)
        assertEquals(100000.0, waterAmount("100000")!!, 0.0)
    }
}
