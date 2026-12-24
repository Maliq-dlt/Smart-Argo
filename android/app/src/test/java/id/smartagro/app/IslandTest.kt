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
        assertNotNull(news.moisture)
    }

    @Test fun practiceReadingsAreFromThisHourAndTheWateringPotLeads() {
        val before = java.time.Instant.now()
        val state = readDemo(ApplicationProvider.getApplicationContext<Context>())
        val now = java.time.Instant.now()
        state.overviews.forEach { o ->
            val minutes = java.time.Duration.between(o.at, now).toMinutes()
            assertTrue("${o.id}: $minutes", minutes in 0..45)
        }
        assertTrue(demoHistory(ApplicationProvider.getApplicationContext<Context>(), "case-0").all { !it.at.isAfter(now) && it.at.isAfter(before.minusSeconds(8 * 86_400L)) })
        // 9 % is a doubted sensor and 31 % has a flow to check; 30 % is the driest pot that simply needs water.
        assertEquals("Cabai halaman", islandNews(state, now)!!.unit.name)
        assertEquals("Periksa posisi sensor", checkFirst(state, "case-4"))
        assertEquals(null, checkFirst(state, "case-8"))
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
        fun case(vararg m: Int) = JSONObject().put("samples", org.json.JSONArray(m.mapIndexed { i, v ->
            JSONObject().put("t_h", 1 + i * .5).put("moisture", v) }))
        val rates = practiceDrying(listOf(case(73, 67, 61, 55), case(55, 55, 55, 55), case(55, 55, 55, 9), case(90, 40, 30, 20)))
        assertEquals(mapOf("case-0" to -6.0, "case-3" to -6.0), rates)
    }

    @Test fun arrivalRipplePlaysStrictlyOnceForSingleFreshNotificationOnly() {
        val water = "a" to IslandKind.Water
        val hot = "b" to IslandKind.Hot
        assertTrue(shouldPlayArrivalRipple(emptySet(), setOf(water), ARRIVAL_RIPPLE_COOLDOWN_MS))
        assertFalse(shouldPlayArrivalRipple(emptySet(), setOf(water, hot), ARRIVAL_RIPPLE_COOLDOWN_MS))
        assertFalse(shouldPlayArrivalRipple(setOf(water), setOf(water, hot), ARRIVAL_RIPPLE_COOLDOWN_MS))
        assertFalse(shouldPlayArrivalRipple(emptySet(), setOf(hot), ARRIVAL_RIPPLE_COOLDOWN_MS - 1))
        assertFalse(shouldPlayArrivalRipple(setOf(water), emptySet(), ARRIVAL_RIPPLE_COOLDOWN_MS))
        assertFalse(shouldPlayArrivalRipple(setOf(water, hot), setOf(water), ARRIVAL_RIPPLE_COOLDOWN_MS))
        assertFalse(shouldPlayArrivalRipple(setOf(water), setOf(water), ARRIVAL_RIPPLE_COOLDOWN_MS))
    }

    @Test fun eventDrivenNativeIslandCarriesRichCardActionsTimeoutAndHyperOsFloatPayload() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val state = readDemo(context)
        val now = state.overviews.mapNotNull { it.readings.maxOfOrNull { r -> r.at } }.max()
        val news = islandNews(state, now)!!

        assertTrue(LiveIslandNotifications.isHyperOs("Xiaomi", "Redmi"))
        assertTrue(LiveIslandNotifications.isHyperOs("POCO", "POCO"))
        assertFalse(LiveIslandNotifications.isHyperOs("Samsung", "samsung"))

        val chip = LiveIslandNotifications.shortChipText(news)
        assertTrue("chip '$chip' must stay compact", chip.length in 1..7)

        val hyperNote = LiveIslandNotifications.buildNotification(
            context, news, extraCount = 1, hyperOs = true, timeoutMs = LiveIslandNotifications.FOREGROUND_TIMEOUT_MS,
        )
        assertEquals(LiveIslandNotifications.FOREGROUND_TIMEOUT_MS, hyperNote.timeoutAfter)
        assertEquals(Notification.VISIBILITY_PRIVATE, hyperNote.visibility)
        assertEquals("Kabar pot", hyperNote.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        val actionTitles = hyperNote.actions.map { it.title.toString() }
        assertEquals(listOf("Sudah disiram", "Tutup"), actionTitles)

        val focusRaw = hyperNote.extras.getString(LiveIslandNotifications.EXTRA_MIUI_FOCUS_PARAM)
        assertNotNull(focusRaw)
        val paramV2 = JSONObject(focusRaw!!).getJSONObject("param_v2")
        assertEquals(1, paramV2.getInt("protocol"))
        assertTrue(paramV2.getBoolean("updatable"))
        assertTrue(paramV2.getBoolean("enableFloat"))
        assertEquals(LiveIslandNotifications.FOREGROUND_TIMEOUT_MS, paramV2.getLong("timeout"))
        assertNotNull(paramV2.getJSONObject("param_island").getJSONObject("bigIslandArea"))
        assertNotNull(paramV2.optJSONObject("progressInfo"))

        val plainNote = LiveIslandNotifications.buildNotification(context, news, extraCount = 0, hyperOs = false)
        assertNull(plainNote.extras.getString(LiveIslandNotifications.EXTRA_MIUI_FOCUS_PARAM))
        assertEquals(LiveIslandNotifications.BACKGROUND_TIMEOUT_MS, plainNote.timeoutAfter)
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

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun noFakeInAppIslandOverlayExistsAndNativeIslandControlsWork() {
        compose.onNodeWithText("Coba tanpa akun").performScrollTo().performClick()
        compose.waitForIdle()
        // Zero fake in-app camera pill overlay.
        compose.onNodeWithTag("island").assertDoesNotExist()
        compose.onNodeWithTag("island-stack").assertDoesNotExist()

        compose.onNode(hasText("Akun") and hasClickAction()).performClick()
        val account = compose.onNode(hasScrollToNodeAction() and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange))
        account.performScrollToNode(hasText("Kabar"))
        compose.onNodeWithText("Kabar").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.onNodeWithText("Kabar pot di bilah atas").assertExists()
        account.performScrollToNode(hasText("Uji kabar island"))
        compose.onNodeWithText("Uji kabar island").assertExists()
        compose.onNodeWithText("Sejajarkan dengan kamera").assertDoesNotExist()
        compose.onNodeWithText("Kecilkan").assertDoesNotExist()
        compose.onNodeWithText("Besarkan").assertDoesNotExist()

        // Pinning a pot still works in Detail.
        compose.onNode(hasText("Hari ini") and hasClickAction()).performClick()
        compose.onNodeWithText("Cabai halaman").assertExists()
        compose.tapPotLens()
        compose.onNodeWithText("Alat").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        val pin = compose.onNodeWithText("Tampil di bilah atas HP").performScrollTo()
        pin.assertIsOff().performSemanticsAction(SemanticsActions.OnClick)
        pin.assertIsOn()
        pin.performSemanticsAction(SemanticsActions.OnClick).assertIsOff()
    }

    @Test fun backgroundIslandNotifiesOnlyOnFreshAlertsAndNeverSpamsWhenCalmOrRepeated() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(context).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        context.getSharedPreferences("island-events", Context.MODE_PRIVATE).edit().clear().apply()
        LiveIslandNotifications.cancel(context)
        Appearance.setIsland(context, true)

        val practice = readDemo(context)
        val now = practice.overviews.mapNotNull { it.readings.maxOfOrNull { r -> r.at } }.max()
        val live = practice.copy(demo = false, email = "uji@example.test")

        // First fresh alert posts once with background timeout.
        LiveIslandNotifications.notifyBackgroundChanges(context, live, now)
        val posted = manager.activeNotifications.filter { it.id == LiveIslandNotifications.NOTIFICATION_ID }
        assertEquals(1, posted.size)
        assertEquals(LiveIslandNotifications.BACKGROUND_TIMEOUT_MS, posted.single().notification.timeoutAfter)

        // Cancel and re-run with the exact same alert state -> must NOT re-spam.
        LiveIslandNotifications.cancel(context)
        LiveIslandNotifications.notifyBackgroundChanges(context, live, now)
        assertTrue(manager.activeNotifications.none { it.id == LiveIslandNotifications.NOTIFICATION_ID })

        // Preview always sends one 10-second preview notification.
        assertTrue(LiveIslandNotifications.notifyPreview(context, live, now))
        val preview = manager.activeNotifications.single { it.id == LiveIslandNotifications.NOTIFICATION_ID }
        assertEquals(LiveIslandNotifications.PREVIEW_TIMEOUT_MS, preview.notification.timeoutAfter)
        LiveIslandNotifications.cancel(context)
    }
}
