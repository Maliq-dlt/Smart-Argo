package id.smartagro.app

import android.app.Notification
import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test fun arrivalRipplePlaysStrictlyOnceForSingleFreshNotificationOnly() {
        val water = "a" to IslandKind.Water
        val hot = "b" to IslandKind.Hot
        // Single new notification from quiet state -> plays once.
        assertTrue(shouldPlayArrivalRipple(emptySet(), setOf(water), ARRIVAL_RIPPLE_COOLDOWN_MS))
        // Burst (2 notifications arriving together) -> never plays.
        assertFalse(shouldPlayArrivalRipple(emptySet(), setOf(water, hot), ARRIVAL_RIPPLE_COOLDOWN_MS))
        // Consecutive notification while an alert is already active -> never plays.
        assertFalse(shouldPlayArrivalRipple(setOf(water), setOf(water, hot), ARRIVAL_RIPPLE_COOLDOWN_MS))
        // Back-to-back arrival within cooldown -> never plays.
        assertFalse(shouldPlayArrivalRipple(emptySet(), setOf(hot), ARRIVAL_RIPPLE_COOLDOWN_MS - 1))
        // Dismissing / removing a notification -> never plays.
        assertFalse(shouldPlayArrivalRipple(setOf(water), emptySet(), ARRIVAL_RIPPLE_COOLDOWN_MS))
        assertFalse(shouldPlayArrivalRipple(setOf(water, hot), setOf(water), ARRIVAL_RIPPLE_COOLDOWN_MS))
        // Unchanged active set -> never plays.
        assertFalse(shouldPlayArrivalRipple(setOf(water), setOf(water), ARRIVAL_RIPPLE_COOLDOWN_MS))
    }

    @Test fun liveIslandNotificationIsOngoingSilentAndCarriesHyperOsPayloadWhenApplicable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val state = readDemo(context)
        val now = state.overviews.mapNotNull { it.readings.maxOfOrNull { r -> r.at } }.max()
        val news = islandNews(state, now)!!

        assertTrue(LiveIslandNotifications.isHyperOs("Xiaomi", "Redmi"))
        assertTrue(LiveIslandNotifications.isHyperOs("POCO", "POCO"))
        assertFalse(LiveIslandNotifications.isHyperOs("Google", "google"))

        val chip = LiveIslandNotifications.shortChipText(news)
        assertTrue("chip '$chip' must stay compact", chip.length in 1..7)

        val hyperNote = LiveIslandNotifications.buildNotification(context, news, extraCount = 1, hyperOs = true)
        assertTrue((hyperNote.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertTrue((hyperNote.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
        val focusRaw = hyperNote.extras.getString(LiveIslandNotifications.EXTRA_MIUI_FOCUS_PARAM)
        assertNotNull(focusRaw)
        val paramV2 = JSONObject(focusRaw!!).getJSONObject("param_v2")
        assertEquals(1, paramV2.getInt("protocol"))
        assertTrue(paramV2.getBoolean("updatable"))
        assertFalse(paramV2.getBoolean("enableFloat"))
        assertNotNull(paramV2.getJSONObject("param_island").getJSONObject("bigIslandArea"))

        val plainNote = LiveIslandNotifications.buildNotification(context, news, extraCount = 0, hyperOs = false)
        assertNull(plainNote.extras.getString(LiveIslandNotifications.EXTRA_MIUI_FOCUS_PARAM))
    }

    @Test fun islandPreferenceAndPromptAnswerPersistLocally() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Appearance.setIsland(context, false)
        Appearance.markIslandPromptAnswered(context, true)
        Appearance.load(context)
        assertFalse(Appearance.island)
        assertTrue(Appearance.islandPromptAnswered)
        Appearance.setIsland(context, true)
        Appearance.markIslandPromptAnswered(context, false)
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

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun fakeInAppIslandAndManualCameraControlsAreGoneAndPinStillWorks() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.waitForIdle()
        // No fake in-app camera pill overlay exists anymore.
        compose.onNodeWithTag("island").assertDoesNotExist()
        compose.onNodeWithTag("island-stack").assertDoesNotExist()

        // Account > Tampilan exposes the native live notification setting without manual camera size buttons.
        compose.onNode(hasText("Akun") and hasClickAction()).performClick()
        compose.onNodeWithText("Kabar pot aktif di bilah atas").performScrollTo().assertExists()
        compose.onNodeWithText("Sejajarkan dengan kamera").assertDoesNotExist()
        compose.onNodeWithText("Kecilkan").assertDoesNotExist()
        compose.onNodeWithText("Besarkan").assertDoesNotExist()

        // Pinning a pot for the always-active status bar notification still works in Detail.
        compose.onNode(hasText("Hari ini") and hasClickAction()).performClick()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Cabai halaman"))
        compose.onNodeWithText("Cabai halaman").performSemanticsAction(SemanticsActions.OnClick)
        val pin = compose.onNodeWithTag("pin-pot").performScrollTo()
        pin.assertIsOff().performSemanticsAction(SemanticsActions.OnClick)
        pin.assertIsOn()
        pin.performSemanticsAction(SemanticsActions.OnClick).assertIsOff()
    }

    @Test fun statusBarNewsAgesHonestlyAfterTheAppIsClosedAndLeavesPracticeAlone() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        fun shown() = manager.activeNotifications.single { it.id == LiveIslandNotifications.NOTIFICATION_ID }.notification.extras
        fun text() = shown().getCharSequence(Notification.EXTRA_TEXT).toString()
        val practice = readDemo(context)
        val now = practice.overviews.mapNotNull { it.readings.maxOfOrNull { r -> r.at } }.max()
        val later = now.plusSeconds(5 * 3600)

        LiveIslandNotifications.sync(context, islandItems(practice, now), practice)
        assertFalse(LiveIslandNotifications.watching(context))
        val untouched = text()
        LiveIslandNotifications.refresh(context, practice.copy(demo = false), later)
        assertEquals(untouched, text())

        val pin = practice.units.last()
        val live = practice.copy(demo = false, email = "uji@example.test", islandUnitId = pin.id)
        LiveIslandNotifications.sync(context, islandItems(live, now), live)
        assertTrue(LiveIslandNotifications.watching(context))
        LiveIslandNotifications.refresh(context, live.copy(islandUnitId = null), later)
        assertTrue(text(), text().startsWith("Data tertunda"))
        assertEquals(pin.name, shown().getCharSequence(Notification.EXTRA_TITLE).toString())
        assertTrue(LiveIslandNotifications.watching(context))
        LiveIslandNotifications.cancel(context)
        assertFalse(LiveIslandNotifications.watching(context))
    }
}
