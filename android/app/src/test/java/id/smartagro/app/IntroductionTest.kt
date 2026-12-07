package id.smartagro.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Section 11: who counts as a new account, what Nagi says on the sign-up form, and where the introduction's camera looks. */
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

    @Test fun theReadyLineGreetsByFirstName() {
        assertEquals("Siap, Maliq!", IntroStep.Ready.headline("  Maliq Athaya "))
        assertEquals("Siap!", IntroStep.Ready.headline(""))
        assertEquals("Aku panggil siapa?", IntroStep.Name.headline("Maliq"))
    }

    @Test fun theCameraKeepsTheWorldCoveredAndTheSpeakerInSight() {
        // Stages from a tall phone to a short one with the keyboard up and large text, at two densities.
        listOf(Triple(412f, 430f, 2.625f), Triple(360f, 300f, 3f), Triple(320f, 220f, 2f), Triple(600f, 520f, 2f)).forEach { (wDp, hDp, d) ->
            val w = wDp * d
            val h = hDp * d
            val cast = castOn(w, h, d)
            assertTrue("pair shrinks at most to half: ${cast.fit}", cast.fit in .5f..1f)
            listOf(cast.nagi, cast.ritsu, cast.sprout, cast.sign).forEach { r ->
                assertTrue("$r stands on the stage ${w}x$h", r.left >= 0f && r.right <= w && r.top >= 0f && r.bottom <= h)
            }
            IntroStep.entries.forEach { step ->
                val shot = step.shot(cast, w, h)
                assertTrue("$step zooms in, never out: ${shot.scale}", shot.scale >= 1f)
                val tx = lensX(shot.scale, shot.x, w)
                val ty = lensY(shot.scale, shot.y, h)
                // The world's edges stay outside the stage, and a shot at rest is already inside: the edge never has to
                // stop the camera at either end of a move.
                assertTrue(tx <= 0f && tx + w * shot.scale >= w - .5f)
                assertTrue(ty <= 0f && ty + h * shot.scale >= h - .5f)
                assertEquals("$step is held inside the world", w * .5f - shot.x * shot.scale, tx, .5f)
                if (step == IntroStep.Name) assertTrue("the name sign is in the name shot", cast.sign.center.x * shot.scale + tx in 0f..w)
                val speaker = if (step.speaker == Speaker.Nagi) cast.nagi else cast.ritsu
                val x = speaker.center.x * shot.scale + tx
                val y = speaker.center.y * shot.scale + ty
                assertTrue("$step keeps ${step.speaker} in sight on ${wDp}x$hDp dp: ($x, $y)", x in 0f..w && y in 0f..h)
            }
        }
    }

    @Test fun theCameraTakesOneSmoothPathBetweenSteps() {
        // 12a: the old move was two springs, the first cut short (its speed lost), restarted whenever the stage changed
        // size. Now one zoom-and-pan path per move, eased; played at 60 frames a second, Nagi's place and size on screen
        // never change speed by more than 2.5 dp from one frame to the next (the worst today is about 1.7, the easing).
        listOf(Triple(412f, 430f, 2.625f), Triple(360f, 300f, 3f), Triple(320f, 220f, 2f), Triple(600f, 520f, 2f)).forEach { (wDp, hDp, d) ->
            val w = wDp * d
            val h = hDp * d
            val cast = castOn(w, h, d)
            val steps = IntroStep.entries
            (steps.zipWithNext() + steps.reversed().zipWithNext()).forEach { (from, to) ->
                val a = from.shot(cast, w, h)
                val b = to.shot(cast, w, h)
                assertEquals(a, zoomAt(a, b, w, 0f))
                assertEquals(b, zoomAt(a, b, w, 1f))
                val near = zoomAt(a, b, w, .999f)
                assertEquals("$from>$to arrives where it lands", b.x, near.x, 1f)
                assertEquals(b.scale, near.scale, .01f)
                val frames = glideMs(zoomLength(a, b, w)) * 60 / 1000
                val seen = (0..frames).map { i ->
                    val s = zoomAt(a, b, w, GLIDE.transform(i / frames.toFloat()))
                    assertTrue("$from>$to never pulls back past the whole world: ${s.scale}", s.scale >= .99f)
                    val k = s.scale.coerceAtLeast(1f)
                    floatArrayOf(cast.nagi.center.x * k + lensX(k, s.x, w), cast.nagi.center.y * k + lensY(k, s.y, h), cast.nagi.width * k)
                }
                for (axis in 0..2) {
                    val speed = seen.zipWithNext { p, q -> (q[axis] - p[axis]) / d }
                    val jolt = speed.zipWithNext { p, q -> kotlin.math.abs(q - p) }.max()
                    assertTrue("$from>$to on ${wDp}x$hDp dp changes speed by $jolt dp a frame (axis $axis)", jolt <= 2.5f)
                }
            }
        }
    }
}
