package id.smartagro.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShareCareTest {
    private val good = ShareDraft("Cabai rawit", "Teras", "Tanah", "Berbunga", "28, 30, 31", "58 60 62", "5,5", "7", method = "Sensor", evidence = "Catatan")

    @Test fun onlyNumbersTheServerAcceptsAreSent() {
        assertNull(good.missing())
        val sent = good.numbers()
        assertEquals(setOf("pot_id", "crop", "media", "phase", "validated", "ph_validated", "needs_water", "drained", "next_visit_h", "hot_c", "ph_range"), sent.keys().asSequence().toSet())
        assertEquals(5.5, sent.getJSONArray("ph_range").getDouble(0), 0.0)
        assertFalse(sent.getBoolean("validated"))
        assertNotNull(good.copy(dry = "28, 30").missing())
        assertNotNull(good.copy(dry = "28, dua, 31").missing())
        assertNotNull(good.copy(wet = "33, 34, 35").missing())
        assertNotNull(good.copy(phLow = "7,5").missing())
        assertNotNull(good.copy(hot = "80").missing())
    }

    @Test fun aSentOneOpensAgainAsItWasWrittenAndOthersStayAway() {
        fun entry(id: String, author: String) = """{"id":"$id","profile_id":"p","author_account_id":"$author","source_method_license":"Sensor","evidence_ref":"Catatan",
            "proposed_parameters":${good.numbers()},"status":"needs_revision","revision_count":2,"latest_review":{"decision_reason":"Tambah angka"}}"""
        val shares = parseCareShares(JSONObject("""{"ok":true,"roles":["owner","contributor"],
            "profiles":[{"id":"p","species_variety":"Cabai rawit","context_scope":"Teras"}],"contributions":[${entry("a", "me")},${entry("b", "other")}]}"""), "me")
        assertTrue(shares.mayShare)
        assertEquals(listOf("a"), shares.mine.map { it.id })
        assertEquals("Tambah angka", shares.mine.single().note)
        assertEquals(good.copy(wet = "58, 60, 62", hot = "34", hours = "12"), ShareDraft.of(shares.mine.single()))
    }
}
