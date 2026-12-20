package id.smartagro.app

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/*
 * Always-active native system status notification (Android 16 Live Updates + Xiaomi HyperOS HyperIsland extras).
 * Replaces the fake in-app camera pill overlay: System UI aligns and sizes the capsule around the camera automatically.
 * PageRipple plays ONCE only when a single fresh alert arrives from a quiet state — never on bursts, consecutive alerts,
 * dismissals, or non-notification actions.
 */

internal const val ARRIVAL_RIPPLE_COOLDOWN_MS = 15_000L

/**
 * Plays the special gather+ripple effect strictly once when ONE brand-new alert arrives from a quiet state.
 * Never fires on consecutive/burst arrivals, dismissals/deletions, or within [ARRIVAL_RIPPLE_COOLDOWN_MS] of the last one.
 */
internal fun shouldPlayArrivalRipple(
    previousActive: Set<Pair<String, IslandKind>>,
    currentActive: Set<Pair<String, IslandKind>>,
    elapsedSinceLastMs: Long = ARRIVAL_RIPPLE_COOLDOWN_MS,
): Boolean {
    val newlyArrived = currentActive - previousActive
    return previousActive.isEmpty() && newlyArrived.size == 1 && elapsedSinceLastMs >= ARRIVAL_RIPPLE_COOLDOWN_MS
}

internal object LiveIslandNotifications {
    internal const val CHANNEL = "kabar-langsung"
    internal const val NOTIFICATION_ID = 4102
    internal const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    internal const val EXTRA_MIUI_FOCUS_PARAM = "miui.focus.param"
    /** Background refresh of the pot news. It has no network rule: offline it still updates the age of the reading. */
    internal const val WORK = "kabar-check"
    private const val EXTRA_PIN = "tane.pin"
    private const val EXTRA_NOTED_UNIT = "tane.noted_unit"
    private const val EXTRA_NOTED_AT = "tane.noted_at"
    private const val OPEN_CARE_PREFIX = "id.smartagro.app.OPEN_CARE."

    fun isHyperOs(manufacturer: String = Build.MANUFACTURER, brand: String = Build.BRAND): Boolean {
        val m = manufacturer.lowercase()
        val b = brand.lowercase()
        return m in setOf("xiaomi", "redmi", "poco") || b in setOf("xiaomi", "redmi", "poco")
    }

    fun hasPermission(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val runtimeOk = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return runtimeOk && manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun canPostPromoted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching { manager.canPostPromotedNotifications() }.getOrDefault(false)
    }

    fun settingsIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= 36) {
            val promoted = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            if (promoted.resolveActivity(context.packageManager) != null) return promoted
        }
        return Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    }

    /** Compact <= 7 char label for Android 16 status-bar chip / HyperIsland compact pill. */
    internal fun shortChipText(news: IslandNews): String {
        val v = news.value.trim()
        if (v.isNotEmpty() && v != "–" && v != "—" && v.length <= 7) return v
        return when (news.kind) {
            IslandKind.Water -> "Siram"
            IslandKind.Hot -> "Panas"
            IslandKind.Power -> "Daya"
            IslandKind.Stale -> "Tunda"
            IslandKind.Wet -> "Basah"
            IslandKind.Saved -> "✓"
            IslandKind.Status -> "Aman"
        }
    }

    /**
     * Xiaomi HyperOS HyperIsland / Focus Notification payload (`miui.focus.param`).
     * Safely ignored on non-Xiaomi devices; pairs with Android 16 Live Updates on HyperOS 3.
     */
    internal fun buildHyperOsFocusParam(news: IslandNews, extraCount: Int = 0): String {
        val summary = buildSummaryLine(news, extraCount)
        val chip = shortChipText(news)
        val left = JSONObject()
            .put("type", 1)
            .put("title", news.unit.name)
            .put("content", summary)
        val right = JSONObject()
            .put("title", chip)
        val bigArea = JSONObject()
            .put("imageTextInfoLeft", left)
            .put("textInfo", right)
        val smallArea = JSONObject()
            .put("textInfo", JSONObject().put("title", chip))
        val island = JSONObject()
            .put("islandProperty", 1)
            .put("bigIslandArea", bigArea)
            .put("smallIslandArea", smallArea)
        val paramV2 = JSONObject()
            .put("protocol", 1)
            .put("updatable", true)
            .put("enableFloat", false)
            // The always-on display and ticker show on a locked phone: no pot name there, like the public version below.
            .put("aodTitle", chip)
            .put("ticker", "Kabar pot")
            .put("param_island", island)
        return JSONObject().put("param_v2", paramV2).toString()
    }

    private fun buildSummaryLine(news: IslandNews, extraCount: Int): String {
        val reading = news.value.takeIf { it.isNotBlank() && it != "–" && it != "—" }
        val base = if (reading != null) "${news.headline} · $reading" else news.headline
        return if (extraCount > 0) "$base (+$extraCount lainnya)" else base
    }

    internal fun buildNotification(
        context: Context,
        news: IslandNews,
        extraCount: Int = 0,
        hyperOs: Boolean = isHyperOs(),
    ): Notification {
        val summary = buildSummaryLine(news, extraCount)
        val detail = if (extraCount > 0) "${news.spoken}. Ada $extraCount kabar pot lain." else news.spoken
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java)
                .setAction(OPEN_CARE_PREFIX + news.unit.id)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Lock screen: only "Tane · Kabar pot" until unlocked, as care notifications do (pot names stay private).
        val locked = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_agro_mono)
            .setContentTitle("Tane").setContentText("Kabar pot").build()
        val notification = if (Build.VERSION.SDK_INT >= 36) {
            // Android 16 official Live Updates: ongoing + promoted + short critical text + BigTextStyle (no RemoteViews/colorized).
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_agro_mono)
                .setContentTitle(news.unit.name)
                .setContentText(summary)
                .setShortCriticalText(shortChipText(news))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(locked)
                .setContentIntent(open)
                .setStyle(Notification.BigTextStyle().bigText(detail))
                .build()
                .apply { extras.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) }
        } else {
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_agro_mono)
                .setContentTitle(news.unit.name)
                .setContentText(summary)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(locked)
                .setContentIntent(open)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                .build()
        }
        if (hyperOs) {
            notification.extras.putString(EXTRA_MIUI_FOCUS_PARAM, buildHyperOsFocusParam(news, extraCount))
        }
        return notification
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(CHANNEL, "Kabar pot aktif", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Kabar pot yang selalu terlihat di bagian atas HP"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    /** What a signed-in account's news carries between runs; null for practice news or when the owner swiped it away. */
    private fun shown(context: Context): Bundle? = context.getSystemService(NotificationManager::class.java)?.activeNotifications
        ?.firstOrNull { it.id == NOTIFICATION_ID }?.notification?.extras?.takeIf { it.containsKey(EXTRA_PIN) }

    fun watching(context: Context): Boolean = shown(context) != null

    /** Keeps the news true after the app is closed. The worker removes itself once there is no news to keep. */
    fun watch(context: Context) {
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CareCheckWorker>(30, TimeUnit.MINUTES).setInitialDelay(30, TimeUnit.MINUTES).addTag(WORK).build())
        }
    }

    fun refresh(context: Context, saved: JSONObject) {
        val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        if (process.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) return  // the open app is fresher
        runCatching { AppState().withCached(saved) }.onSuccess { refresh(context, it, Instant.now()) }
    }

    internal fun refresh(context: Context, garden: AppState, now: Instant) {
        val extras = shown(context) ?: return
        val noted = extras.getString(EXTRA_NOTED_UNIT)
            ?.let { PendingCare(it, "watering", Instant.ofEpochMilli(extras.getLong(EXTRA_NOTED_AT)), null) }
            ?.takeIf { Duration.between(it.at, now).toHours() < 3 }
        val state = garden.copy(islandUnitId = extras.getString(EXTRA_PIN)?.ifEmpty { null }, pendingCare = noted)
        sync(context, islandItems(state, now), state)
    }

    fun sync(context: Context, items: List<IslandNews>, state: AppState? = null) {
        if (!Appearance.island || items.isEmpty()) {
            cancel(context)
            return
        }
        ensureChannel(context)
        if (!hasPermission(context)) return
        val lead = items.first()
        val extraCount = items.drop(1).count { it.announce }
        val notification = buildNotification(context, lead, extraCount)
        if (state != null && !state.demo) notification.extras.run {
            putString(EXTRA_PIN, state.islandUnitId.orEmpty())
            val noted = state.pendingCare?.takeIf { it.kind == "watering" }?.let { it.unitId to it.at }
                ?: state.careJournal.filter { it.kind == "watering" }.maxByOrNull { it.observedAt }?.let { it.unitId to it.observedAt }
            noted?.let { (unit, at) -> putString(EXTRA_NOTED_UNIT, unit); putLong(EXTRA_NOTED_AT, at.toEpochMilli()) }
        }
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked between check and notify; stay silent.
        }
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }
}

/**
 * Keeps the always-active native system status notification synced with the garden state, and triggers
 * [PageRipple.play] strictly once when a single fresh alert arrives (never on bursts, consecutive alerts, or dismissals).
 */
@Composable
internal fun LiveIslandBridge(state: AppState, active: Boolean) {
    val context = LocalContext.current
    val view = LocalView.current
    val density = LocalDensity.current
    val still = LocalReducedMotion.current
    val ripple = LocalPageRipple.current
    val enabled = Appearance.island

    val now = rememberNow()
    val items = remember(state, now, active) { if (active) islandItems(state, now) else emptyList() }
    val held = remember(state, now, active) { if (active) wateringHeld(state, now) else emptySet() }

    LaunchedEffect(active, enabled, items) {
        if (active && enabled && items.isNotEmpty()) LiveIslandNotifications.sync(context, items, state)
        else LiveIslandNotifications.cancel(context)
    }

    val watch = active && enabled && !state.demo && items.isNotEmpty()
    LaunchedEffect(watch) { if (watch) LiveIslandNotifications.watch(context) }

    DisposableEffect(active) {
        onDispose { if (!active) LiveIslandNotifications.cancel(context) }
    }

    if (!active || items.isEmpty()) return
    val statusBarCenterY = with(density) { WindowInsets.statusBars.getTop(this) / 2f }.coerceAtLeast(1f)
    key(state.email, state.demo, state.islandUnitId) {
        val currentActive = remember(items) { items.filter { it.announce }.map { it.key }.toSet() }
        val known = currentActive + held
        var previous by remember { mutableStateOf(known) }
        var lastPlayedAt by remember { mutableLongStateOf(0L) }
        LaunchedEffect(currentActive, enabled, still) {
            val nowMs = System.currentTimeMillis()
            val elapsed = if (lastPlayedAt == 0L) ARRIVAL_RIPPLE_COOLDOWN_MS else (nowMs - lastPlayedAt)
            if (enabled && !still && shouldPlayArrivalRipple(previous, currentActive, elapsed)) {
                lastPlayedAt = nowMs
                if (ripple?.supported == true) launch { ripple.play(Offset(view.width / 2f, statusBarCenterY)) }
                launch { delay(PageRipple.IN.toLong()); UiSounds.play(context, UiSounds.Cue.Ripple) }
            }
            previous = known
        }
    }
}

/** First-entry consent sheet asking the user whether to enable the always-active status bar / HyperIsland notification. */
@Composable
internal fun LiveIslandPermissionPrompt(onDone: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Appearance.markIslandPromptAnswered(context, true)
        Appearance.setIsland(context, granted)
        onDone()
    }
    AgroSheet("Notifikasi aktif di bilah atas", onDismiss = {
        Appearance.markIslandPromptAnswered(context, true)
        onDone()
    }) {
        Footnote(
            "Tane bisa menampilkan kabar pot di bagian atas HP, di sekitar kamera. " +
                "Anda dapat mengubahnya kapan saja di Akun › Tampilan.",
        )
        PrimaryButton(
            "Izinkan",
            {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    Appearance.markIslandPromptAnswered(context, true)
                    Appearance.setIsland(context, true)
                    if (!LiveIslandNotifications.hasPermission(context)) {
                        context.startActivity(LiveIslandNotifications.settingsIntent(context))
                    }
                    onDone()
                }
            },
            Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp).fillMaxWidth(),
        )
        PlainButton(
            "Nanti saja",
            {
                Appearance.markIslandPromptAnswered(context, true)
                Appearance.setIsland(context, false)
                onDone()
            },
            Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp).fillMaxWidth(),
        )
    }
}
