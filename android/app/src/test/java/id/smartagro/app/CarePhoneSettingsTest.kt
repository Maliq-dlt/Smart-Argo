package id.smartagro.app

import android.Manifest
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CarePhoneSettingsTest {
    @Test fun blockedChannelKeepsAnOngoingAlertEligibleForDelivery() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        manager.createNotificationChannel(android.app.NotificationChannel(CareNotifications.CHANNEL, "Perawatan", android.app.NotificationManager.IMPORTANCE_NONE))
        val overview = org.json.JSONObject("""{"plants":[{"unit_id":"u1","name":"Cabai","state":"below"}]}""")
        assertFalse(CareNotifications.allowed(context))
        assertEquals(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, CareNotifications.settingsIntent(context).action)
        CareNotifications.notifyChanges(context, overview, setOf("soil_dry"))
        assertTrue(CareNotifications.seen(context).isEmpty())
        assertEquals(0, manager.activeNotifications.size)
        // Robolectric models an OS-wide block separately from runtime permission.
        shadowOf(manager).setNotificationsEnabled(false)
        assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, CareNotifications.settingsIntent(context).action)
    }

    @Test fun aSuccessfulCheckRecordsTheTimeAndTheDeliveredEpisode() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val overview = org.json.JSONObject("""{"plants":[{"unit_id":"u1","name":"Cabai","state":"below"}]}""")
        CareNotifications.notifyChanges(context, overview, setOf("soil_dry"))
        assertEquals(setOf("u1:below"), CareNotifications.seen(context))
        CareNotifications.markChecked(context)
        assertNotNull(CareNotifications.lastCheck(context))
        CareNotifications.setEnabled(context, false)
        assertNull(CareNotifications.lastCheck(context))
    }

    @Test fun twoNotificationsHaveDistinctImmutableTargetsAndResolveOnlyActiveOwnedPots() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val overview = org.json.JSONObject("""{"plants":[{"unit_id":"u1","name":"Cabai","state":"below"},
            {"unit_id":"u2","name":"Tomat","state":"below"}]}""")
        CareNotifications.notifyChanges(context, overview, setOf("soil_dry"))
        val active = context.getSystemService(android.app.NotificationManager::class.java).activeNotifications
        val targets = active.map { posted ->
            val action = posted.notification.contentIntent
            assertTrue(action.isImmutable)
            val intent = shadowOf(action).savedIntent
            assertEquals(MainActivity::class.java.name, intent.component?.className)
            careLinkUnit(intent)
        }
        assertEquals(setOf("u1", "u2"), targets.toSet())
        val pot = PlantUnit("u2", "p", "Tomat", "tomat")
        val state = AppState(email = "owner@example.test", screen = Screen.Products, units = listOf(pot), catalogLoaded = true)
        assertEquals(pot, careDestination(state, "u2"))
        assertNull(careDestination(state, "u1"))
        assertNull(careDestination(state.copy(units = emptyList(), archivedUnits = listOf(pot)), "u2"))
        assertNull(careDestination(state.copy(demo = true), "u2"))
        assertNull(careDestination(state.copy(screen = Screen.Mfa), "u2"))
        assertNull(careDestination(state.copy(cachedAt = java.time.Instant.now()), "u2"))
        assertNull(careDestination(state.copy(email = ""), "u2"))
        assertNull(careLinkUnit(android.content.Intent(android.content.Intent.ACTION_VIEW)))
    }

    @Test fun permissionAnswerAndSavedSwitchControlPhoneNotifications() {
        val context=ApplicationProvider.getApplicationContext<android.app.Application>()
        runCatching { androidx.work.WorkManager.initialize(context, androidx.work.Configuration.Builder().build()) }
        val shadow=shadowOf(context)
        shadow.denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(CareNotifications.allowed(context))
        CareNotifications.setEnabled(context,false)
        assertFalse(CareNotifications.enabled(context))
        shadow.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(CareNotifications.allowed(context))
        CareNotifications.setEnabled(context,true)
        assertTrue(CareNotifications.enabled(context))
        assertTrue(context.getSharedPreferences("care-notifications",Context.MODE_PRIVATE).getBoolean("enabled",false))
        CareNotifications.remember(context,setOf("old-account:below"))
        CareNotifications.setEnabled(context,false)
        assertFalse(CareNotifications.enabled(context))
        assertTrue(CareNotifications.seen(context).isEmpty())
    }
}
