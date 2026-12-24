package id.smartagro.app

import android.Manifest
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toArgb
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
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/*
 * 100 % native, event-driven system Island notifications:
 * - Android 16 Live Updates (Notification.ProgressStyle + setShortCriticalText + promoted ongoing + setTimeoutAfter)
 *   works automatically across HyperOS 3 (HyperIsland), Samsung One UI 8 (Now Bar), OPPO ColorOS 16 (Live Alerts),
 *   vivo OriginOS 6 (Origin Island), and Pixel / AOSP Android 16, with clean fallback on Android 8-15.
 * - Zero fake in-app camera pill overlay, zero background status-bar clutter when calm.
 * - Appears ONLY when a fresh care event arrives (or on explicit preview), then auto-dismisses via setTimeoutAfter.
 */

internal const val ARRIVAL_RIPPLE_COOLDOWN_MS = 15_000L

internal fun shouldPlayArrivalRipple(
    previousActive: Set<Pair<String, IslandKind>>,
    currentActive: Set<Pair<String, IslandKind>>,
    elapsedSinceLastMs: Long = ARRIVAL_RIPPLE_COOLDOWN_MS,
): Boolean {
    val newlyArrived = currentActive - previousActive
    return previousActive.isEmpty() && newlyArrived.size == 1 && elapsedSinceLastMs >= ARRIVAL_RIPPLE_COOLDOWN_MS
}

/** Handles quick dismiss right from the native OS Island / notification card without opening the app. */
class IslandActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == LiveIslandNotifications.ACTION_DISMISS) {
            LiveIslandNotifications.cancel(context)
        }
    }
}

internal fun waterLinkUnit(intent: Intent): String? = intent.action
    ?.takeIf { it.startsWith(LiveIslandNotifications.WATER_CARE_PREFIX) }
    ?.removePrefix(LiveIslandNotifications.WATER_CARE_PREFIX)
    ?.takeIf { it.isNotBlank() && it.length <= 36 && it.none(Char::isISOControl) }

internal object LiveIslandNotifications {
    internal const val CHANNEL = "kabar-langsung-v2"
    internal const val NOTIFICATION_ID = 4102
    internal const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    internal const val EXTRA_MIUI_FOCUS_PARAM = "miui.focus.param"
    internal const val ACTION_DISMISS = "id.smartagro.app.ISLAND_DISMISS"
    internal const val WATER_CARE_PREFIX = "id.smartagro.app.WATER_CARE."
    internal const val WORK = "kabar-check"
    internal const val FOREGROUND_TIMEOUT_MS = 8_000L
    internal const val BACKGROUND_TIMEOUT_MS = 25_000L
    internal const val PREVIEW_TIMEOUT_MS = 10_000L
    private const val OPEN_CARE_PREFIX = "id.smartagro.app.OPEN_CARE."
    private const val PREFS = "island-events"
    private const val KEY_SEEN = "seen-alerts"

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
     * Uses `enableFloat = true` + `timeout` so HyperOS pops the native capsule on events (outside & inside app)
     * and clears it automatically without cluttering the status bar when idle.
     */
    internal fun buildHyperOsFocusParam(news: IslandNews, timeoutMs: Long = BACKGROUND_TIMEOUT_MS): String {
        val summary = buildSummaryLine(news)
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
            .put("enableFloat", true)
            .put("timeout", timeoutMs)
            // Lock screen / AOD privacy: never expose pot names while locked.
            .put("aodTitle", chip)
            .put("ticker", "Kabar pot")
            .put("param_island", island)
        news.moisture?.let { m ->
            paramV2.put("progressInfo", JSONObject()
                .put("progress", m.roundToInt().coerceIn(0, 100))
                .put("colorProgress", when (news.kind) {
                    IslandKind.Water, IslandKind.Hot, IslandKind.Power -> "#8A5A12"
                    IslandKind.Wet -> "#2E6E84"
                    else -> "#2F5A3C"
                }))
        }
        return JSONObject().put("param_v2", paramV2).toString()
    }

    /** One short line that fits. How many other pots have news is said when the notification is opened out. */
    private fun buildSummaryLine(news: IslandNews): String {
        val reading = news.value.takeIf { it.isNotBlank() && it != "–" && it != "—" }
        return if (reading != null) "${news.headline} · $reading" else news.headline
    }

    private fun plantBitmap(context: Context, news: IslandNews): Bitmap? = runCatching {
        val resId = PotArt.of(news.speciesId).closed
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(context.resources, resId, opts)
        val maxSide = maxOf(opts.outWidth, opts.outHeight)
        val sample = if (maxSide > 256) (maxSide / 192).coerceAtLeast(1) else 1
        BitmapFactory.decodeResource(context.resources, resId, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    internal fun buildNotification(
        context: Context,
        news: IslandNews,
        extraCount: Int = 0,
        hyperOs: Boolean = isHyperOs(),
        timeoutMs: Long = BACKGROUND_TIMEOUT_MS,
        quiet: Boolean = false,
    ): Notification {
        val summary = buildSummaryLine(news)
        val detail = if (extraCount > 0) "${news.spoken}. Ada $extraCount kabar pot lain." else news.spoken
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java)
                .setAction(OPEN_CARE_PREFIX + news.unit.id)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val water = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID + 1,
            Intent(context, MainActivity::class.java)
                .setAction(WATER_CARE_PREFIX + news.unit.id)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val dismiss = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID + 2,
            Intent(context, IslandActionReceiver::class.java).setAction(ACTION_DISMISS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val art = plantBitmap(context, news)
        val accent = when (news.kind) {
            IslandKind.Water, IslandKind.Hot, IslandKind.Power -> LightPalette.dryInk.toArgb()
            IslandKind.Wet -> LightPalette.wetInk.toArgb()
            else -> LightPalette.tint.toArgb()
        }
        // Lock screen privacy: only "Tane · Kabar pot" until unlocked.
        val locked = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_agro_note)
            .setContentTitle("Tane")
            .setContentText("Kabar pot")
            .build()

        val notification = if (Build.VERSION.SDK_INT >= 36) {
            // Android 16 official Live Updates: ProgressStyle (3-zone moisture bar + tracker) when moisture exists,
            // BigTextStyle otherwise; promoted ongoing + setTimeoutAfter so it pops in HyperIsland/Now Bar/Live Alerts
            // and vanishes automatically when done.
            val ref = referenceFor(news.speciesId)
            val style: Notification.Style = news.moisture?.let { m ->
                val low = (ref?.low?.roundToInt() ?: 35).coerceIn(10, 80)
                val wet = (ref?.wet?.roundToInt() ?: 80).coerceIn(low + 5, 95)
                Notification.ProgressStyle()
                    .setStyledByProgress(false)
                    .setProgress(m.roundToInt().coerceIn(0, 100))
                    .setProgressTrackerIcon(Icon.createWithResource(context, R.drawable.ic_agro_mono))
                    .setProgressSegments(listOf(
                        Notification.ProgressStyle.Segment(low).setColor(LightPalette.dryInk.toArgb()),
                        Notification.ProgressStyle.Segment(wet - low).setColor(LightPalette.tint.toArgb()),
                        Notification.ProgressStyle.Segment(100 - wet).setColor(LightPalette.wetInk.toArgb()),
                    ))
            } ?: Notification.BigTextStyle().bigText(detail)

            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_agro_note)
                .apply { if (art != null) setLargeIcon(art) }
                .setColor(accent)
                .setContentTitle(news.unit.name)
                .setContentText(summary)
                .setShortCriticalText(shortChipText(news))
                .setOngoing(true)
                .setTimeoutAfter(timeoutMs)
                .apply { if (quiet) setGroup("dibuka").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY) }
                .setCategory(Notification.CATEGORY_STATUS)
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setPublicVersion(locked)
                .setContentIntent(open)
                .setStyle(style)
                .apply {
                    if (news.kind == IslandKind.Water) {
                        addAction(Notification.Action.Builder(null, "Sudah disiram", water).build())
                    } else {
                        addAction(Notification.Action.Builder(null, "Buka pot", open).build())
                    }
                    addAction(Notification.Action.Builder(null, "Tutup", dismiss).build())
                }
                .build()
                .apply { extras.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) }
        } else {
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_agro_note)
                .apply { if (art != null) setLargeIcon(art) }
                .setColor(accent)
                .setContentTitle(news.unit.name)
                .setContentText(summary)
                .setAutoCancel(true)
                .setTimeoutAfter(timeoutMs)
                .setSilent(quiet)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(locked)
                .setContentIntent(open)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                .apply {
                    if (news.kind == IslandKind.Water) addAction(0, "Sudah disiram", water)
                    else addAction(0, "Buka pot", open)
                    addAction(0, "Tutup", dismiss)
                }
                .build()
        }
        if (hyperOs) {
            notification.extras.putString(EXTRA_MIUI_FOCUS_PARAM, buildHyperOsFocusParam(news, timeoutMs))
        }
        return notification
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        // Clean up the old always-on low-priority channel once so users only see one Tane island channel.
        runCatching { manager.deleteNotificationChannel("kabar-langsung") }
        if (manager.getNotificationChannel(CHANNEL) != null) return
        val channel = NotificationChannel(CHANNEL, "Kabar pot di bilah atas", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Kabar pot yang muncul di island saat ada kejadian baru"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    /** True when the user enabled background island alerts (used by CareCheckWorker to keep watching). */
    fun watching(context: Context): Boolean = Appearance.island && hasPermission(context)

    fun watch(context: Context) {
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK, ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CareCheckWorker>(30, TimeUnit.MINUTES)
                    .setInitialDelay(30, TimeUnit.MINUTES)
                    .addTag(WORK)
                    .build(),
            )
        }
    }

    /** Posts a single event-driven native OS Island notification that auto-dismisses after [timeoutMs]. [quiet]: no banner drops over the app. */
    fun notifyEvent(context: Context, items: List<IslandNews>, timeoutMs: Long = FOREGROUND_TIMEOUT_MS, quiet: Boolean = false) {
        if (!Appearance.island || items.isEmpty()) return
        ensureChannel(context)
        if (!hasPermission(context)) return
        val lead = items.first()
        val extraCount = items.drop(1).count { it.announce }
        val notification = buildNotification(context, lead, extraCount, timeoutMs = timeoutMs, quiet = quiet)
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked between check and notify; stay silent.
        }
    }

    /** Lets the user test the real native OS Island card right from Akun › Tampilan. */
    fun notifyPreview(context: Context, state: AppState, now: Instant = Instant.now()): Boolean {
        ensureChannel(context)
        if (!hasPermission(context)) return false
        val items = islandItems(state, now)
        val preview = items.firstOrNull() ?: IslandNews(
            unit = PlantUnit("contoh-island", "Cabai teras", "cabai", "Teras", "Teras", null),
            care = PotCare(Attention.NeedsWater, false),
            kind = IslandKind.Water,
            words = "Perlu air",
            value = "31%",
            spoken = "Cabai teras, Perlu air, Kelembapan 31 persen",
            speciesId = 1,
            day = 45,
            moisture = 31.0,
        )
        val notification = buildNotification(context, preview, extraCount = (items.size - 1).coerceAtLeast(0), timeoutMs = PREVIEW_TIMEOUT_MS)
        return try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /** Called by CareCheckWorker in the background: posts ONLY when a brand-new alert appears; stays silent when calm. */
    fun notifyBackgroundChanges(context: Context, saved: JSONObject, now: Instant = Instant.now()) {
        val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        if (process.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) return
        if (!watching(context)) return
        runCatching { AppState().withCached(saved) }.onSuccess { garden ->
            notifyBackgroundChanges(context, garden, now)
        }
    }

    internal fun notifyBackgroundChanges(context: Context, garden: AppState, now: Instant = Instant.now()) {
        val items = islandItems(garden, now)
        val alerts = items.filter { it.announce }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getStringSet(KEY_SEEN, emptySet()).orEmpty()
        val current = alerts.map { "${it.unit.id}:${it.kind.name}" }.toSet()
        prefs.edit().putStringSet(KEY_SEEN, current).apply()
        val fresh = alerts.filter { "${it.unit.id}:${it.kind.name}" !in previous }
        if (fresh.isNotEmpty()) {
            notifyEvent(context, fresh + alerts.filterNot { it in fresh }, timeoutMs = BACKGROUND_TIMEOUT_MS)
        }
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }
}

/**
 * Event-driven bridge between garden state and the native OS Island (HyperIsland / Now Bar / Live Alerts / Live Updates).
 * Posts NOTHING while idle; only pops a self-expiring native OS Island + single gentle PageRipple when a fresh alert arrives.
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

    val watch = active && enabled && !state.demo && items.isNotEmpty()
    LaunchedEffect(watch) { if (watch) LiveIslandNotifications.watch(context) }

    LaunchedEffect(active, enabled) {
        if (!active || !enabled) LiveIslandNotifications.cancel(context)
    }

    val statusTop = with(density) { WindowInsets.statusBars.getTop(this).toFloat() }
    val currentActive = remember(items) { items.filter { it.announce }.map { it.key }.toSet() }
    val known = remember(currentActive, held) { currentActive + held }
    var initialized by remember(state.email, state.demo) { mutableStateOf(false) }
    var seen by remember(state.email, state.demo) { mutableStateOf(emptySet<Pair<String, IslandKind>>()) }
    var lastRippleMs by remember(state.email, state.demo) { mutableLongStateOf(0L) }

    LaunchedEffect(active, enabled, known) {
        if (!active || !enabled) {
            initialized = false
            seen = emptySet()
            return@LaunchedEffect
        }
        if (!initialized) {
            // Opening the app stays calm: seed baseline without popping an island or ripple.
            initialized = true
            seen = known
            return@LaunchedEffect
        }
        val newlyArrived = currentActive - seen
        if (newlyArrived.isNotEmpty()) {
            val freshItems = items.filter { it.key in newlyArrived } + items.filter { it.announce && it.key !in newlyArrived }
            LiveIslandNotifications.notifyEvent(context, freshItems, timeoutMs = LiveIslandNotifications.FOREGROUND_TIMEOUT_MS,
                // Hari ini shows the pots themselves: a banner there would only cover the name it speaks of.
                quiet = state.screen == Screen.Products)
            val nowMs = android.os.SystemClock.elapsedRealtime()
            val prevActive = seen.filterTo(HashSet()) { it !in held }
            if (!still && shouldPlayArrivalRipple(prevActive, currentActive, nowMs - lastRippleMs)) {
                lastRippleMs = nowMs
                if (ripple?.supported == true) launch { ripple.play(Offset(view.width / 2f, statusTop + 24f)) }
                launch { delay(PageRipple.IN.toLong()); UiSounds.play(context, UiSounds.Cue.Ripple) }
            }
        }
        seen = known
    }
}

/** First-entry consent sheet asking the user whether to allow native event-driven OS Island notifications. */
@Composable
internal fun LiveIslandPermissionPrompt(onDone: () -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Appearance.markIslandPromptAnswered(context, true)
        Appearance.setIsland(context, granted)
        onDone()
    }
    AgroSheet("Kabar pot di bilah atas", onDismiss = {
        Appearance.markIslandPromptAnswered(context, true)
        onDone()
    }) {
        Footnote(
            "Tane dapat memunculkan kabar di island HP saat pot perlu perhatian, lalu menutup otomatis. " +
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
