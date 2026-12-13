package id.smartagro.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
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
        island.assertExists()
        shot("1-tutup")
        island.performClick()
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
    }
}
