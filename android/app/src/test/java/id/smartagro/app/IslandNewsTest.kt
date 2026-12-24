package id.smartagro.app

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandNewsTest {
    private val now = Instant.parse("2026-12-13T02:00:00Z")
    private val pot = PlantUnit("a", "sensor", "Cabai", "cabai")
    private fun overview(id: String, heat: Double = 27.0, volts: Double = 3.9) = Overview(
        id, now, emptyList(), listOf(Reading(Sensor.Moisture, "ok", 52.0, now),
            Reading(Sensor.Temperature, "ok", heat, now)), null, Battery(volts, now))

    @Test fun hotAndPowerUseTheirOwnUnitsAndRespectPriorityAndPin() {
        val other = pot.copy(id = "b", name = "Bawang")
        val state = AppState(units = listOf(pot, other),
            overviews = listOf(overview("a", volts = 3.25), overview("b", heat = 35.0)))
        val all = islandItems(state, now)
        assertEquals(listOf(IslandKind.Hot, IslandKind.Power), all.map { it.kind })
        assertEquals("35°", all.first().value)
        assertEquals("3,2 V", all.last().value)
        // Rounded down: 3,39 V is under the 3,4 V limit and must never read "3,4 V".
        val almost = islandItems(state.copy(overviews = listOf(overview("a", volts = 3.39))), now).first()
        assertEquals("3,3 V", almost.value)
        assertFalse(all.first().spoken.contains("kelembapan"))
        assertEquals("a", islandItems(state.copy(islandUnitId = "a"), now).first().unit.id)
        assertEquals(1, islandItems(state.copy(units = listOf(other)), now).size)
    }

    @Test fun invalidOldOrRevokedDataNeverShowsHeatWaterOrVoltage() {
        val base = overview("a", 37.0, 3.2)
        fun current(ov: Overview) = islandNews(AppState(units = listOf(pot), overviews = listOf(ov)), now)!!
        val old = now.minusSeconds(7200)
        val stale = current(base.copy(at = old, readings = base.readings.map { it.copy(at = old) }))
        assertEquals(IslandKind.Stale, stale.kind)
        assertEquals("2 jam", stale.value)
        assertEquals("–", current(base.copy(alerts = listOf("device_revoked"))).value)
        val untrusted = base.copy(readings = base.readings.map { it.copy(synced = false) }, battery = Battery(3.1, old))
        assertEquals("–", current(untrusted).value)
        assertFalse(current(untrusted).announce)
        assertFalse(current(base.copy(readings = base.readings.map { it.copy(value = Double.NaN) }, battery = null)).announce)
    }

    @Test fun sameAlarmDoesNotReopenOnEveryPacketOrMinute() {
        fun alerts(temp: Double) = islandItems(AppState(units = listOf(pot),
            overviews = listOf(overview("a", temp))), now).filter { it.announce }.map { it.key }.toSet()
        val active = alerts(36.0)
        assertTrue(active.isNotEmpty())
        assertEquals(active, alerts(38.0))
        assertTrue(alerts(28.0).isEmpty())
    }

    @Test fun aWateringNoteIsConfirmedUntilTheNextReading() {
        val dry = Overview("a", now, emptyList(), listOf(Reading(Sensor.Moisture, "ok", 8.0, now)), null, null)
        // Practice data carries a curated reference for cabai, so 8 % reads as dry.
        val base = AppState(units = listOf(pot), overviews = listOf(dry), demo = true)
        assertEquals(IslandKind.Water, islandNews(base, now)!!.kind)
        assertEquals("Waktunya siram", islandNews(base, now)!!.headline)
        val noted = islandNews(base.copy(pendingCare = PendingCare("a", "watering", now.plusSeconds(60), 250.0)), now)!!
        assertEquals(IslandKind.Saved, noted.kind)
        assertEquals("✓", noted.value)
        assertFalse(noted.announce)
        // A still-dry reading only counts once the water has had 30 minutes to reach the probe.
        fun logged(secondsAgo: Long): AppState {
            val at = now.minusSeconds(secondsAgo)
            return base.copy(careJournal = listOf(CareEntry("n", "a", "watering", at, at, 250.0, "")))
        }
        assertEquals(IslandKind.Saved, islandNews(logged(600), now)!!.kind)
        assertEquals(IslandKind.Saved, islandNews(logged(1799), now)!!.kind)
        assertEquals(setOf("a" to IslandKind.Water), wateringHeld(logged(1799), now))
        assertEquals(IslandKind.Water, islandNews(logged(1800), now)!!.kind)
        assertTrue(wateringHeld(logged(1800), now).isEmpty())
    }

    @Test fun aPotBehindTheFrontOneStillHoldsItsWaterWhileTheNoteWaits() {
        // The island lists only the front pot and the alerts, so the held set is read from every pot.
        val dry = Overview("a", now, emptyList(), listOf(Reading(Sensor.Moisture, "ok", 8.0, now)), null, null)
        val state = AppState(units = listOf(pot, pot.copy(id = "b", name = "Bawang")),
            overviews = listOf(dry, overview("b", heat = 36.0)), demo = true,
            pendingCare = PendingCare("a", "watering", now.plusSeconds(60), 250.0))
        assertFalse(islandItems(state, now).any { it.unit.id == "a" })
        assertEquals(setOf("a" to IslandKind.Water), wateringHeld(state, now))
        assertEquals(emptySet<Pair<String, IslandKind>>(), wateringHeld(state.copy(pendingCare = null), now))
    }
}
