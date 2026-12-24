package id.smartagro.app

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Section 18 (and 15 focus-card check): Nagi goes home after 45 s, resets on tap/talk, and picks the nearest target. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class NagiHomeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun floatingNagi() =
        compose.onNode(hasContentDescription("Nagi") and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))

    /** Opens practice with the clock in hand and stops once he stands still on the bar, before he slips behind it. */
    private fun standingNagi(): SemanticsNodeInteraction {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithText("Coba tanpa akun").performClick()
        var last = Float.NaN
        var calm = 0
        repeat(60) {
            compose.mainClock.advanceTimeBy(250)
            val now = runCatching { floatingNagi().getUnclippedBoundsInRoot().bottom.value }.getOrDefault(Float.NaN)
            calm = if (abs(now - last) < .5f) calm + 1 else 0
            last = now
            // Not while the loading screen is still over him: a drag would land on that.
            if (calm >= 3 && compose.onAllNodesWithText("Menyiapkan kebun").fetchSemanticsNodes().isEmpty()) return floatingNagi()
        }
        throw AssertionError("Nagi never came to stand on the bar")
    }

    @Test fun leftOffTheBarNagiGoesHomeByHimself() {
        // The floating Nagi is the one that can also be asked (two taps); mdpi, so one px is one dp.
        val nagi = standingNagi()
        val home = nagi.getUnclippedBoundsInRoot().bottom.value
        nagi.performTouchInput { swipeUp(centerY, centerY - 360f, 300) }
        compose.mainClock.advanceTimeBy(1_000)
        fun bottom() = nagi.getUnclippedBoundsInRoot().bottom.value
        assertTrue("dragged up the screen: ${bottom()} vs $home", bottom() < home - 200f)
        compose.mainClock.advanceTimeBy(NAGI_HOME_AFTER_MS - 5_000)
        assertTrue("he waits before going home", bottom() < home - 200f)
        var waited = 0L
        while (abs(bottom() - home) >= 4f && waited < 8_000) { compose.mainClock.advanceTimeBy(250); waited += 250 }
        assertTrue("back on the bar: ${bottom()} vs $home", abs(bottom() - home) < 4f)
    }

    @Test fun tappingNagiOffTheBarRestartsHisHomeTimer() {
        val nagi = standingNagi()
        val home = nagi.getUnclippedBoundsInRoot().bottom.value
        nagi.performTouchInput { swipeUp(centerY, centerY - 360f, 300) }
        compose.mainClock.advanceTimeBy(1_000)
        fun bottom() = nagi.getUnclippedBoundsInRoot().bottom.value
        assertTrue("dragged up: ${bottom()} vs $home", bottom() < home - 200f)
        compose.mainClock.advanceTimeBy(30_000)
        // A tap makes him speak and restarts the 45 s wait once his bubble closes.
        nagi.performSemanticsAction(SemanticsActions.OnClick)
        compose.mainClock.advanceTimeBy(20_000)
        assertTrue("still off the bar after a tap reset: ${bottom()} vs $home", bottom() < home - 200f)
        var waited = 0L
        while (abs(bottom() - home) >= 4f && waited < NAGI_HOME_AFTER_MS + 5_000) { compose.mainClock.advanceTimeBy(250); waited += 250 }
        assertTrue("home after the restarted wait: ${bottom()} vs $home", abs(bottom() - home) < 4f)
        // 38f: once he has been seen he slips behind the bar, so the words above it can be read.
        compose.mainClock.advanceTimeBy(NAGI_SEEN_MS + 1_500)
        assertTrue("resting behind the bar: ${bottom()} vs $home", bottom() > home + 20f)
    }

    @Test fun interestSelectionPicksNearestVisibleTargetAndLooksUpSideways() {
        val interest = NagiInterest()
        assertNull(interest.nearest(700f))
        interest.targets["off-top"] = Rect(20f, -120f, 200f, -10f)
        interest.targets["off-bottom"] = Rect(20f, 740f, 200f, 820f)
        assertNull(interest.nearest(700f))
        interest.targets["higher"] = Rect(40f, 120f, 240f, 320f)
        val nearer = Rect(180f, 400f, 350f, 640f)
        interest.targets["nearer"] = nearer
        assertEquals(nearer, interest.nearest(700f))

        val stop = interestStopFor(nearer, nagiWidth = 78f, margin = 10f, maxX = 302f)
        assertTrue("stop inside bar bounds: ${stop.x}", stop.x in 10f..302f)
        assertTrue("looks upward at target: ${stop.lookY}", stop.lookY < -.5f)
        val nagiCenter = stop.x + 39f
        assertTrue("looks sideways toward target center", (nearer.center.x - nagiCenter) * stop.lookX > 0f)
    }

    @Test fun focusCardMoistureWordNeverSplitsMidWordAt390dp() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.waitForIdle()
        // Section 15: "lembap" next to a two-digit percentage must stay one whole line, never "lemb/ap".
        val word = compose.onNode(hasText("lembap"), useUnmergedTree = true)
        val results = mutableListOf<TextLayoutResult>()
        word.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        assertTrue("layout measured for 'lembap'", results.isNotEmpty())
        assertEquals("lembap must stay on a single unbroken line", 1, results.first().lineCount)
    }
}
