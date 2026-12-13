package id.smartagro.app

import java.time.Instant
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CareNotificationsTest {
    private val all = setOf("soil_dry", "battery_low", "device_silent", "soil_hot")
    private fun plant(unit: Any, state: String, name: String = "Cabai 1") =
        JSONObject().put("unit_id", unit).put("name", name).put("state", state)
    private fun overview(vararg plants: JSONObject, issues: List<JSONObject> = emptyList()) = JSONObject()
        .put("ok", true).put("plants", JSONArray(plants.toList()))
        .put("devices", JSONObject().put("total", 1).put("issues", JSONArray(issues)))

    @Test fun aLastingConditionIsAnnouncedOnce() {
        val dry = overview(plant("u1", "below"))
        val (first, seen) = noticesFor(emptySet(), dry, all)
        assertEquals(listOf("Cabai 1 perlu disiram"), first.map { it.title })
        val (second, _) = noticesFor(seen, dry, all)
        assertTrue("the same dry pot an hour later is not a new notification", second.isEmpty())
    }

    @Test fun aConditionThatClearedAndReturnedIsAnnouncedAgain() {
        val (_, dry) = noticesFor(emptySet(), overview(plant("u1", "below")), all)
        val (_, watered) = noticesFor(dry, overview(plant("u1", "ok")), all)
        assertTrue(watered.isEmpty())
        val (again, _) = noticesFor(watered, overview(plant("u1", "below")), all)
        assertEquals(1, again.size)
    }

    @Test fun kindsTheOwnerSwitchedOffStayQuiet() {
        val issues = listOf(
            JSONObject().put("unit_id", "u1").put("device_id", "d1").put("kind", "silent"),
            JSONObject().put("unit_id", "u1").put("device_id", "d1").put("kind", "battery_low"),
            JSONObject().put("unit_id", "u1").put("device_id", "d1").put("kind", "gap"),
        )
        val snapshot = overview(plant("u1", "below"), issues = issues)
        val (onlyBattery, _) = noticesFor(emptySet(), snapshot, setOf("battery_low"))
        assertEquals(listOf("Cabai 1: baterai perangkat lemah"), onlyBattery.map { it.title })
        val (everything, _) = noticesFor(emptySet(), snapshot, all)
        assertEquals("a Wi-Fi gap is shown in the app, not pushed", 3, everything.size)
    }

    @Test fun heatUsesOnlyFreshSoilSamplesAndRearmsAfterCooling() {
        val now = Instant.parse("2026-12-13T03:00:00Z")
        val hot = Reading(Sensor.Temperature, "ok", 35.0, now)
        val pot = Overview("u1", now, emptyList(), listOf(hot), null)
        val garden = overview(plant("u1", "ok"), plant("u2", "below"))
        fun check(sample: Overview?, seen: Set<String> = emptySet(), kinds: Set<String> = all) =
            noticesFor(seen, garden, kinds, sample?.let { listOf(it) }, now)
        val (first, keys) = check(pot)
        assertEquals(setOf("u1:hot", "u2:below"), first.map { it.key }.toSet())
        assertTrue(first.single { it.key == "u1:hot" }.title.contains("Cabai 1"))
        assertTrue(check(pot, keys).first.isEmpty())
        val outage = check(null, keys)
        assertEquals(keys, outage.second)
        assertTrue(check(pot, outage.second).first.isEmpty())
        val cool = check(pot.copy(readings = listOf(hot.copy(value = 34.9))), keys)
        assertEquals("u1:hot", check(pot, cool.second).first.single().key)
        assertEquals(setOf("u2:below"), check(pot, keys, setOf("soil_dry")).second)
        val bad = listOf(pot.copy(alerts = listOf("device_revoked")), pot.copy(at = now.minusSeconds(7200)),
            pot.copy(alerts = listOf("stale")), pot.copy(id = "unrelated")) +
            listOf(hot.copy(synced = false), hot.copy(quality = "error"), hot.copy(value = 61.0),
                hot.copy(value = Double.NaN), hot.copy(at = now.plusSeconds(900)),
                hot.copy(at = now.minusSeconds(7200)), hot.copy(sensor = Sensor.Moisture)).map { pot.copy(readings = listOf(it)) }
        bad.forEach { assertEquals(listOf("u2:below"), check(it).first.map { n -> n.key }) }
    }

    @Test fun aSlotWithoutAProbeIsIgnored() {
        val (notices, keys) = noticesFor(emptySet(), overview(plant(JSONObject.NULL, "no_device")), all)
        assertTrue(notices.isEmpty() && keys.isEmpty())
    }

    @Test fun soilHotFiresFromFreshUnitOverviewAndRespectsToggleAndDedupes() {
        val now = java.time.Instant.parse("2026-12-09T06:00:00Z")
        val hotUnit = Overview(
            id = "u1",
            at = now.minusSeconds(600),
            alerts = emptyList(),
            readings = listOf(Reading(Sensor.Temperature, "ok", 36.4, now.minusSeconds(600), synced = true)),
            state = null,
        )
        val snap = overview(plant("u1", "ok", "Cabai atap"))
        val (off, _) = noticesFor(emptySet(), snap, setOf("soil_dry"), listOf(hotUnit), now)
        assertTrue("soil_hot stays quiet when toggled off", off.isEmpty())

        val (first, seen) = noticesFor(emptySet(), snap, setOf("soil_hot"), listOf(hotUnit), now)
        assertEquals(listOf("Cabai atap: tanah terlalu panas"), first.map { it.title })
        assertTrue(first.single().body.contains("36,4 °C"))

        val (repeat, _) = noticesFor(seen, snap, setOf("soil_hot"), listOf(hotUnit), now)
        assertTrue("lasting hot episode must announce once", repeat.isEmpty())

        // Also dedupes cleanly if server issues already carries soil_hot for the same unit.
        val serverHot = overview(
            plant("u1", "ok", "Cabai atap"),
            issues = listOf(JSONObject().put("unit_id", "u1").put("device_id", "d1").put("kind", "soil_hot")),
        )
        val (deduped, _) = noticesFor(emptySet(), serverHot, setOf("soil_hot"), listOf(hotUnit), now)
        assertEquals(1, deduped.size)
    }
}
