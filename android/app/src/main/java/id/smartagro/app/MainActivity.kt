package id.smartagro.app

import androidx.compose.animation.core.animateFloatAsState
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableStateOf
import android.os.Build
import android.os.Bundle
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CancellationException
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val WEB = "https://smart-agro-demo.pages.dev/"
private val timeFormat = DateTimeFormatter.ofPattern("dd MMM, HH:mm", Locale.forLanguageTag("id-ID")).withZone(ZoneId.systemDefault())
internal fun time(at: Instant?) = at?.let(timeFormat::format) ?: "Belum ada bacaan"
internal fun number(value: Double?) = value?.let { String.format(Locale.forLanguageTag("id-ID"), "%.1f", it) } ?: "\u2014"

class MainActivity : ComponentActivity() {
    private val model: AgroViewModel by viewModels()
    private var incomingCareUnit by mutableStateOf<String?>(null)
    private var incomingWaterUnit by mutableStateOf<String?>(null)
    private var incomingSerial by mutableStateOf<String?>(null)
    private var incomingLinkVersion by mutableIntStateOf(0)
    private var handoff by mutableStateOf<LaunchHandoff?>(null)
    private var launchFinished = false
    private val mark = MarkTarget()
    override fun onStart() { super.onStart(); model.refreshOnReturn() }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingCareUnit = careLinkUnit(intent)
        incomingWaterUnit = waterLinkUnit(intent)
        if (incomingWaterUnit != null) LiveIslandNotifications.cancel(this)
        incomingSerial = productLinkSerial(intent.dataString)
        incomingLinkVersion++
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        runCatching { UiSounds.preload(this) }
        val legacyCodes = java.io.File(cacheDir, "shared/smart-agro-recovery-codes.txt")
        if (legacyCodes.exists()) {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", legacyCodes)
            revokeUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            legacyCodes.delete()
        }
        incomingCareUnit = if (savedInstanceState == null) careLinkUnit(intent) else savedInstanceState.getString("care-unit")
        incomingWaterUnit = if (savedInstanceState == null) waterLinkUnit(intent) else savedInstanceState.getString("water-unit")
        if (incomingWaterUnit != null) LiveIslandNotifications.cancel(this)
        incomingSerial = savedInstanceState?.getString("product-link-serial") ?: productLinkSerial(intent.dataString)
        enableEdgeToEdge()
        kotlin.concurrent.thread { MascotArt.warm(resources) }
        Appearance.load(this)
        // Do NOT block Android's OnPreDrawListener with setKeepOnScreenCondition: AppLaunchLoading already covers the
        // full screen and waits smoothly for !model.restoringSession before lifting its curtain, eliminating any async
        // pre-draw splash deadlock on first launch.
        if (savedInstanceState == null && !reducedMotionEnabled(this)) mark.flying = true
        if (savedInstanceState == null) splash.setOnExitAnimationListener { provider ->
            var removed = false
            val removeOnce = {
                if (!removed) {
                    removed = true
                    runCatching { provider.remove() }
                    mark.curtainUp = true
                }
            }
            val icon = runCatching { provider.iconView }.getOrNull()
            val w = icon?.width?.toFloat() ?: 0f
            val h = icon?.height?.toFloat() ?: 0f
            if (launchFinished || icon == null || w <= 0f || h <= 0f || reducedMotionEnabled(this)) {
                removeOnce(); mark.flying = false; return@setOnExitAnimationListener
            }
            val at = IntArray(2).also(icon::getLocationInWindow)
            val f = splashSprout
            // Tight failsafe: Android's system SplashScreenView can never linger more than 350 ms over the app.
            provider.view.postDelayed({ removeOnce() }, 350L)
            handoff = LaunchHandoff(
                Rect(at[0] + f.left * w, at[1] + f.top * h, at[0] + f.right * w, at[1] + f.bottom * h),
                release = removeOnce,
                gone = { removed || !provider.view.isAttachedToWindow },
            )
        } else { launchFinished = true; mark.curtainUp = true }
        // Held through sign-in (and rotation) until handled, then dropped so a later rotation does not reopen Produk.
        setContent {
            val target = incomingCareUnit
            val waterTarget = incomingWaterUnit
            if (target != null || waterTarget != null) {
                // Wait for cold start or a return refresh to finish. Never carry an old tap across sign-in.
                val pending = model.restoringSession || model.state.busy
                LaunchedEffect(target, waterTarget, pending, incomingLinkVersion) {
                    if (!pending) {
                        val openId = waterTarget ?: target
                        val shouldWater = waterTarget != null
                        incomingCareUnit = null
                        incomingWaterUnit = null
                        if (incomingSerial == null && model.signedIn && openId != null) {
                            careDestination(model.state, openId)?.let { unit ->
                                model.openUnit(unit)
                                if (shouldWater) model.recordCareWithUndo(unit.id, "watering", null)
                            }
                        }
                    }
                }
            }
            SmartAgroApp(
                model, incomingSerial, incomingLinkVersion, mark, handoff,
                onHandoffDone = { launchFinished = true; handoff?.release(); handoff = null },
                onLinkHandled = { incomingSerial = null },
            )
        }
    }
    override fun onDestroy() {
        handoff?.release()
        super.onDestroy()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        incomingCareUnit?.let { outState.putString("care-unit", it) }
        incomingWaterUnit?.let { outState.putString("water-unit", it) }
        incomingSerial?.let { outState.putString("product-link-serial", it) }
        super.onSaveInstanceState(outState)
    }
}

internal fun productLinkSerial(raw: String?): String? = runCatching {
    val uri = java.net.URI(raw ?: return null)
    require(uri.scheme == "https" && uri.host == "live.smart-agro-demo.pages.dev" && uri.path == "/" && uri.port == -1 && uri.userInfo == null)
    parseProductScan(raw).serial
}.getOrNull()

/** How deep a screen sits, so a push slides in from the trailing edge and a pop slides back (iOS navigation stack). */
private fun depth(screen: Screen) = when (screen) {
    Screen.Login, Screen.Intro, Screen.DeletionPending -> 0
    Screen.Mfa, Screen.Products, Screen.History, Screen.Account -> 1
    else -> 2
}

private val tabs = listOf(
    TabItem("Hari ini", PhosphorPaths.Plant, PhosphorPaths.PlantFill),
    TabItem("Aktivitas", PhosphorPaths.Notebook, PhosphorPaths.NotebookFill),
    TabItem("Akun", PhosphorPaths.UserCircle, PhosphorPaths.UserCircleFill),
)
private val tabScreens = listOf(Screen.Products, Screen.History, Screen.Account)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
private fun SmartAgroApp(model: AgroViewModel, incomingSerial: String?, incomingLinkVersion: Int, markTarget: MarkTarget, handoff: LaunchHandoff?,
                         onHandoffDone: () -> Unit, onLinkHandled: () -> Unit) {
    val state = model.state
    val context = LocalContext.current
    val reduced = remember(context) { reducedMotionEnabled(context) }
    // A loading screen is on: at launch, and when a sign-in opens the garden.
    val signedOutNow = state.screen in listOf(Screen.Login, Screen.Mfa, Screen.DeletionPending)
    var entering by rememberSaveable { mutableStateOf(true) }
    var wasSignedOut by remember { mutableStateOf(signedOutNow) }
    var launchPending by remember { mutableStateOf(markTarget.flying && !reduced) }
    // Known in the same pass that signs in, so the garden is never drawn for a moment before its loading screen. The page
    // the visitor came from stays in place until the seedling covers it (covered); the garden is then built behind it.
    val opening = wasSignedOut && !signedOutNow && !reduced && !launchPending && handoff == null
    var covered by remember { mutableStateOf(false) }
    var uncovering by remember { mutableStateOf(false) }
    val holding = opening && !covered
    val signedOutState = remember { arrayOf(state) }
    if (signedOutNow) signedOutState[0] = state
    LaunchedEffect(signedOutNow, reduced) {
        if (signedOutNow) { wasSignedOut = true; covered = false } else if (wasSignedOut) {
            entering = true
            if (!opening) wasSignedOut = false
        }
    }
    LaunchedEffect(entering, markTarget.curtainUp, opening) {
        if (entering && markTarget.curtainUp && !opening) { delay(1600); entering = false }
    }
    // The tab bar's +: a short choice first, then the sheet or screen that does it.
    var addingSite by rememberSaveable { mutableStateOf(false) }
    var handledLink by remember { mutableStateOf<String?>(null) }
    var handledLinkVersion by remember { mutableIntStateOf(-1) }
    LaunchedEffect(incomingSerial, incomingLinkVersion, state.email, state.demo, state.screen) {
        if (incomingSerial != null && incomingLinkVersion != handledLinkVersion && state.email.isNotBlank() && !state.demo &&
            state.screen !in listOf(Screen.Login, Screen.Mfa, Screen.DeletionPending) && state.deletionScheduled == null) {
            handledLink = incomingSerial
            handledLinkVersion = incomingLinkVersion
            model.navigate(Screen.ManageProducts)
            onLinkHandled()
        }
    }
    // Night over the pot in view darkens its page and the bar with it, whatever the appearance; the pages that are read keep theirs.
    val withPots = state.screen == Screen.Products || state.screen == Screen.Dashboard
    var potNight by remember { mutableStateOf(false) }
    val dark = Appearance.dark(isSystemInDarkTheme()) || withPots && potNight
    var settledDark by remember { mutableStateOf(dark) }
    if (Appearance.before == null) settledDark = dark
    val visualDark = if (Appearance.overlayAlpha > 0.45f) settledDark else dark
    // Screenshots, screen recording and Recents thumbnail are blocked whenever a one-time code,
    // TOTP secret, recovery codes, or sealed claim inputs are on screen.
    val codeOnScreen = state.screen == Screen.Mfa ||
        // The practice wallet holds no code or account, so it can be captured; a signed-in wallet cannot.
        (state.screen == Screen.Rewards && !state.demo) ||
        (state.screen == Screen.Login && state.auth in listOf(AuthStep.SignupCode, AuthStep.ResetCode)) ||
        (state.screen == Screen.Security && (state.totpEnrollment != null || !state.generatedRecoveryCodes.isNullOrEmpty())) ||
        (state.screen == Screen.ManageProducts && (state.activeTransfer != null || state.activationChallenge != null || state.transferReauthProductId != null))
    DisposableEffect(codeOnScreen) {
        (context as? ComponentActivity)?.run {
            if (codeOnScreen) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!codeOnScreen)
        }
        onDispose { }
    }
    val haptics = rememberHaptics()
    LaunchedEffect(model) { model.saves.collect { haptics.success() } }
    val error = state.message.takeIf { state.messageIsError }
    var previousError by remember { mutableStateOf(error) }
    LaunchedEffect(error) {
        if (error != null && error != previousError) haptics.reject()
        previousError = error
    }
    val view = LocalView.current
    val overMedia = remember { androidx.compose.runtime.mutableStateOf(false) }
    val welcome = state.screen == Screen.Login   // terracotta in both appearances
    val terracotta = opening && !uncovering      // the same ground stays up while the garden is made ready
    val darkHeroTop = welcome || state.screen == Screen.Dashboard && overMedia.value
    SideEffect {
        (view.context as? android.app.Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !visualDark && !darkHeroTop && !terracotta
                isAppearanceLightNavigationBars = !visualDark && !(welcome && state.auth == AuthStep.Welcome) && !terracotta
            }
            window.decorView.setBackgroundColor((if (visualDark) DarkPalette.canvas else LightPalette.canvas).toArgb())
        }
    }
    // Google appears only when this build carries a client ID; otherwise the button could only fail.
    val google = if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isBlank()) null else ({ model.googleLogin(context) })
    // The pot last looked at lends its colour to every other screen. Read only when the shell enters or leaves the pots,
    // so swiping between pots does not repaint the whole app.
    val potPage = remember { arrayOf(Ground.Terakota) }
    val keepPage = remember { { ground: Ground, night: Boolean -> potPage[0] = ground; potNight = night } }
    val page = remember(withPots) { if (withPots) potPage[0] else potPage[0].reading }
    AgroTheme(dark, page) {
        val shellHaze = remember { HazeState() }
        val shellBackdrop = rememberShellBackdrop(palette.canvas)
        val practice = remember { PracticePanel() }
        val screenState = key(state.email, state.demo) { rememberSaveableStateHolder() }
        // Where the current screen came from, kept outside state: it changes only when the screen does.
        val route = remember { arrayOf(state.screen, state.screen) }
        val opened = remember { booleanArrayOf(false) }
        val detailOrigin = remember { mutableStateOf<Screen?>(null) }
        // A pot opened from Hari ini starts at its plant, where the card's plant lands; other trips keep the place in the list.
        LaunchedEffect(state.screen) { if (state.screen == Screen.Products) screenState.removeState(Screen.Dashboard.name) }
        val fadeDetail = remember { mutableStateOf(false) }
        // Nagi flies between intra-app seats (e.g. Intro -> Hari ini); Login -> Hari ini uses GardenOpening.
        val flight = remember { NagiFlight(launching = false) }
        val plan = remember { arrayOfNulls<String>(2) }
        fun seatOf(screen: Screen): String? = when {
            screen == Screen.Intro -> "intro"
            screen in tabScreens && state.units.isNotEmpty() -> "perch"
            screen == Screen.Products -> "brand"
            else -> null
        }
        if (route[0] != state.screen) {
            val from = seatOf(route[0])
            val to = seatOf(state.screen)
            if (state.screen == Screen.Dashboard) {
                detailOrigin.value = route[0]
                fadeDetail.value = false
            }
            route[1] = route[0]; route[0] = state.screen
            // Counted while composing, so the arriving screen's cards, composed in this same pass, wait for him.
            if (!reduced && from != null && to != null && from != to) { flight.plan++; plan[0] = from; plan[1] = to } else plan[0] = null
        }
        val density = LocalDensity.current.density
        LaunchedEffect(state.screen) {
            val from = plan[0] ?: return@LaunchedEffect
            val to = plan[1] ?: return@LaunchedEffect
            plan[0] = null
            flight.fly(from, to, density)
        }
        val navigation = remember { SeekableTransitionState(state.screen) }
        // Without animation the sign-in page stays until the garden is built; the bar must not appear on top of it meanwhile.
        val leavingSignIn = reduced && navigation.currentState in listOf(Screen.Login, Screen.Mfa, Screen.DeletionPending)
        val showTabs = !holding && !leavingSignIn && state.screen !in listOf(Screen.Dashboard, Screen.Recap, Screen.Login, Screen.Mfa, Screen.Intro, Screen.DeletionPending) && state.deletionScheduled == null
        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val showNagi = showTabs && state.units.isNotEmpty() &&
            state.screen in listOf(Screen.Products, Screen.History, Screen.Account, Screen.Garden)
        // At large text sizes a single line can sit directly behind Nagi's resting position.
        // Stop the scroll viewport above the bar (72 dp) and his silhouette, without moving the controls.
        val readingInset = if (showNagi && largeText()) navInset + 72.dp + 78.dp / NAGI_RATIO else 0.dp
        val mascotSubject = remember { mutableStateOf<String?>(null) }
        val nagiInterest = remember { NagiInterest() }
        // How far the open screen scrolled in its last frame, so the floating Nagi can sway with it (FloatingNagi.kt).
        val scrolled = remember { mutableFloatStateOf(0f) }
        val scrollWatch = remember { object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset,
                                      source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (consumed.y != 0f) scrolled.floatValue = consumed.y
                return androidx.compose.ui.geometry.Offset.Zero
            }
        } }
        // The screens' layer takes the island's ripple (inside both backdrop sources, so the glass above shows it too).
        val pageRipple = remember(density) { PageRipple(density) }
        // Built once the first screen has settled, so the first ripple or sweep starts on time.
        LaunchedEffect(pageRipple) { delay(1200); pageRipple.warm() }
        CompositionLocalProvider(
            LocalMascotSubject provides mascotSubject,
            LocalGardenReaction provides remember { mutableStateOf<GardenReaction?>(null) },
            LocalNagiInterest provides nagiInterest,
            LocalRippleConfiguration provides null,
            LocalIslandVisible provides false,
            LocalShellHaze provides shellHaze,
            LocalShellBackdrop provides shellBackdrop,
            LocalPracticePanel provides practice,
            LocalStatusOverMedia provides overMedia,
            LocalReadingInset provides readingInset,
            LocalBottomClearance provides when {
                readingInset > 0.dp -> 0.dp
                showTabs -> navInset + 84.dp
                else -> navInset
            },
            LocalReducedMotion provides reduced,
            LocalEntrance provides entering,
            LocalMarkTarget provides markTarget,
            LocalNagiFlight provides flight,
            LocalPageRipple provides pageRipple,
        ) {
            val streakAnchor = remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
            val current = state.screen
            val parent = state.backScreen()
            val lens = state.units.isNotEmpty() || state.garden?.plants.orEmpty().any { it.endedOn == null }
            val lensBack = remember { mutableFloatStateOf(0f) }
            val screens = rememberTransition(navigation, label = "Layar Tane")
            val scope = rememberCoroutineScope()
            val progress = remember { Animatable(0f) }
            var leaving by remember { mutableStateOf<Screen?>(null) }
            var edge by remember { mutableFloatStateOf(1f) }
            var restoring by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
            LaunchedEffect(current, holding) {
                if (holding) return@LaunchedEffect
                restoring?.cancel()
                if (opening) navigation.snapTo(current) else navigation.animateTo(current)
                leaving = null
                progress.snapTo(0f)
            }
            PredictiveBackHandler(parent != null || current == Screen.Login && state.auth != AuthStep.Welcome) { events ->
                val zoom = current == Screen.Recap || current == Screen.Dashboard && parent == Screen.Products && detailOrigin.value == Screen.Products
                try {
                    restoring?.cancel()
                    events.collect { event ->
                        if (lens && current == Screen.Dashboard && parent == Screen.Products) lensBack.floatValue = event.progress
                        else if (parent != null && navigation.currentState == current) {
                            leaving = current
                            edge = if (event.swipeEdge == BackEventCompat.EDGE_LEFT) -1f else 1f
                            // Compose the real destination once, behind the card. Only the shared bounds seek in time.
                            if (zoom && !reduced) navigation.seekTo(event.progress * .65f, parent)
                            else {
                                if (navigation.targetState != parent) navigation.seekTo(0f, parent)
                                progress.snapTo(event.progress)
                            }
                        }
                    }
                    if (parent != null) UiSounds.play(context, UiSounds.Cue.Close)
                    model.back()
                } catch (cancelled: CancellationException) {
                    lensBack.floatValue = 0f
                    restoring = scope.launch {
                        if (zoom && !reduced) {
                            navigation.animateTo(current, Motion.screen())
                        } else progress.animateTo(0f, if (reduced) Motion.fade(Motion.REDUCED_FADE) else Motion.screen())
                        navigation.snapTo(current)
                        leaving = null
                    }
                    throw cancelled
                }
            }
            Surface(Modifier.fillMaxSize().appearanceFade(reduced), color = palette.canvas, contentColor = palette.ink) {
                // A finger anywhere while Nagi is in the air brings in at once what waits for him. A finished tap (lifted
                // without sliding) is handed to the island, which folds when it landed beside it, and to the watering sweep.
                // Watched, never taken, and only after the tap has done what it was aimed at.
                val taps = remember { mutableStateOf(0L to Offset.Zero) }
                Box(Modifier.fillMaxSize().pointerInput(flight) {
                    awaitPointerEventScope {
                        var down: Offset? = null
                        while (true) {
                            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
                            changes.firstOrNull { it.changedToDown() }?.let { flight.hurry(); down = it.position }
                            changes.firstOrNull { it.changedToUp() }?.let { up ->
                                if (down?.let { (up.position - it).getDistance() < viewConfiguration.touchSlop } == true)
                                    taps.value = up.uptimeMillis to up.position
                                down = null
                            }
                        }
                    }
                }) {
                    // A watering note saved sends one ring across the screen from the button that saved it (the last tap),
                    // once per note: a note already answered keeps quiet after the screen rotates or the theme changes.
                    val night = palette.dark
                    val sweepTint = if (night) LapisNight else Lapis
                    val note = state.pendingCare?.takeIf { it.kind == "watering" }?.at?.toEpochMilli()
                    var answered by rememberSaveable { mutableStateOf<Long?>(null) }
                    LaunchedEffect(note) {
                        if (note == null || note == answered) return@LaunchedEffect
                        answered = note
                        val sweeps = !reduced && pageRipple.supported
                        val origin = taps.value.second
                        delay(WATER_BEAT_MS)
                        UiSounds.play(context, UiSounds.Cue.Watered)
                        if (sweeps) pageRipple.sweep(origin, sweepTint, night)
                    }
                    val words = animateFloatAsState(if (showTabs && !(lens && state.screen == Screen.Products)) 1f else 0f, tween(300, easing = Motion.Emphasized), label = "Tulisan meredup")
                    // Both sources: Haze for glass inside screens (nested in this box), the backdrop for glass above it.
                    Box(Modifier.fillMaxSize().backdropSource(shellBackdrop).hazeSource(shellHaze).dissolveUnderBar(palette.pageBottom, navInset + 84.dp) { words.value }.pageRipple(pageRipple).imePadding()
                        .nestedScroll(scrollWatch)) {
                        SharedTransitionLayout {
                            screens.AnimatedContent(transitionSpec = {
                                val zooming = setOf(initialState, targetState) == setOf(Screen.Products, Screen.Dashboard) ||
                                    setOf(initialState, targetState) == setOf(Screen.History, Screen.Recap)
                                val signedOut = setOf(Screen.Login, Screen.Mfa, Screen.Intro, Screen.DeletionPending)
                                when {
                                    leaving == initialState && (!zooming || reduced) ->
                                        (EnterTransition.None togetherWith if (reduced) fadeOut(Motion.fade(Motion.REDUCED_FADE))
                                        else androidx.compose.animation.slideOutHorizontally(tween(150, easing = Motion.EaseOut)) {
                                            if (edge < 0f) -it else it
                                        }).apply { targetContentZIndex = -1f }
                                    reduced -> calm()
                                    initialState == Screen.Dashboard && fadeDetail.value ->
                                        (EnterTransition.None togetherWith fadeOut(Motion.fade())).apply { targetContentZIndex = -1f }
                                    zooming -> (EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished).apply {
                                        if (targetState == Screen.Products || targetState == Screen.History) targetContentZIndex = -1f
                                    }
                                    (initialState in signedOut) != (targetState in signedOut) -> calm(240)
                                    depth(targetState) != depth(initialState) -> stack(depth(targetState) > depth(initialState))
                                    else -> calm(200)
                                }
                            // Hari ini and Rincian are one place (PotScreen.kt): the glass opens, the screen is not replaced.
                            }, contentKey = { if (lens && it == Screen.Dashboard) Screen.Products else it }) { screen ->
                                screenState.SaveableStateProvider(if (lens && screen == Screen.Dashboard) Screen.Products.name else screen.name) {
                                    // Only a move from one tab to another brings the new tab's cards in one after another.
                                    val arrival = remember { if (screen == route[0] && route[1] != screen && route[1] in tabScreens && screen in tabScreens) Arrival() else null }
                                    // Pages build themselves up when chosen in the menu and when the app opens, not on the way back from a page above.
                                    val visit = remember { Visit(plays = arrival != null || !opened[0]).also { if (screen in tabScreens) opened[0] = true } }
                                    CompositionLocalProvider(LocalSharedScope provides this@SharedTransitionLayout, LocalNavScope provides this@AnimatedContent,
                                        LocalArrival provides arrival, LocalVisit provides visit, LocalLensBack provides lensBack, LocalPageHolder provides keepPage) {
                                        Box(Modifier.fillMaxSize().graphicsLayer {
                                            val f = if (leaving == screen) progress.value else 0f
                                            if (reduced) alpha = 1f - .3f * f
                                            else {
                                                scaleX = 1f - .08f * f
                                                scaleY = scaleX
                                                translationX = edge * size.width * .08f * f
                                                clip = f > 0f
                                                if (clip) shape = RoundedCornerShape((26f * f).dp)
                                            }
                                        }) {
                                            when (screen) {
                                                Screen.Login -> AuthFlow(if (signedOutNow) state else signedOutState[0], model, google)
                                                Screen.Mfa -> MfaPage(if (signedOutNow) state else signedOutState[0], model)
                                                Screen.Intro -> Introduction(state, model)
                                                Screen.Gallery -> ComponentGallery(model::back)
                                                Screen.Products, Screen.Dashboard -> if (lens) PotScreen(state, model, open = state.screen == Screen.Dashboard)
                                                    else if (screen == Screen.Products) PlantsHome(state, model, streakAnchor)
                                                    else PlantDetail(state, model,
                                                        fromHome = detailOrigin.value == Screen.Products && !state.dashboardFromGarden,
                                                        onFadeBack = { fadeDetail.value = true; model.back() })
                                                Screen.Garden -> GardenPlantScreen(state, model)
                                                Screen.History -> ActivityScreen(state, model)
                                                Screen.Recap -> RecapStory(state, model::back)
                                                Screen.Account -> AccountScreen(state, model)
                                                Screen.Security -> SecurityScreen(state, model)
                                                Screen.ManageProducts -> ProductsManageScreen(state, model, handledLink, google != null) { handledLink = null }
                                                Screen.Rewards -> RewardsScreen(
                                                    state,
                                                    model::loadRewards,
                                                    model::reserveReward,
                                                    model::cancelReward,
                                                    model::restartRewardRequest,
                                                    onBack = model::back,
                                                    onAppeal = { stmt, winId, redId, done -> model.submitRewardAppeal(stmt, winId, redId, done) },
                                                    loadSummary = { days, loaded -> model.loadEnergySummary(days, loaded) },
                                                )
                                                Screen.Proofs -> ProofsScreen(state, model::loadProofs, onBack = model::back)
                                                Screen.Profile -> ProfileScreen(state, model)
                                                Screen.DeleteAccount -> DeleteAccountScreen(state, model, google != null)
                                                Screen.DeletionPending -> DeletionPendingScreen(state, model)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // After Welcome the bar fades in as the first tab screen arrives (150 ms late, 300 ms), never a frame before it.
                    val tabsIn = if (reduced) EnterTransition.None else fadeIn(tween(300, 150, Motion.Emphasized))
                    val tabsOut = if (reduced) ExitTransition.None else fadeOut(tween(150))
                    // Between the scrim and the bar in drawing order: not washed by the scrim, and on his perch his feet
                    // are behind the bar's glass.
                    FloatingNagi(model, state, mascotSubject.value, { scrolled.floatValue }, showNagi)
                    AnimatedVisibility(showTabs, Modifier.align(Alignment.BottomCenter), enter = tabsIn, exit = tabsOut) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    GlassTabBar(
                        tabs,
                        when (state.screen) {
                            Screen.History, Screen.Recap -> 1
                            Screen.Account, Screen.Rewards, Screen.Proofs, Screen.Security, Screen.ManageProducts, Screen.Gallery, Screen.Profile, Screen.DeleteAccount -> 2
                            Screen.Products, Screen.Dashboard, Screen.Garden, Screen.Login, Screen.Mfa, Screen.Intro, Screen.DeletionPending -> 0
                        },
                        { model.navigate(tabScreens[it]) },
                        onAdd = if (state.demo || state.busy) null else ({ site ->
                            if (site) addingSite = true else model.navigate(Screen.ManageProducts)
                        }),
                    )
                    }
                    }
                    // 100 % native event-driven OS Island (Android 16 Live Updates / HyperOS HyperIsland / Now Bar / Live Alerts).
                    // Zero fake in-app camera pill overlay; only pops when a fresh care event arrives, then auto-dismisses.
                    val liveActive = showTabs && state.units.isNotEmpty()
                    LiveIslandBridge(state, active = liveActive)
                    var promptDismissed by rememberSaveable { mutableStateOf(false) }
                    val askLivePermission = liveActive && !state.demo && state.email.isNotBlank() &&
                        !promptDismissed && !Appearance.islandPromptAnswered && !LiveIslandNotifications.hasPermission(context)
                    if (askLivePermission && !opening) {
                        LiveIslandPermissionPrompt { promptDismissed = true }
                    }
                    if (addingSite) AddSiteSheet(state, model) { addingSite = false }
                    PracticeOverlay(practice, shellBackdrop)
                    NagiFlier(flight)
                    model.celebration?.let { badge ->
                        StreakCelebration(badge, streakAnchor.value.takeIf { current == Screen.Products }, model::finishCelebration)
                    }
                    if (opening) GardenOpening(waiting = { model.state.busy }, onCovered = { covered = true }, onLeaving = { uncovering = true }) { wasSignedOut = false; covered = false; uncovering = false }
                    if (launchPending || handoff != null) {
                        AppLaunchLoading(
                            handoff = handoff,
                            target = markTarget,
                            flight = flight,
                            isRestoring = { model.restoringSession },
                            toWelcome = { model.state.screen == Screen.Login && model.state.auth == AuthStep.Welcome },
                        ) {
                            launchPending = false
                            onHandoffDone()
                        }
                    }
                }
            }
            LaunchedEffect(state.updatedAt, state.email, state.demo) { model.loadCareDays() }
            LaunchedEffect(state.email, state.demo, state.weatherSite, state.screen) {
                if (state.screen in listOf(Screen.Dashboard, Screen.Garden) && (state.demo || state.email.isNotBlank())) model.loadWeather()
            }
            LaunchedEffect(state.selectedUnit?.id, state.screen) {
                if (state.screen == Screen.Dashboard && !state.demo && state.email.isNotBlank() &&
                    (state.explanation == null || state.explanationUnitId != state.selectedUnit?.id)) model.loadExplanation()
            }
            LaunchedEffect(state.selectedUnit?.id, state.screen, state.historyRange, state.historyLoaded) {
                if (state.screen in listOf(Screen.Dashboard, Screen.History) && state.selectedUnit != null && !state.historyLoaded && !state.demo && state.email.isNotBlank()) model.loadHistory()
                if ((state.screen in listOf(Screen.Account, Screen.Rewards) || state.screen == Screen.Products && model.signedIn) && !state.demo && state.email.isNotBlank() && !state.rewardLoaded) model.loadRewards()
                if (state.screen == Screen.Proofs && !state.demo && state.email.isNotBlank() && !state.proofsLoaded) model.loadProofs()
            }
        }
    }
}
