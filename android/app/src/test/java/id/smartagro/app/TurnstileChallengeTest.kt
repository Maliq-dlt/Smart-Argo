package id.smartagro.app

import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.descendants
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Drive the real Compose widget and WebView callbacks with a virtual clock. No external verification or sign-in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-mdpi")
class TurnstileChallengeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private var action by mutableStateOf("signin")
    private val retry get() = compose.onNodeWithText("Coba lagi")
    private val view get() = (compose.activity.window.decorView as ViewGroup).descendants.filterIsInstance<WebView>().single()
    private fun bridge() = shadowOf(view).getJavascriptInterface("TaneTurnstile") as TurnstileBridge

    private fun open() {
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread {
            compose.activity.setContent {
                AgroTheme(false) {
                    TurnstileChallenge("local-test", action, 0, {})
                }
            }
        }
        advance(100)
    }

    private fun advance(ms: Long) {
        // WebView sends its callbacks via View.post before the next Compose frame.
        shadowOf(Looper.getMainLooper()).idle()
        compose.mainClock.advanceTimeBy(ms)
        compose.waitForIdle()
    }

    @Test fun switchingToSignupGetsTheWholeWaitAndRetryKeepsTheWidgetMounted() {
        open()
        val original = compose.runOnIdle { view }
        val previous = compose.runOnIdle { bridge() }
        advance(TURNSTILE_PATIENCE_MS - 1000)
        compose.runOnIdle { action = "signup" }
        advance(200)
        compose.runOnIdle { previous.onFail() }
        advance(1300)
        retry.assertDoesNotExist()
        advance(TURNSTILE_PATIENCE_MS - 1000)
        retry.assertIsDisplayed().performClick()
        advance(200)
        retry.assertDoesNotExist()
        compose.runOnIdle { assertSame(original, view) }
        advance(TURNSTILE_PATIENCE_MS)
        retry.assertIsDisplayed()
    }

    @Test fun interactiveCheckCanTakeItsTimeAndAnErrorStillOffersRecovery() {
        open()
        compose.runOnIdle { bridge().onAsk(true) }
        advance(200)
        advance(TURNSTILE_PATIENCE_MS + 500)
        retry.assertDoesNotExist()
        val start = compose.mainClock.currentTime
        compose.runOnIdle { bridge().onFail() }
        // Let the closing animation and AndroidView layout settle, without advancing to a new timeout.
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        retry.assertExists().assertIsDisplayed()
        org.junit.Assert.assertTrue(compose.mainClock.currentTime - start < TURNSTILE_PATIENCE_MS)
    }
}
