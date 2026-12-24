package id.smartagro.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [WindowsAtomicFileShadow::class])
class SoilMonthTest {
    private val zone = ZoneId.of("Asia/Jakarta")
    private val month = YearMonth.of(2026, 12)
    private val midnight = Instant.parse("2026-11-30T17:00:00Z")
    private fun read(seconds: Long, value: Double) = Reading(Sensor.Moisture, "ok", value, midnight.plusSeconds(seconds))

    @Test fun onlyTrustedDistinctReadingsCountAcrossLocalMidnight() {
        val readings = listOf(
            read(-1, 99.0), read(0, 10.0), read(1, 80.0), read(2, 60.0), read(86399, 40.0),
            read(86400, 22.0), read(86400, 22.0), read(86401, 30.0),
            read(86402, 40.0).copy(synced = false), read(86403, 50.0).copy(quality = "error"),
            read(86404, 6.0).copy(sensor = Sensor.Ph), read(86405, 1.0).copy(value = null),
            read(259200, 70.0),
        )
        val days = soilMonth(readings, listOf(midnight.minusSeconds(1), midnight.plusSeconds(86400)), month, month.atDay(3), zone)
        assertEquals(listOf(
            SoilDaySummary(month.atDay(1), 50f, 10f, 80f, false),
            SoilDaySummary(month.atDay(2), null, 22f, 30f, true),
            SoilDaySummary(month.atDay(3), null, null, null, false),
        ), days)
        val three = listOf(read(1, 100.0), read(0, 15.0), read(2, 20.0))
        val full = soilMonth(three, emptyList(), month, month.atEndOfMonth().plusDays(1), zone)
        assertEquals(31, full.size)
        assertEquals(20f, full.first().level)
        assertTrue(soilMonth(readings, emptyList(), month, month.atDay(1).minusDays(1), zone).isEmpty())
    }

    @Test fun sentenceUsesOnlyMeasuredDaysAndIncludesBothLimits() {
        val ref = Reference(40.0, 70.0)
        val days = listOf(null, 40f, 70f, 50f, 55f, 66f, 44f, 71f).mapIndexed { i, level ->
            SoilDaySummary(month.atDay(i + 1), level, level, level, false)
        }
        assertNull(monthSentence(days, null))
        assertNull(monthSentence(days.take(3), ref))
        assertEquals("6 dari 7 hari cukup air.", monthSentence(days, ref))
    }

    @Test fun practiceMonthAndErrorsStaySeparateFromTheChart() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val model = AgroViewModel(app, BackendConfig("", ""))
        model.demo()
        val before = model.state
        val unit = before.units.first()
        val current = YearMonth.now()
        model.loadSoilMonth(unit.id, current)
        val loaded = model.state.soilMonth!!
        assertEquals(unit.id, loaded.unitId)
        assertEquals(current, loaded.month)
        assertFalse(loaded.loading)
        assertNull(loaded.error)
        assertTrue(loaded.days.isNotEmpty())
        assertSame(before.history, model.state.history)
        model.loadSoilMonth("invalid", current.minusMonths(1))
        assertNotNull(model.state.soilMonth?.error)
        assertEquals(before.message, model.state.message)
        assertSame(before.history, model.state.history)
        model.selectUnit(before.units[1])
        assertNull(model.state.soilMonth)
    }
}
