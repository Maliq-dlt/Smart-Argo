package id.smartagro.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Section 11: who counts as a new account, what Nagi says on the sign-up form, and what the introduction's soil asks for. */
class IntroductionTest {
    private fun session(created: String?, lastIn: String?) = Session.parse(JSONObject().put("access_token", "a").put("refresh_token", "r")
        .put("expires_in", 3600).put("user", JSONObject().put("email", "grower@example.test").apply {
            created?.let { put("created_at", it) }; lastIn?.let { put("last_sign_in_at", it) }
        }))

    @Test fun anAccountAuthJustCreatedIsNewAndAnOlderOneIsNot() {
        // Google's first sign-in: Auth stamps both within a moment, in either offset spelling.
        assertTrue(session("2026-12-06T05:14:03.123456Z", "2026-12-06T05:14:03.987654Z").isNew)
        assertTrue(session("2026-12-06T05:14:03+00:00", "2026-12-06T05:15:40+00:00").isNew)
        // An account made last month signing in today, and a user object without the stamps, go straight to Hari ini.
        assertFalse(session("2026-11-02T08:00:00Z", "2026-12-06T05:14:03Z").isNew)
        assertFalse(session(null, "2026-12-06T05:14:03Z").isNew)
        assertFalse(session("bukan tanggal", "2026-12-06T05:14:03Z").isNew)
    }

    @Test fun nagisFaceAndWordsOnTheFormAgree() {
        fun guide(field: SignupField, shown: Boolean = false, error: Boolean = false, short: Boolean = false, mismatch: Boolean = false, ready: Boolean = false) =
            signupGuide(field, shown, error, short, mismatch, ready)
        // The caping comes down for a password whatever else is going on, and lifts to peek while it is shown.
        assertEquals(Face.Hidden, guide(SignupField.Password, error = true, short = true).first)
        assertEquals(Face.Peek, guide(SignupField.Confirm, shown = true).first)
        assertEquals(Face.Worried, guide(SignupField.None, error = true, ready = true).first)
        assertEquals(Face.Worried, guide(SignupField.Email, short = true).first)
        assertTrue(guide(SignupField.None, mismatch = true).second.contains("belum sama"))
        assertEquals(Face.Happy, guide(SignupField.None, ready = true).first)
        assertTrue(guide(SignupField.Name).second.contains("menyapa"))
        assertTrue(guide(SignupField.Email).second.contains("memulihkan akun"))
        assertTrue(guide(SignupField.None).second.startsWith("Halo, aku Nagi"))
        // A worried face never comes with cheerful words, nor a happy face with a warning.
        SignupField.entries.forEach { field ->
            listOf(true, false).forEach { flag ->
                val (face, said) = guide(field, error = flag, ready = !flag)
                if (face == Face.Happy) assertFalse(said.contains("belum"))
                if (face == Face.Worried) assertFalse(said.contains("lengkap"))
            }
        }
    }

    @Test fun nagiCallsTheOwnerByFirstName() {
        assertEquals("Maliq", firstName("  Maliq Athaya "))
        assertNull(firstName("  "))
    }

    @Test fun theSoilAsksForWaterOnlyWhenDry() {
        assertEquals(listOf(-1, 0, 1), listOf(.1f, .5f, .9f).map(::soilAsks))
        assertEquals(3, listOf(-1, 0, 1).map(::introWords).toSet().size)
    }
}
