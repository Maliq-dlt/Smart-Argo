package id.smartagro.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 12b with the system's animations off: no launch flight and no Nagi in the air. Welcome is there at once, and the
 * practice garden's Hari ini is whole in the first frames after the tap, its cards not waiting for anyone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class ReducedMotionTest {
    // Set before the activity starts: it reads the scale once, when it creates the launch mark.
    @get:Rule(order = 0) val stillness = object : ExternalResource() {
        override fun before() {
            Settings.Global.putFloat(ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        }
    }
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) = compose.runOnIdle {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        val folder = File(requireNotNull(System.getProperty("smartagro.screenshots")), "a4a").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Test fun nothingFliesAndNothingWaits() {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(48)
        shot("diam-a-welcome")
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.mainClock.advanceTimeBy(48)
        shot("diam-b-hari-ini")
        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Siram").assertIsDisplayed().assertIsEnabled()
        // Section 18 under reduced motion: dragged off the bar, Nagi stays put and does not walk home by himself.
        val nagi = compose.onNode(hasContentDescription("Nagi") and SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.CustomActions))
        val home = nagi.getUnclippedBoundsInRoot().bottom.value
        compose.mainClock.autoAdvance = false
        nagi.performTouchInput { swipeUp(centerY, centerY - 360f, 300) }
        compose.mainClock.advanceTimeBy(NAGI_HOME_AFTER_MS + 10_000)
        org.junit.Assert.assertTrue("reduced motion keeps Nagi where he was left", nagi.getUnclippedBoundsInRoot().bottom.value < home - 200f)
    }
}
