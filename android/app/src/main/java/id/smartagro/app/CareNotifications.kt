package id.smartagro.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.concurrent.TimeUnit

data class Notice(val key: String, val unitId: String, val title: String, val body: String)

private const val OPEN_CARE = "id.smartagro.app.OPEN_CARE."
internal fun careLinkUnit(intent: Intent): String? = intent.action?.takeIf { it.startsWith(OPEN_CARE) }
    ?.removePrefix(OPEN_CARE)?.takeIf { it.isNotBlank() && it.length <= 36 && it.none(Char::isISOControl) }

// An explicit intent is still untrusted. A target is only a lookup into this account's active catalog.
internal fun careDestination(state: AppState, unitId: String): PlantUnit? {
    if (state.email.isBlank() || state.demo || !state.catalogLoaded || state.cachedAt != null ||
        state.deletion != null || state.deletionScheduled != null ||
        state.screen in listOf(Screen.Login, Screen.Mfa, Screen.DeletionPending, Screen.Intro)) return null
    return state.units.firstOrNull { it.id == unitId }
}

internal fun Double.isHotSoil() = this in 35.0..Sensor.Temperature.max

private fun Overview.hotSoil(now: Instant): Double? {
    val sample = readings.filter { it.sensor == Sensor.Temperature }.maxByOrNull { it.at } ?: return null
    if (sensorStatus(sample, now, stale(now), "device_revoked" in alerts) != SensorStatus.Ready) return null
    return sample.value?.takeIf { it.isHotSoil() }
}

private fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name)

/**
 * The care snapshot supplies pot names and device issues. Only my_unit_overview supplies soil temperatures.
 * Pure: the worker stores the returned keys and passes them back next time, so a condition that lasts is announced once,
 * and again only after it cleared.
 */
internal fun noticesFor(
    previous: Set<String>, overview: JSONObject, kinds: Set<String>,
    readings: List<Overview>? = null, now: Instant = Instant.now(),
): Pair<List<Notice>, Set<String>> {
    val current = linkedMapOf<String, Notice>()
    val watchHeat = "soil_hot" in kinds
    val hot = if (watchHeat) readings.orEmpty().mapNotNull { unit ->
        unit.hotSoil(now)?.let { unit.id to it }
    }.toMap() else emptyMap()
    val names = mutableMapOf<String, String>()
    val plants = overview.optJSONArray("plants") ?: JSONArray()
    for (i in 0 until plants.length()) {
        val plant = plants.getJSONObject(i)
        val unit = plant.text("unit_id")
        if (unit.isBlank()) continue  // a slot without a probe has nothing to report
        val name = plant.text("name").ifBlank { "Tanaman" }
        names[unit] = name
        hot[unit]?.let { value ->
            val key = "$unit:hot"
            current[key] = Notice(key, unit, "$name: tanah terlalu panas",
                "Suhu tanah mencapai ${reading(Sensor.Temperature, value)}. Periksa tempat teduh untuk pot ini.")
        }
        if ("soil_dry" in kinds && plant.text("state") == "below") {
            val key = "$unit:below"
            current[key] = Notice(key, unit, "$name perlu disiram", "Kelembapan tanah di bawah batas pot ini.")
        }
    }
    val issues = overview.optJSONObject("devices")?.optJSONArray("issues") ?: JSONArray()
    for (i in 0 until issues.length()) {
        val issue = issues.getJSONObject(i)
        val unit = issue.text("unit_id")
        val name = names[unit] ?: "Pot"
        val key = "$unit:${issue.text("device_id")}:${issue.text("kind")}"
        when (issue.text("kind")) {
            "silent" -> if ("device_silent" in kinds) current[key] = Notice(key, unit, "$name: perangkat tidak mengirim data",
                "Belum ada kiriman lebih dari 90 menit. Periksa daya atau Wi-Fi.")
            "battery_low" -> if ("battery_low" in kinds) current[key] = Notice(key, unit, "$name: baterai perangkat lemah",
                "Tegangan di bawah 3,4 V. Pastikan panel surya terkena sinar matahari.")
        }
    }
    // An unavailable optional RPC does not mean a hot pot cooled down.
    val retained = if (watchHeat && readings == null) previous.filter { it.endsWith(":hot") && it.removeSuffix(":hot") in names } else emptyList()
    return current.values.filter { it.key !in previous } to (current.keys + retained)
}

/** Checks the garden in the background while phone notifications, the widget or the pot news in the status bar need it. */
class CareCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val context = applicationContext
        val news = LiveIslandNotifications.watching(context)
        if (!CareNotifications.enabled(context) && !CareWidget.active(context) && !news) {
            if (LiveIslandNotifications.WORK in tags) WorkManager.getInstance(context).cancelUniqueWork(LiveIslandNotifications.WORK)
            return Result.success()
        }
        val config = BackendConfig(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_ANON_KEY, allowEmulatorHost = BuildConfig.DEBUG)
        val api = AgroApi(config, SessionStore(context, config.url))
        try {
            if (!api.resume()) {  // signed out: nothing to watch
                if (news) LiveIslandNotifications.cancel(context)
                return Result.success()
            }
            val kinds = api.rpc("my_alert_preferences").optJSONArray("kinds")
                ?.let { list -> (0 until list.length()).map(list::getString).toSet() }.orEmpty()
            val overview = api.rpc("my_overview")
            val heat = if (news || "soil_hot" in kinds && CareNotifications.enabled(context)) fetchOptional {
                val snapshot = api.rpc("my_unit_overview")
                snapshot to parseOverviews(snapshot)
            }.getOrNull() else null
            synchronized(SessionStore.lock) {
                val account = api.session!!.email
                if (SessionStore(context, config.url).read()?.refreshToken != api.session?.refreshToken || !CareNotifications.enabled(context) && !CareWidget.active(context) && !news) return Result.success()
                parseCarePlants(overview)
                val cache = OverviewCache(java.io.File(context.filesDir, "care-cache"))
                val key = config.url + ":" + account
                val previous = cache.load(key)?.let { JSONObject(it.json) } ?: JSONObject()
                previous.put("care", overview)
                heat?.let { previous.put("readings", it.first) }
                cache.save(key, previous.toString(), cache.load(key)?.at ?: java.time.Instant.now())
                CareWidget.refresh(context)
                if (news) LiveIslandNotifications.notifyBackgroundChanges(context, previous)
                if (CareNotifications.enabled(context)) {
                    CareNotifications.notifyChanges(context, overview, kinds, heat?.second)
                    CareNotifications.markChecked(context)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            // Offline the last reading keeps ageing, so the status bar must say how old it is.
            if (news) SessionStore(context, config.url).read()?.let { session ->
                OverviewCache(java.io.File(context.filesDir, "care-cache")).load(config.url + ":" + session.email)
                    ?.let { LiveIslandNotifications.notifyBackgroundChanges(context, JSONObject(it.json)) }
            }
            val transient = error is java.io.IOException || error is ApiFailure && (error.status in setOf(408, 429) || error.status in 500..599)
            return if (transient && runAttemptCount < 3) Result.retry() else Result.failure()
        }
        return Result.success()
    }
}

internal object CareNotifications {
    private const val PREFS = "care-notifications"
    private const val WORK = "care-check"
    const val MANUAL = "care-check-now"
    internal const val CHANNEL = "perawatan"
    fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean("enabled", false)
    fun seen(context: Context): Set<String> = prefs(context).getStringSet("seen", null).orEmpty().toSet()
    fun remember(context: Context, keys: Set<String>) = prefs(context).edit { putStringSet("seen", keys) }

    fun lastCheck(context: Context): java.time.Instant? = prefs(context).getLong("checked_at", 0L)
        .takeIf { it > 0 }?.let(java.time.Instant::ofEpochMilli)
    fun markChecked(context: Context) = prefs(context).edit { putLong("checked_at", System.currentTimeMillis()) }

    fun allowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun settingsIntent(context: Context): Intent {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channelBlocked = manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        return Intent(if (channelBlocked) android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS else android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL)
    }

    fun checkNow(context: Context) {
        val request = androidx.work.OneTimeWorkRequestBuilder<CareCheckWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork(MANUAL, androidx.work.ExistingWorkPolicy.KEEP, request)
    }

    fun notifyChanges(context: Context, overview: JSONObject, kinds: Set<String>, readings: List<Overview>? = null) {
        val previous = seen(context)
        val (notices, current) = noticesFor(previous, overview, kinds, readings)
        val manager = NotificationManagerCompat.from(context)
        (previous - current).forEach { manager.cancel(it, 0) }
        val delivered = previous.intersect(current).toMutableSet()
        notices.forEach { if (post(context, it)) delivered.add(it.key) }
        remember(context, delivered)
    }

    fun setEnabled(context: Context, on: Boolean) = synchronized(SessionStore.lock) {
        val wasEnabled = enabled(context)
        prefs(context).edit { putBoolean("enabled", on); if (!on) { remove("seen"); remove("checked_at") } }
        if (!on) {
            // The pot news in the status bar has its own switch.
            context.getSystemService(NotificationManager::class.java).run {
                activeNotifications.filter { it.id != LiveIslandNotifications.NOTIFICATION_ID }.forEach { cancel(it.tag, it.id) }
            }
            if (wasEnabled) {
                val work = WorkManager.getInstance(context)
                work.cancelUniqueWork(WORK)
                work.cancelUniqueWork(MANUAL)
            }
            return@synchronized
        }
        val work = WorkManager.getInstance(context)
        val request = PeriodicWorkRequestBuilder<CareCheckWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private fun post(context: Context, notice: Notice): Boolean {
        if (!allowed(context)) return false
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Perawatan tanaman", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0,
            Intent(context, MainActivity::class.java).setAction(OPEN_CARE + notice.unitId).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return try {
            NotificationManagerCompat.from(context).notify(notice.key, 0, NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_agro_note).setContentTitle(notice.title).setContentText(notice.body)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(open).setAutoCancel(true).build())
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
