package id.smartagro.app

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class Part43Test {
    @Test fun pullMappingIsDampedAndThresholded() {
        assertEquals(0f, pullDistance(-20f), 0f)
        assertEquals(36f, pullDistance(72f), 0f)
        assertEquals(.5f, pullProgress(36f), 0f)
        assertEquals(1f, pullProgress(72f), 0f)
        assertTrue(pullProgress(pullDistance(143f)) < 1f)
        assertEquals(1f, pullProgress(pullDistance(144f)), 0f)
        assertEquals(120f, pullDistance(500f), 0f)
    }

    // A fling waits for animateToHidden; at rest it must return at once (no frame clock here, so any animation throws).
    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun restingPullNeverHoldsTheFling() = kotlinx.coroutines.runBlocking {
        val pull = HomePull(false, {}, {})
        pull.animateToHidden()
        assertEquals(0f, pull.dp, 0f)
    }

    @Test fun soundsFollowSilentVibrateAndDoNotDisturb() {
        val all = android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        assertTrue(soundAllowed(android.media.AudioManager.RINGER_MODE_NORMAL, all))
        assertFalse(soundAllowed(android.media.AudioManager.RINGER_MODE_VIBRATE, all))
        assertFalse(soundAllowed(android.media.AudioManager.RINGER_MODE_SILENT, all))
        assertFalse(soundAllowed(android.media.AudioManager.RINGER_MODE_NORMAL, android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY))
        assertFalse(soundAllowed(android.media.AudioManager.RINGER_MODE_NORMAL, android.app.NotificationManager.INTERRUPTION_FILTER_NONE))
    }

    @Test fun waterSnapsToTwentyFiveMillilitres() {
        assertEquals(25, snapWaterAmount(-10f))
        assertEquals(125, snapWaterAmount(137.49f))
        assertEquals(150, snapWaterAmount(137.5f))
        assertEquals(100_000, snapWaterAmount(120_000f))
        for (ml in 25..100_000 step 25) assertEquals(ml, snapWaterAmount(ml.toFloat()))
        assertEquals(1.25, waterAmount("1,25")!!, 0.0)
        assertNull(waterAmount("100001"))
    }

    @Test fun colorsPreserveSaveButtonContrast() {
        for (p in listOf(LightPalette, DarkPalette)) {
            assertEquals(p.tint, waterColor(25.0, p))
            assertEquals(p.water, waterColor(100_000.0, p))
            assertNotEquals(waterColor(150.0, p), waterColor(500.0, p))
            for (ml in listOf(25.0, 150.0, 5000.0, 100_000.0))
                assertTrue(contrast(waterColor(ml, p), p.onTint) >= 4.5)
        }
    }

    @Test fun gardenReactionUsesAttentionAndOfflineState() {
        fun pot(a: Attention, waiting: Boolean = false) =
            Pot("1", "Cabai", null, PotCare(a, false), null, null, 1, null, "1", null, waiting) {}
        val dry = pot(Attention.NeedsWater)
        val fine = pot(Attention.Fine)
        assertEquals(GardenReaction(Face.Worried, "Cabai perlu disiram."), gardenReaction(listOf(fine, dry), false))
        assertEquals(GardenReaction(Face.Happy, "Semua pot cukup lembap!"), gardenReaction(listOf(fine), false))
        assertEquals(GardenReaction(Face.Peek, "Yuk, tambah pot pertama!"), gardenReaction(emptyList(), false))
        assertEquals(Face.Surprised, gardenReaction(listOf(dry), true).face)
        assertEquals(Face.Surprised, gardenReaction(listOf(pot(Attention.Stale)), false).face)
        assertEquals(Face.Surprised, gardenReaction(listOf(pot(Attention.NeedsWater, true)), false).face)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h844dp-mdpi")
class Part43UiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun drag(dispatcher: OnBackPressedDispatcher, edge: Int) {
        compose.runOnIdle { dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 300f, 0f, edge)) }
        compose.runOnIdle { dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 300f, .6f, edge)) }
        compose.waitForIdle()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun pullReleasesAt72EvenBelowMaterialDefault() {
        var ticks = 0
        var reloads = 0
        val pull = HomePull(false, { ticks++ }, { reloads++ })
        compose.runOnUiThread { compose.activity.setContent { AgroTheme(false) {
            PullToRefreshBox(pull.loading, pull::refresh, state = pull, indicator = {}) {
                LazyColumn(Modifier.fillMaxSize().testTag("pots")) {}
            }
        } } }
        val list = compose.onNodeWithTag("pots")
        fun release(distance: Float, expected: Float) {
            list.performTouchInput {
                down(center)
                moveBy(Offset(0f, 32f))
            }
            compose.waitForIdle()
            // Account for touch slop before measuring the drag.
            list.performTouchInput { moveBy(Offset(0f, distance - pull.dp * 2)) }
            compose.waitForIdle()
            assertEquals(expected, pull.dp, 1f)
            list.performTouchInput { up() }
            compose.waitForIdle()
        }
        release(130f, 65f)
        assertEquals(0, ticks)
        assertEquals(0, reloads)
        release(150f, 75f)
        assertEquals(1, ticks)
        assertEquals(1, reloads)
        compose.runOnIdle { pull.loading = false }
        compose.runOnIdle { assertEquals(0f, pull.dp, .01f) }
        // Material adds resistance above 80 dp. A deep pull still stops at our cap.
        release(320f, 120f)
        assertEquals(2, ticks)
        assertEquals(2, reloads)
    }

    @Test fun sheetRespectsInnerBackAndCancellation() {
        lateinit var dispatcher: OnBackPressedDispatcher
        var closed = false
        var inner by mutableStateOf(true)
        compose.runOnUiThread { compose.activity.setContent { AgroTheme(false) {
            AgroSheet("Catatan", { closed = true }) {
                dispatcher = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
                BackHandler(inner) { inner = false }
            }
        } } }
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.runOnIdle { assertFalse(inner); assertFalse(closed) }
        drag(dispatcher, BackEventCompat.EDGE_LEFT)
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.runOnIdle { assertFalse(closed) }
        drag(dispatcher, BackEventCompat.EDGE_RIGHT)
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test fun predictiveBackCanBeCancelledThenCommitted() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.onNodeWithText("Akun").performClick()
        val dispatcher = compose.activity.onBackPressedDispatcher
        drag(dispatcher, BackEventCompat.EDGE_LEFT)
        compose.onNodeWithText("Latihan").assertExists()
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        compose.onNodeWithText("Latihan").assertDoesNotExist()
        compose.onNodeWithText("Masuk ke Tane").assertIsDisplayed()
        drag(dispatcher, BackEventCompat.EDGE_RIGHT)
        compose.runOnIdle { dispatcher.onBackPressed() }
        compose.onNodeWithText("Latihan").assertIsDisplayed()
        compose.onNodeWithText("Masuk ke Tane").assertDoesNotExist()

        compose.onNodeWithText("Diukur ", substring = true).performSemanticsAction(SemanticsActions.OnClick)
        val detail = compose.onNodeWithContentDescription("Ubah nama tanaman")
        detail.assertExists()
        drag(dispatcher, BackEventCompat.EDGE_RIGHT)
        compose.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        detail.assertExists()
        drag(dispatcher, BackEventCompat.EDGE_LEFT)
        compose.runOnIdle { dispatcher.onBackPressed() }
        detail.assertDoesNotExist()
        compose.onNodeWithText("Latihan").assertIsDisplayed()
    }

    @Test fun accessibleRulerAtDoubleTextSize() {
        var edited = false
        compose.runOnUiThread { compose.activity.setContent { AgroTheme(false) {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                var amount by remember { mutableIntStateOf(150) }
                WaterRuler(amount.toDouble(), rememberUpdatedState(palette.tint), true, { edited = true }) { amount = it }
            }
        } } }
        val ruler = compose.onNodeWithContentDescription("Takaran air").assertIsDisplayed()
        ruler.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(175f)) }
        compose.onNodeWithContentDescription("175 mililiter").assertIsDisplayed()
        ruler.performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(100_000f)) }
        ruler.performSemanticsAction(SemanticsActions.SetProgress) { assertFalse(it(100_025f)) }
        compose.onNodeWithContentDescription("100000 mililiter").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(edited)
    }
}
