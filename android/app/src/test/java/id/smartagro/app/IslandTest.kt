package id.smartagro.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.core.graphics.Insets
import android.view.DisplayCutout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-mdpi")
class IslandTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun islandSpeaksForAPotThatNeedsWaterFirst() {
        val state = readDemo(ApplicationProvider.getApplicationContext<Context>())
        val now = state.overviews.mapNotNull { it.readings.maxOfOrNull { r -> r.at } }.max()
        val news = islandNews(state, now)!!
        assertEquals(Attention.NeedsWater, news.attention)
        assertEquals("Perlu air", news.words)
        assertTrue(news.value.endsWith("%"))
    }

    @Test fun pinnedPotWinsUntilReleasedOrRemovedAndNeverChangesTheGardenOrder() {
        val state = readDemo(ApplicationProvider.getApplicationContext<Context>())
        val now = state.overviews.mapNotNull { it.readings.maxOfOrNull { r -> r.at } }.max()
        val auto = islandNews(state, now)!!.unit
        val other = state.units.first { it.id != auto.id }
        val pinned = state.copy(islandUnitId = other.id)
        assertEquals(other, islandNews(pinned, now)?.unit)
        assertEquals(auto, islandNews(pinned.copy(islandUnitId = null), now)?.unit)
        assertEquals(auto, islandNews(pinned.copy(units = listOf(auto)), now)?.unit)
        assertEquals(null, islandNews(pinned.copy(units = emptyList()), now))
    }

    @Test fun pinIsLocalToAnOwnerAndBackendAndOnlyAnAuthoritativeListCanRemoveIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test-pins", 0)
        val units = readDemo(context).units
        val a = IslandPinStore(prefs, "one", "a")
        a.set(units.first().id)
        assertEquals(null, IslandPinStore(prefs, "two", "a").read(units))
        assertEquals(null, IslandPinStore(prefs, "one", "b").read(units))
        assertEquals(null, IslandPinStore(prefs, "one", null).read(units))
        val reopened = IslandPinStore(prefs, "one", "a")
        assertEquals(units.first().id, reopened.read(units))
        reopened.set(units.last().id)
        assertEquals(units.last().id, a.read(units))
        assertEquals(null, a.read(units.dropLast(1)))
        assertEquals(null, a.read(units))
        a.set(units.first().id)
        a.set(null)
        assertEquals(null, reopened.read(units))
    }

    /** Practice news comes from the garden going on: only pots already drying keep drying; a lone spike stays put. */
    @Test fun onlyDryingPracticePotsMoveBetweenReadings() {
        fun case(vararg m: Int) = org.json.JSONObject().put("samples", org.json.JSONArray(m.mapIndexed { i, v ->
            org.json.JSONObject().put("t_h", 1 + i * .5).put("moisture", v) }))
        val rates = practiceDrying(listOf(case(73, 67, 61, 55), case(55, 55, 55, 55), case(55, 55, 55, 9), case(90, 40, 30, 20)))
        assertEquals(mapOf("case-0" to -6.0, "case-3" to -6.0), rates)
    }

    @Test fun cameraUsesTheCentreOfTheReservedAreaWithoutGrowingToItsSize() {
        assertEquals(Offset(195f, 20f), cameraCentre(Rect(175f, 0f, 215f, 40f), 390, 1f))
        assertEquals(Offset(586f, 48f), cameraCentre(Rect(568f, 30f, 604f, 66f), 1170, 3f))
        assertEquals(null, cameraCentre(Rect(8f, 4f, 24f, 20f), 390, 1f))
        assertEquals(null, cameraCentre(Rect(96f, 0f, 294f, 32f), 390, 1f))
        assertEquals(null, cameraCentre(null, 390, 1f))
    }

    @Test fun capsuleIsSizedFromTheLensNotTheReservedSquare() {
        assertEquals(10f, lensOf(Rect(190f, 13f, 200f, 23f), 1f))
        assertEquals(null, lensOf(Rect(175f, 0f, 215f, 40f), 1f)) // a 40 dp reservation says nothing about the lens
        assertEquals(34f to 124f, capsuleAround(10f, 1f, 0))
        val (h, w) = capsuleAround(12f * 3, 3f, 0)
        assertEquals(115.2f, h, .01f); assertEquals(h * 3.6f, w, .01f)
        assertEquals(40f, capsuleAround(10f, 1f, 3).first)
        assertEquals(28f, capsuleAround(4f, 1f, -3).first) // the user may go down to 28 dp
    }

    @Test fun cameraAlignmentIsLocalAndBounded() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Appearance.setCameraAlignment(context, false, -50)
        Appearance.load(context)
        assertTrue(!Appearance.alignCamera)
        assertEquals(-6, Appearance.cameraOffset)
        Appearance.setCameraAlignment(context, true, 0)
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Test fun centreCameraKeepsTouchBelowStatusBar() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.runOnIdle {
            val top = android.graphics.Insets.of(0, 40, 0, 0)
            val bounds = android.graphics.Rect(175, 0, 215, 40)
            val path = android.graphics.Path().apply { addCircle(195f, 18f, 5f, android.graphics.Path.Direction.CW) }
            val cutout = DisplayCutout.Builder().setSafeInsets(top).setBoundingRectTop(bounds).setCutoutPath(path).build()
            val insets = android.view.WindowInsets.Builder().setDisplayCutout(cutout)
                .setInsets(android.view.WindowInsets.Type.statusBars(), top).build()
            compose.activity.findViewById<View>(android.R.id.content).dispatchApplyWindowInsets(insets)
        }
        val button = compose.onNodeWithTag("island")
        button.assertTopPositionInRootIsEqualTo(40.dp).assertHeightIsEqualTo(48.dp)
        val image = shot("kamera")
        // The path centre is at y=18, distinct from the 40 dp reservation and the touch target.
        val ink = (0..39).filter { image.getPixel(195, it) == android.graphics.Color.BLACK }
        assertEquals(18, (ink.first() + ink.last() + 1) / 2)
        assertTrue("capsule ${ink.size} px tall", ink.size in 33..35)
        compose.onNode(hasText("Akun") and hasClickAction()).performClick()
        val align = compose.onNodeWithText("Sejajarkan dengan kamera")
        align.performScrollTo().assertIsOn()
        compose.onNode(hasScrollToNodeAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 280f) }
        compose.onNodeWithText("Naik").performClick()
        compose.onNodeWithText("1 langkah ke atas").assertExists()
        val shifted = shot("posisi")
        assertEquals(android.graphics.Color.BLACK, shifted.getPixel(195, ink.first() - 1))
        compose.onNodeWithText("Turun").performClick()
        compose.onNodeWithText("Posisi otomatis").assertExists()
        compose.onNodeWithText("Turun").performClick()
        compose.onNodeWithText("1 langkah ke bawah").assertExists()
        compose.onNodeWithText("Atur ulang").performClick()
        compose.onNodeWithText("Posisi otomatis").assertExists()
        align.performClick().assertIsOff()
        compose.onNodeWithText("Naik").assertDoesNotExist()
        align.performClick().assertIsOn()
        button.performTouchInput { click(center) }
        compose.onNodeWithTag("island-stack").assertIsDisplayed()
    }

    @Test fun interfaceSoundsAreShortQuietAndEndInSilence() {
        for (cue in UiSounds.Cue.entries) {
            val pcm = UiSounds.tone(cue)
            assertTrue("$cue under 120 ms", pcm.size <= 44_100 * 120 / 1000)
            assertEquals("$cue starts silent", 0, pcm.first().toInt())
            assertTrue("$cue ends silent", abs(pcm.last().toInt()) < 40)
            assertTrue("$cue stays quiet", pcm.maxOf { abs(it.toInt()) } <= (.16 * Short.MAX_VALUE).toInt())
        }
    }

    /**
     * The island over the practice garden: folded, the pile, the list, then — with the other cards closed — the one
     * card the capsule widens into, which leads to its pot. Pictures in .tmp/screenshots/island.
     */
    @GraphicsMode(GraphicsMode.Mode.NATIVE) @Test fun islandOpensIntoACardAndLeadsToThePot() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.waitForIdle()
        val island = compose.onNodeWithTag("island")
        // At mdpi a tall status bar must move the entire target, never enlarge the capsule.
        compose.runOnIdle {
            val root = compose.activity.findViewById<View>(android.R.id.content)
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 40, 0, 0))
                .setInsets(WindowInsetsCompat.Type.tappableElement(), Insets.of(0, 48, 0, 0))
                .build()
            ViewCompat.dispatchApplyWindowInsets(root, insets)
        }
        island.assertHasClickAction().assertWidthIsEqualTo(IslandWidth).assertHeightIsEqualTo(48.dp)
            .assertTopPositionInRootIsEqualTo(48.dp)
        shot("1-tutup")
        // A finger can use either wing, even when the user avoids the camera axis.
        island.performTouchInput { click(Offset(20.dp.toPx(), center.y)) }
        compose.onNodeWithTag("island-stack").assertIsDisplayed()
        island.performTouchInput { click(Offset(width - 20.dp.toPx(), center.y)) }
        compose.onNodeWithTag("island-stack").assertDoesNotExist()
        island.performTouchInput { click(center) }
        compose.onNodeWithTag("island-stack").assertIsDisplayed()
        compose.waitForIdle()
        shot("2-tumpukan")
        compose.onNodeWithTag("island-unfold").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Kabar").assertExists()
        shot("3-daftar")
        // Close every card but the first; the capsule then widens into that card.
        while (compose.onAllNodesWithTag("island-card").fetchSemanticsNodes().isNotEmpty()) {
            val card = compose.onAllNodesWithTag("island-card")[0].fetchSemanticsNode()
            compose.runOnIdle { card.config[SemanticsActions.CustomActions].first { it.label == "Tutup kabar" }.action() }
            compose.waitForIdle()
        }
        compose.onNodeWithTag("island-stack").assertDoesNotExist()
        shot("4-satu-kabar")
        island.performClick()
        compose.waitForIdle()
        shot("5-pot")
        // Exercise the accessible action even when the floating tab bar overlaps the viewport edge.
        val pin = compose.onNodeWithTag("pin-pot").performScrollTo()
        pin.assertIsOff().performSemanticsAction(SemanticsActions.OnClick)
        pin.assertIsOn()
        shot("6-disematkan")
        pin.performSemanticsAction(SemanticsActions.OnClick).assertIsOff()
    }

    /** The island has no scrim: a touch beside the open pile folds it and still does what it was aimed at. */
    @Test fun aTouchBesideTheOpenIslandFoldsItAndStillReachesTheScreen() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Cabai halaman"))
        compose.onNodeWithText("Cabai halaman").performSemanticsAction(SemanticsActions.OnClick)
        // Scrolled into view the row lands behind the tab bar's glass; lift it into the open middle of the screen.
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Diagnostik sensor"))
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 320f) }
        compose.onNodeWithTag("island").performClick()
        compose.onNodeWithTag("island-stack").assertExists()
        val row = compose.onNodeWithText("Diagnostik sensor").fetchSemanticsNode().boundsInRoot
        val pile = compose.onNodeWithTag("island-stack").fetchSemanticsNode().boundsInRoot
        assertTrue("row $row is clear of the pile $pile and the tab bar", row.top > pile.bottom && row.bottom < 844f - 96f)
        compose.onNodeWithText("Diagnostik sensor").performClick()
        compose.onNodeWithTag("island-stack").assertDoesNotExist()
        compose.onNodeWithText("Data skenario latihan", substring = true).assertIsDisplayed()
    }

    @Test fun secondaryAlertOpensItsOwnPotAndStartsFolded() {
        val state = readDemo(ApplicationProvider.getApplicationContext<Context>())
        val secondary = islandItems(state, java.time.Instant.now()).first { it.kind == IslandKind.Hot }
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        val pile = compose.onNodeWithTag("island-stack")
        pile.assertDoesNotExist()
        compose.onNodeWithTag("island").performClick()
        pile.assertExists()
        // Folded, a card behind the front one shows only its rim and says nothing to TalkBack.
        compose.onNodeWithContentDescription(secondary.spoken).assertDoesNotExist()
        compose.onNodeWithTag("island-unfold").performClick()
        compose.onNodeWithContentDescription(secondary.spoken).performScrollTo().performClick()
        pile.assertDoesNotExist()
        compose.onNodeWithTag("pin-pot").assertExists()
        compose.onNodeWithText(secondary.unit.name).assertExists()
    }

    private fun shot(name: String) = compose.runOnIdle {
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
        val folder = File(requireNotNull(System.getProperty("smartagro.screenshots")), "island").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap
    }
}
