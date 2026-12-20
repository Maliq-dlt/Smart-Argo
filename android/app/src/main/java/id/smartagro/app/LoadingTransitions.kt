package id.smartagro.app

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/*
 * Native 60fps loading choreography chosen by Maliq (2026-12-07..09):
 * 1) App Launch Loading (Opsi 1 — "Tunas & Tirai"): zero-blink handoff from Android system splash, botanical brim/sprout
 *    wake + capsule eye blink + Fraunces wordmark clip-reveal + progress bar + smooth rounded-curtain lift.
 * 2) Login -> Dashboard Loading (Opsi 3 — "Kabut Pagi"): frosted morning-fog curtain with 3 live telemetry bars +
 *    8 randomized playful Nagi & Ritsu mini-gameplay sets (TagChase, DewdropCatch, CapingPeekaboo, SproutWatering,
 *    SpinDance, HideAndSlide, LeafCatch, SynchronizedCheer) with expressive emotes, evaporating upward into Hari ini.
 * All frame ticks run in the Canvas/graphicsLayer draw phase with finite Animatables (no recomposition churn, zero
 * infinite loops so tests settle cleanly, and skipped completely under LocalReducedMotion).
 */

private val AppleEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val CurtainEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private val BarEase = CubicBezierEasing(0.42f, 0f, 0.2f, 1f)

private fun parsedPath(data: String): Path = PathParser().parsePathString(data).toPath()

// BrandMark paths split so Opsi 1 launch can animate caping, brim sweep, sprout unfold, face, and capsule eye blink natively.
private val LM_FACE by lazy { parsedPath(MARK_FACE) }
private val LM_HAT by lazy { parsedPath("M1.30,105.18Q89.80,116.97 170.79,75.30L78.11,33.79Z") }
private val LM_LEAF_L by lazy { parsedPath("M79.14,19.51C67.98,11.99 58.36,15.36 55.37,22.85C63.99,26.69 72.90,25.44 79.14,19.51Z") }
private val LM_LEAF_R by lazy { parsedPath("M79.85,17.39C83.27,5.80 93.74,1.30 101.37,5.28C98.66,14.75 89.32,20.10 79.85,17.39Z") }
private val LM_STEM by lazy { parsedPath(MARK_STEM) }
private val LM_BRIM by lazy { parsedPath(MARK_BRIM) }

// Mascot paths for the single-Canvas 60fps 5-set play stage (exact v2.html geometry matching Mascots.kt).
private val PLAY_NAGI_FACE by lazy { parsedPath("M72 132 C72 104 94 92 120 92 C146 92 168 104 168 132 C168 162 148 180 120 180 C92 180 72 162 72 132 Z") }
private val PLAY_HAT_A by lazy { parsedPath("M34 112 Q120 136 206 106 L120 52 Z") }
private val PLAY_HAT_B by lazy { parsedPath("M120 52 L206 106 Q164 122 120 124 Z") }
private val PLAY_HAT_WEAVE by lazy { parsedPath("M120 52 L82 120 M120 52 L158 121 M120 52 L101 123") }
private val PLAY_HAT_BRIM by lazy { parsedPath("M40 113 Q120 135 200 108") }
private val PLAY_STEM by lazy { parsedPath("M120 53 C120 46 121 41 124 36") }
private val PLAY_LEAF_L by lazy { parsedPath("M123 38 C113 29 103 31 99 38 C107 43 116 43 123 38 Z") }
private val PLAY_LEAF_R by lazy { parsedPath("M124 36 C129 25 140 22 147 27 C143 36 133 40 124 36 Z") }
private val PLAY_DROP by lazy { parsedPath("M124 34 C138 66 178 96 178 138 C178 172 152 194 120 194 C88 194 62 172 62 138 C62 100 100 70 124 34 Z") }
private val PLAY_DROP_DEEP by lazy { parsedPath("M64 150 C72 178 98 194 120 194 C150 194 172 176 177 148 C150 166 92 168 64 150 Z") }
private val PLAY_DROP_SHINE by lazy { parsedPath("M86 116 C93 96 107 81 120 67") }

private fun clamp01(v: Float) = v.coerceIn(0f, 1f)
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun easePop(t: Float): Float {
    val c = clamp01(t)
    val inv = 1f - c
    return 1f - inv * inv * inv
}

/**
 * Eight randomized playful mascot mini-games shown inside the Login -> Dashboard morning-fog loading screen.
 * Drawn via a shuffled bag so order is unpredictable on every app launch while never repeating back-to-back.
 */
internal enum class MascotPlaySet {
    TagChase,          // 1. Lari-larian & kejar-kejaran balik arah dengan garis gerak & debu kecil
    DewdropCatch,      // 2. Mini-game oper-operan tetes embun memantul di pucuk caping
    CapingPeekaboo,    // 3. Cilukba caping Nagi + reaksi "?" & "!" Ritsu
    SproutWatering,    // 4. Ritsu menyiram tunas caping Nagi hingga mekar bunga mini
    SpinDance,         // 5. Tari silang angka-8 & tos caping-tetes dengan nada musik
    HideAndSlide,      // 6. Ritsu sembunyi di balik Nagi (depth z-order) lalu mengintip kiri-kanan
    LeafCatch,         // 7. Lari bareng menangkap daun jatuh tepat di atas caping
    SynchronizedCheer, // 8. Selebrasi loncat ceria, kedip, bintang & rona pipi
}

internal object MascotPlayRotation {
    private val lock = Any()
    private val bag = ArrayDeque<MascotPlaySet>()
    private var last: MascotPlaySet? = null

    fun next(random: Random = Random.Default): MascotPlaySet = synchronized(lock) {
        if (bag.isEmpty()) {
            val shuffled = MascotPlaySet.entries.toMutableList()
            shuffled.shuffle(random)
            if (shuffled.size > 1 && shuffled.first() == last) {
                val swapIndex = 1 + random.nextInt(shuffled.size - 1)
                val first = shuffled[0]
                shuffled[0] = shuffled[swapIndex]
                shuffled[swapIndex] = first
            }
            bag.addAll(shuffled)
        }
        bag.removeFirst().also { last = it }
    }

    internal fun resetForTest() = synchronized(lock) {
        bag.clear()
        last = null
    }
}

/**
 * Opsi 1 — App Launch Loading ("Tunas & Tirai"):
 * Starts at the exact pixel rect of Android 12+'s system splash icon (0px jump, 0ms blink), wakes the sprout & blinks
 * the capsule eyes, glides smoothly upward by 46dp as the Fraunces wordmark & progress bar reveal underneath, then
 * lifts away as a rounded curtain revealing Welcome or Hari ini cleanly behind it.
 */
@Composable internal fun AppLaunchLoading(
    handoff: LaunchHandoff?,
    target: MarkTarget,
    flight: NagiFlight,
    splashDark: Boolean = palette.dark,
    isRestoring: () -> Boolean = { false },
    onDone: () -> Unit,
) {
    val p = palette
    val clock = remember { Animatable(0f) }
    val lift = remember { Animatable(0f) }
    val brimMeasure = remember { PathMeasure().apply { setPath(LM_BRIM, false) } }
    val stemMeasure = remember { PathMeasure().apply { setPath(LM_STEM, false) } }
    val brimSeg = remember { Path() }
    val stemSeg = remember { Path() }
    val solidStart = handoff != null || Build.VERSION.SDK_INT >= 31
    val density = LocalDensity.current
    val currentHandoff by rememberUpdatedState(handoff)
    val currentRestoring by rememberUpdatedState(isRestoring)
    val currentOnDone by rememberUpdatedState(onDone)

    // Dedicated handoff releaser: whenever Android 12+ delivers the system SplashScreenView, draw two pixel-locked
    // frames underneath it and remove the system splash without ever cancelling the main launch timeline.
    LaunchedEffect(handoff) {
        val h = handoff ?: return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        h.release()
    }
    DisposableEffect(handoff) {
        onDispose { handoff?.release() }
    }

    LaunchedEffect(Unit) {
        target.flying = true
        try {
            // Wait briefly (<= 220 ms) on API 31+ for OnExitAnimationListener; exit immediately as soon as either
            // handoff arrives OR the fallback path already set target.curtainUp = true.
            val settled = currentHandoff ?: if (Build.VERSION.SDK_INT >= 31 && !target.curtainUp) {
                withTimeoutOrNull(220) {
                    var h = currentHandoff
                    while (h == null && !target.curtainUp) {
                        withFrameNanos { }
                        h = currentHandoff
                    }
                    h
                }
            } else null

            if (settled != null) {
                withTimeoutOrNull(250) { while (!settled.gone()) withFrameNanos { } }
                withFrameNanos { }
            } else {
                target.curtainUp = true
            }
            // Phase 1 (980 ms): botanical wake + eye blink + gentle lift + wordmark & progress bar
            clock.animateTo(1f, tween(980, easing = LinearEasing))
            // Wait briefly if local session restore is still finishing (typically < 5 ms), capped at 500 ms so the
            // curtain always opens onto the right first screen without ever blocking Android's OnPreDrawListener.
            if (currentRestoring()) {
                withTimeoutOrNull(500) { while (currentRestoring()) withFrameNanos { } }
            }
            target.flying = false
            flight.heading = null
            flight.landed = flight.plan
            // Phase 2 (460 ms): rounded-curtain smooth lift revealing the first screen cleanly underneath
            lift.animateTo(1f, tween(460, easing = CurtainEase))
        } finally {
            currentHandoff?.release()
            target.flying = false
            target.curtainUp = true
            flight.heading = null
            flight.landed = flight.plan
            currentOnDone()
        }
    }

    val l = lift.value
    val t = clock.value
    val corner = (36f * l).dp
    // If the cold-start system splash differed from the chosen app theme (API 26-30 or one-time upgrade launch),
    // start on the exact splash palette and smoothly morph into the app palette so there is zero hard dark/light flash.
    val themeBlend = if (splashDark == p.dark) 1f else AppleEase.transform(clamp01((t - 0.04f) / 0.38f))
    val startPalette = if (splashDark) DarkPalette else LightPalette
    val canvasColor = lerp(startPalette.canvas, p.canvas, themeBlend)
    val startMark = if (splashDark) MARK_DARK else MARK_LIGHT
    val endMark = if (p.dark) MARK_DARK else MARK_LIGHT
    val hatColor = lerp(startMark[0], endMark[0], themeBlend)
    val faceColor = lerp(startMark[1], endMark[1], themeBlend)
    val eyeColor = lerp(startMark[2], endMark[2], themeBlend)
    val brimColor = lerp(startMark[3], endMark[3], themeBlend)
    val inkColor = lerp(startPalette.ink, p.ink, themeBlend)
    val secondaryColor = lerp(startPalette.secondary, p.secondary, themeBlend)
    val fillColor = lerp(startPalette.fill, p.fill, themeBlend)
    val tintColor = lerp(startPalette.tint, p.tint, themeBlend)
    val leaf2Color = lerp(startPalette.leaf2, p.leaf2, themeBlend)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clearAndSetSemantics { }
            .graphicsLayer {
                translationY = -size.height * l
                clip = l > 0.001f
                shape = RoundedCornerShape(bottomStart = corner, bottomEnd = corner)
            }
            .background(canvasColor),
        contentAlignment = Alignment.Center,
    ) {
        val riseShare = AppleEase.transform(clamp01((t - 0.14f) / 0.36f))
        val targetMarkW = with(density) { 112.dp.toPx() }
        val splashW = handoff?.from?.width ?: with(density) { (192.dp * splashMarkFraction.width).toPx() }
        val markScale = mix(splashW / targetMarkW, 1f, riseShare)
        val splashOffsetY = if (handoff != null) {
            handoff.from.center.y - with(density) { maxHeight.toPx() } / 2f
        } else 0f
        val markShiftY = mix(splashOffsetY, with(density) { (-48).dp.toPx() }, riseShare)

        // Pixel-locked BrandMark starting on exact system splash coordinates, then rising smoothly as wordmark enters.
        Canvas(
            Modifier
                .size(width = 112.dp, height = 88.dp)
                .graphicsLayer {
                    translationY = markShiftY
                    scaleX = markScale
                    scaleY = markScale
                },
        ) {
            val s = size.width / MARK_W
            val brimProgress = if (solidStart) 1f else AppleEase.transform(clamp01(t / 0.34f))
            val hatProgress = if (solidStart) 1f else AppleEase.transform(clamp01((t - 0.06f) / 0.34f))
            val stemProgress = if (solidStart) 1f else AppleEase.transform(clamp01((t - 0.20f) / 0.24f))
            val leafLScale = if (solidStart) {
                1f + 0.08f * sin(PI * clamp01(t / 0.34f)).toFloat()
            } else easePop(clamp01((t - 0.30f) / 0.26f))
            val leafRScale = if (solidStart) {
                1f + 0.08f * sin(PI * clamp01((t - 0.06f) / 0.34f)).toFloat()
            } else easePop(clamp01((t - 0.38f) / 0.26f))
            val sproutTilt = sin(PI * clamp01(t / 0.42f)).toFloat() * -10f
            val faceAlpha = if (solidStart) 1f else AppleEase.transform(clamp01((t - 0.26f) / 0.28f))
            val faceDrop = if (solidStart) 0f else mix(-12f, 0f, faceAlpha)
            val blinkPhase = clamp01((t - 0.38f) / 0.16f)
            val eyeScaleY = if (blinkPhase > 0f && blinkPhase < 1f) 1f - 0.88f * sin(PI * blinkPhase).toFloat() else 1f
            val sheenSweep = clamp01((t - 0.04f) / 0.46f)

            withTransform({ scale(s, s, Offset.Zero) }) {
                if (faceAlpha > 0.01f) {
                    withTransform({ translate(0f, faceDrop) }) {
                        drawPath(LM_FACE, faceColor.copy(alpha = faceAlpha))
                        val h = (19f * eyeScaleY).coerceAtLeast(2.4f)
                        val cr = CornerRadius(minOf(11f, h) / 2f)
                        drawRoundRect(eyeColor.copy(alpha = faceAlpha), Offset(66.3f, 116.65f - h / 2f), Size(11f, h), cr)
                        drawRoundRect(eyeColor.copy(alpha = faceAlpha), Offset(95.3f, 114.65f - h / 2f), Size(11f, h), cr)
                    }
                }

                val inhale = 1f + 0.025f * sin(PI * clamp01(t / 0.38f)).toFloat()
                withTransform({
                    scale(mix(0.82f, 1f, hatProgress) * inhale, mix(0.82f, 1f, hatProgress) * inhale, Offset(85f, 92f))
                }) {
                    drawPath(LM_HAT, hatColor.copy(alpha = hatProgress))
                    withTransform({ rotate(sproutTilt, Offset(78.2f, 34f)) }) {
                        if (stemProgress > 0.01f) {
                            stemSeg.reset()
                            stemMeasure.getSegment(0f, stemMeasure.length * stemProgress, stemSeg, true)
                            drawPath(stemSeg, hatColor, style = Stroke(MARK_STEM_WIDTH, cap = StrokeCap.Round))
                        }
                        if (leafLScale > 0.01f) {
                            withTransform({
                                scale(leafLScale, leafLScale, Offset(79f, 19.5f))
                                rotate(mix(24f, 0f, clamp01(leafLScale)), Offset(79f, 19.5f))
                            }) { drawPath(LM_LEAF_L, leaf2Color) }
                        }
                        if (leafRScale > 0.01f) {
                            withTransform({
                                scale(leafRScale, leafRScale, Offset(79.8f, 17.4f))
                                rotate(mix(-24f, 0f, clamp01(leafRScale)), Offset(79.8f, 17.4f))
                            }) { drawPath(LM_LEAF_R, hatColor) }
                        }
                    }
                    if (brimProgress > 0.01f) {
                        brimSeg.reset()
                        brimMeasure.getSegment(0f, brimMeasure.length * brimProgress, brimSeg, true)
                        drawPath(brimSeg, brimColor, style = Stroke(MARK_BRIM_WIDTH, cap = StrokeCap.Round))
                    }
                    if (sheenSweep > 0f && sheenSweep < 1f) {
                        val start = brimMeasure.length * (sheenSweep - 0.25f).coerceAtLeast(0f)
                        val end = brimMeasure.length * sheenSweep
                        brimSeg.reset()
                        brimMeasure.getSegment(start, end, brimSeg, true)
                        drawPath(brimSeg, Color.White.copy(alpha = 0.55f * sin(PI * sheenSweep).toFloat()),
                            style = Stroke(MARK_BRIM_WIDTH * 1.15f, cap = StrokeCap.Round))
                    }
                }
            }
        }

        // Wordmark, subtitle & progress bar emerge cleanly underneath as the mark rises into place.
        Column(
            Modifier.graphicsLayer { translationY = with(density) { 46.dp.toPx() } },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.clipToBounds()) {
                val wt = AppleEase.transform(clamp01((t - 0.22f) / 0.34f))
                Text(
                    "Tane",
                    style = T.largeTitle.copy(fontSize = 32.sp, lineHeight = 38.sp),
                    color = inkColor,
                    modifier = Modifier.graphicsLayer {
                        alpha = wt
                        translationY = (1f - wt) * 28.dp.toPx()
                    },
                )
            }

            Spacer(Modifier.height(4.dp))

            Box(Modifier.clipToBounds()) {
                val st = AppleEase.transform(clamp01((t - 0.34f) / 0.32f))
                Text(
                    "Menyiapkan kebunmu…",
                    style = T.subhead,
                    color = secondaryColor,
                    modifier = Modifier.graphicsLayer {
                        alpha = st
                        translationY = (1f - st) * 16.dp.toPx()
                    },
                )
            }

            Spacer(Modifier.height(20.dp))

            val barFill = BarEase.transform(clamp01((t - 0.16f) / 0.82f))
            val barAlpha = AppleEase.transform(clamp01((t - 0.16f) / 0.20f))
            Box(
                Modifier
                    .width(118.dp)
                    .height(3.dp)
                    .graphicsLayer { alpha = barAlpha }
                    .clip(RoundedCornerShape(99.dp))
                    .background(fillColor),
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                            scaleX = barFill.coerceAtLeast(0.02f)
                        }
                        .background(tintColor),
                )
            }
        }
    }
}

/**
 * Opsi 3 — Login -> Dashboard Loading ("Kabut Pagi + 3 Bar Telemetri + 8 Set Gameplay Maskot Acak"):
 * Frosted morning-fog curtain sweeps smoothly from bottom, plays one of 8 randomized Nagi & Ritsu playful
 * mini-games with rich facial emotes while 3 sensor telemetry bars fill smoothly, then evaporates upward cleanly.
 */
@Composable internal fun LoginGardenCurtain(
    playSet: MascotPlaySet,
    state: AppState,
    onDone: () -> Unit,
) {
    val p = palette
    val rise = remember(playSet) { Animatable(0f) }
    val play = remember(playSet) { Animatable(0f) }
    val clear = remember(playSet) { Animatable(0f) }

    // Live readings if already available (demo / cached), else subtle organic placeholders that never fake errors.
    val focusHealth = remember(state.units, state.overviews) {
        state.units.firstOrNull()?.let { u -> health(state, u, java.time.Instant.now()) }
    }
    val moisturePct = focusHealth?.moisture?.roundToInt()?.coerceIn(10, 99)
    val tempVal = focusHealth?.temperature
    val sinarVal = state.rewardBalance?.available?.takeIf { it > 0L }
    val firstName = remember(state.displayName, state.demo) {
        if (state.demo) "" else state.displayName.trim().substringBefore(' ')
    }
    val greetingTitle = when {
        state.screen == Screen.Intro -> if (firstName.isNotBlank()) "Menyiapkan sambutan\n$firstName…" else "Kenalan dengan\nNagi & Ritsu…"
        firstName.isNotBlank() -> "Membuka kebun\n$firstName…"
        else -> "Membuka kebun\nTane…"
    }

    LaunchedEffect(playSet) {
        try {
            // Phase 1 (280 ms): frosted fog curtain sweeps smoothly upward from bottom
            rise.animateTo(1f, tween(280, easing = CurtainEase))
            // Phase 2 (1750 ms): randomized Nagi & Ritsu mini-gameplay + rich emotes + 3 telemetry bars
            play.animateTo(1f, tween(1750, easing = LinearEasing))
            // Phase 3 (460 ms): morning fog evaporates upward cleanly into Hari ini
            clear.animateTo(1f, tween(460, easing = AppleEase))
        } finally {
            onDone()
        }
    }

    val r = rise.value
    val t = play.value
    val c = clear.value
    val density = LocalDensity.current

    val fogBrush = remember(p.dark) {
        if (p.dark) Brush.verticalGradient(
            listOf(Color(0xEB151A16), Color(0xF01C2820), Color(0xF5111813)),
        ) else Brush.verticalGradient(
            listOf(Color(0xEBEEF2EA), Color(0xEED5E1CE), Color(0xF24B7455)),
        )
    }
    val titleColor = if (p.dark) Color(0xFFF3F5EE) else p.ink
    val rowInk = if (p.dark) Color(0xFFE4ECE2) else p.ink
    val trackBg = if (p.dark) Color.White.copy(alpha = 0.14f) else Color(0x2618211B)

    Box(
        Modifier
            .fillMaxSize()
            .clearAndSetSemantics { }
            .graphicsLayer {
                val enterY = (1f - r) * size.height
                val exitY = -c * with(density) { 44.dp.toPx() }
                translationY = enterY + exitY
                val sc = 1f + 0.035f * c
                scaleX = sc
                scaleY = sc
                alpha = (1f - c).coerceIn(0f, 1f)
            }
            .background(fogBrush),
        contentAlignment = Alignment.Center,
    ) {
        // Soft diagonal morning sunlight beam gliding across the frosted fog
        Canvas(Modifier.fillMaxSize()) {
            val beamX = mix(-size.width * 0.55f, size.width * 1.45f, t)
            withTransform({ rotate(20f, Offset(size.width / 2f, size.height / 2f)) }) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = if (p.dark) 0.08f else 0.24f), Color.Transparent),
                        startX = beamX - size.width * 0.28f,
                        endX = beamX + size.width * 0.28f,
                    ),
                    topLeft = Offset(beamX - size.width * 0.28f, -size.height * 0.3f),
                    size = Size(size.width * 0.56f, size.height * 1.6f),
                )
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 8-Set Randomized Mascot Mini-Gameplay Stage (Nagi & Ritsu playing!)
            val stageIn = AppleEase.transform(clamp01(t / 0.14f))
            MascotPlayStage(
                playSet = playSet,
                progress = { t },
                dark = p.dark,
                waterColor = p.water,
                sunColor = p.sun,
                warnColor = p.warn,
                leafColor = p.leaf,
                leafLightColor = p.leaf2,
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .fillMaxWidth()
                    .height(126.dp)
                    .graphicsLayer {
                        alpha = stageIn
                        translationY = (1f - stageIn) * 12.dp.toPx()
                    },
            )

            Spacer(Modifier.height(14.dp))

            // Editorial Fraunces greeting
            val greetIn = AppleEase.transform(clamp01((t - 0.05f) / 0.28f))
            Text(
                greetingTitle,
                style = T.title1.copy(fontSize = 27.sp, lineHeight = 33.sp),
                color = titleColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = greetIn
                    translationY = (1f - greetIn) * 12.dp.toPx()
                },
            )

            Spacer(Modifier.height(24.dp))

            // 3 Live Sensor Telemetry Bars (Kelembapan, Suhu tanah, Sinar)
            val barsIn = AppleEase.transform(clamp01((t - 0.10f) / 0.26f))
            val p1 = Motion.Emphasized.transform(clamp01((t - 0.14f) / 0.60f))
            val p2 = Motion.Emphasized.transform(clamp01((t - 0.24f) / 0.58f))
            val p3 = Motion.Emphasized.transform(clamp01((t - 0.34f) / 0.54f))

            Column(
                Modifier
                    // The labels grow with the font size, so the rows may take the width they need.
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 112.dp + 124.dp * captionScale())
                    .fillMaxWidth()
                    .graphicsLayer { alpha = barsIn },
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TelemetryLoadingRow(
                    label = "Kelembapan",
                    fill = p1,
                    color = p.tint,
                    track = trackBg,
                    ink = rowInk,
                    valueText = when {
                        p1 < 0.08f -> "—"
                        moisturePct != null -> "${(moisturePct * p1).roundToInt()}%"
                        else -> "${(p1 * 100f).roundToInt()}%"
                    },
                )
                TelemetryLoadingRow(
                    label = "Suhu tanah",
                    fill = p2,
                    color = p.warn,
                    track = trackBg,
                    ink = rowInk,
                    valueText = when {
                        p2 < 0.08f -> "—"
                        tempVal != null -> String.format(java.util.Locale.forLanguageTag("id-ID"), "%.1f°", tempVal * p2)
                        else -> "Siap"
                    },
                )
                TelemetryLoadingRow(
                    label = "Sinar",
                    fill = p3,
                    color = p.sun,
                    track = trackBg,
                    ink = rowInk,
                    valueText = when {
                        p3 < 0.08f -> "—"
                        sinarVal != null -> "${(sinarVal * p3).roundToInt()}"
                        else -> "Aktif"
                    },
                )
            }
        }
    }
}

@Composable private fun captionScale() = with(LocalDensity.current) { 12.sp.toDp() / 12.dp }

@Composable private fun TelemetryLoadingRow(
    label: String,
    fill: Float,
    color: Color,
    track: Color,
    ink: Color,
    valueText: String,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.width(82.dp * captionScale()), style = T.caption, color = ink, maxLines = 1)
        Box(
            Modifier
                .weight(1f)
                .height(5.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(track),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
                        scaleX = fill.coerceIn(0.01f, 1f)
                    }
                    .background(color),
            )
        }
        Text(valueText, Modifier.width(42.dp * captionScale()), style = T.caption, color = ink, textAlign = TextAlign.End, maxLines = 1)
    }
}

// ---------- Single-Canvas 60fps 8-Set Mascot Mini-Gameplay Renderer (zero recomposition per frame) ----------

private enum class PlayEmote {
    Neutral,    // Classic v2.html vertical capsule eyes
    Happy,      // Joyful curved ^ ^ smile arcs
    Wink,       // One capsule eye + one playful curved wink arc ;)
    Starry,     // Wide capsule eyes with bright golden-white star glint
    Focus,      // Narrowed determined eyes leaning into action
    Surprised,  // Wide tall capsule eyes
    Giggle,     // Playful laughing > < squint eyes
    Peek,       // Half-lidded curious peeking eyes
    Hidden,     // Closed relaxed u u arcs under lowered caping
}

private enum class CueKind { Sparkle, Question, Exclaim, Heart, Note }

private data class PlayCue(val kind: CueKind, val at: Offset, val alpha: Float, val scale: Float = 1f)

private data class PlayState(
    val x: Float = 0f,
    val y: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val bodyRot: Float = 0f,
    val hatDrop: Float = 0f,
    val hatTilt: Float = 0f,
    val sproutWave: Float = 0f,
    val bloom: Float = 0f,
    val lookX: Float = 0f,
    val lookY: Float = 0f,
    val emote: PlayEmote = PlayEmote.Neutral,
    val blush: Float = 0f,
    val blink: Float = 0f,
)

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val c = clamp01((x - edge0) / (edge1 - edge0))
    return c * c * (3f - 2f * c)
}

@Composable private fun MascotPlayStage(
    playSet: MascotPlaySet,
    progress: () -> Float,
    dark: Boolean,
    waterColor: Color,
    sunColor: Color,
    warnColor: Color,
    leafColor: Color,
    leafLightColor: Color,
    modifier: Modifier = Modifier,
) {
    val scratchPath = remember { Path() }
    Canvas(modifier) {
        val t = progress()
        val u = minOf(size.height / 120f, size.width / 290f)
        val groundY = size.height * 0.88f
        val centerX = size.width / 2f

        var nagi = PlayState(x = centerX - 48f * u, y = groundY)
        var ritsu = PlayState(x = centerX + 52f * u, y = groundY)
        var ritsuBehind = false
        var waterArcPhase = -1f
        var dewOrb: Offset? = null
        var dewAlpha = 0f
        var splashAt: Offset? = null
        var splashPhase = 0f
        var leafAt: Offset? = null
        var leafRot = 0f
        var leafAlpha = 0f
        var speedDir = 0f // +1 moving right, -1 moving left
        var speedTrailX = 0f
        var speedTrailY = groundY - 30f * u
        var speedAlpha = 0f
        var dustAt: Offset? = null
        var dustAlpha = 0f
        val cues = ArrayList<PlayCue>(2)

        when (playSet) {
            MascotPlaySet.TagChase -> {
                // Set 1: Ritsu sprints right laughing while Nagi chases; halfway Ritsu brakes & reverses to chase Nagi back!
                val leg1 = clamp01(t / 0.50f)
                val brake = clamp01((t - 0.50f) / 0.10f)
                val leg2 = clamp01((t - 0.60f) / 0.40f)
                val rStep = abs(sin(t * 11f * PI.toFloat()))
                val nStep = abs(sin(t * 11f * PI.toFloat() + 1.1f))
                if (t < 0.50f) {
                    val ease1 = smoothstep(0f, 1f, leg1)
                    val rx = centerX + mix(-64f, 84f, ease1) * u
                    val nx = centerX + mix(-94f, 30f, ease1) * u
                    ritsu = ritsu.copy(
                        x = rx,
                        y = groundY - rStep * 12f * u,
                        scaleX = 1.05f - 0.05f * rStep,
                        scaleY = 0.95f + 0.06f * rStep,
                        bodyRot = 15f,
                        lookX = if (leg1 in 0.58f..0.88f) -0.85f else 0.85f,
                        emote = if (leg1 in 0.58f..0.88f) PlayEmote.Wink else PlayEmote.Giggle,
                        blush = 0.7f,
                    )
                    nagi = nagi.copy(
                        x = nx,
                        y = groundY - nStep * 9f * u,
                        bodyRot = 8f,
                        hatTilt = 13f,
                        sproutWave = -10f * sin(t * 16f * PI.toFloat()),
                        lookX = 0.95f,
                        emote = PlayEmote.Focus,
                    )
                    speedDir = 1f
                    speedTrailX = rx - 24f * u
                    speedTrailY = groundY - 30f * u
                    speedAlpha = sin(PI * leg1).toFloat() * 0.75f
                    dustAt = Offset(nx - 24f * u, groundY - 3f * u)
                    dustAlpha = sin(PI * leg1).toFloat() * 0.55f
                } else if (t < 0.60f) {
                    // Quick comic brake & role-reversal beat!
                    val pop = sin(PI * brake).toFloat()
                    ritsu = ritsu.copy(
                        x = centerX + 84f * u,
                        y = groundY - pop * 8f * u,
                        scaleX = 1f + 0.14f * pop,
                        scaleY = 1f - 0.12f * pop,
                        bodyRot = mix(15f, -12f, brake),
                        lookX = -0.95f,
                        emote = PlayEmote.Wink,
                        blush = 0.6f,
                    )
                    nagi = nagi.copy(
                        x = centerX + (30f + pop * 6f) * u,
                        y = groundY - pop * 12f * u,
                        hatTilt = -12f * pop,
                        lookX = 0.95f,
                        emote = PlayEmote.Surprised,
                    )
                    cues.add(PlayCue(CueKind.Exclaim, Offset(nagi.x, groundY - 88f * u), pop, 0.95f))
                    dustAt = Offset(ritsu.x + 18f * u, groundY - 4f * u)
                    dustAlpha = pop * 0.7f
                } else {
                    val ease2 = smoothstep(0f, 1f, leg2)
                    val nx = centerX + mix(30f, -78f, ease2) * u
                    val rx = centerX + mix(84f, -16f, ease2) * u
                    nagi = nagi.copy(
                        x = nx,
                        y = groundY - nStep * 11f * u,
                        bodyRot = -9f,
                        hatTilt = -14f,
                        sproutWave = 12f * sin(t * 16f * PI.toFloat()),
                        lookX = if (leg2 > 0.72f) 0.75f else -0.85f,
                        emote = if (leg2 > 0.72f) PlayEmote.Happy else PlayEmote.Giggle,
                        blush = 0.85f,
                    )
                    ritsu = ritsu.copy(
                        x = rx,
                        y = groundY - rStep * 13f * u,
                        bodyRot = -15f,
                        lookX = -0.95f,
                        emote = if (leg2 > 0.76f) PlayEmote.Happy else PlayEmote.Focus,
                        blush = 0.6f,
                    )
                    speedDir = -1f
                    speedTrailX = nx + 34f * u
                    speedTrailY = groundY - 34f * u
                    speedAlpha = sin(PI * leg2).toFloat() * 0.75f
                    dustAt = Offset(rx + 22f * u, groundY - 3f * u)
                    dustAlpha = sin(PI * leg2).toFloat() * 0.5f
                    if (leg2 > 0.72f) {
                        cues.add(PlayCue(CueKind.Sparkle, Offset(centerX - 46f * u, groundY - 84f * u), clamp01((leg2 - 0.72f) / 0.24f)))
                    }
                }
            }

            MascotPlaySet.DewdropCatch -> {
                // Set 2: Catch mini-game! Ritsu tosses a glowing dewdrop orb; Nagi bounces it off his caping back to Ritsu!
                val windup = sin(PI * clamp01(t / 0.16f)).toFloat()
                val toNagi = clamp01((t - 0.14f) / 0.36f)
                val bounce = sin(PI * clamp01((t - 0.48f) / 0.14f)).toFloat()
                val toRitsu = clamp01((t - 0.52f) / 0.32f)
                val catchPop = hopArc(clamp01((t - 0.82f) / 0.18f))

                val nx = centerX - 60f * u
                val rx = centerX + 64f * u
                val startOrb = Offset(rx - 14f * u, groundY - 46f * u)
                val capTop = Offset(nx + 4f * u, groundY - 78f * u)
                val catchPt = Offset(rx - 6f * u, groundY - 52f * u)

                when {
                    t in 0.14f..0.50f -> {
                        val x = mix(startOrb.x, capTop.x, toNagi)
                        val y = mix(startOrb.y, capTop.y, toNagi) - 42f * u * sin(PI * toNagi).toFloat()
                        dewOrb = Offset(x, y)
                        dewAlpha = minOf(1f, toNagi * 6f)
                    }
                    t in 0.50f..0.85f -> {
                        val x = mix(capTop.x, catchPt.x, toRitsu)
                        val y = mix(capTop.y, catchPt.y, toRitsu) - 46f * u * sin(PI * toRitsu).toFloat()
                        dewOrb = Offset(x, y)
                        dewAlpha = minOf(1f, (1f - toRitsu) * 6f).coerceAtLeast(0.15f)
                    }
                }
                if (t in 0.48f..0.66f) {
                    splashAt = capTop
                    splashPhase = clamp01((t - 0.48f) / 0.18f)
                } else if (t >= 0.82f) {
                    splashAt = catchPt
                    splashPhase = clamp01((t - 0.82f) / 0.18f)
                }

                val trackY = if (dewOrb != null) -0.7f * sin(PI * (if (t < 0.5f) toNagi else toRitsu)).toFloat() else 0f
                nagi = nagi.copy(
                    x = nx + bounce * 6f * u,
                    y = groundY - bounce * 14f * u - catchPop * 8f * u,
                    scaleX = 1f - 0.06f * bounce,
                    scaleY = 1f + 0.08f * bounce,
                    hatTilt = -14f * bounce + 4f * catchPop,
                    sproutWave = 16f * bounce,
                    lookX = 0.85f,
                    lookY = trackY,
                    emote = when {
                        t >= 0.82f -> PlayEmote.Happy
                        t in 0.46f..0.68f -> PlayEmote.Starry
                        else -> PlayEmote.Focus
                    },
                    blush = if (t >= 0.48f) 0.75f else 0f,
                )
                ritsu = ritsu.copy(
                    x = rx - windup * 6f * u,
                    y = groundY - catchPop * 18f * u,
                    scaleX = 1f + 0.09f * windup - 0.06f * catchPop,
                    scaleY = 1f - 0.09f * windup + 0.08f * catchPop,
                    bodyRot = -14f * windup + 10f * catchPop,
                    lookX = -0.85f,
                    lookY = trackY,
                    emote = when {
                        t >= 0.82f -> PlayEmote.Wink
                        t in 0.48f..0.64f -> PlayEmote.Surprised
                        else -> PlayEmote.Focus
                    },
                    blush = if (t >= 0.80f) 0.8f else 0f,
                )
                if (t in 0.48f..0.72f) {
                    cues.add(PlayCue(CueKind.Sparkle, Offset(nx + 4f * u, groundY - 94f * u), sin(PI * clamp01((t - 0.48f) / 0.24f)).toFloat()))
                }
                if (t >= 0.80f) {
                    cues.add(PlayCue(CueKind.Sparkle, Offset(rx, groundY - 82f * u), sin(PI * clamp01((t - 0.80f) / 0.20f)).toFloat()))
                }
            }

            MascotPlaySet.CapingPeekaboo -> {
                // Set 3: Nagi hides under caping while Ritsu tiptoes closer with "?"; Nagi pops up with "!" -> both giggle!
                val hide = clamp01(t / 0.14f) * (1f - clamp01((t - 0.42f) / 0.08f))
                val creep = smoothstep(0.08f, 0.42f, t)
                val pop = hopArc(clamp01((t - 0.44f) / 0.24f))
                val startle = hopArc(clamp01((t - 0.47f) / 0.24f))
                val laugh = abs(sin(clamp01((t - 0.68f) / 0.32f) * 3f * PI.toFloat())) * if (t > 0.68f) 1f else 0f
                val wobble = if (hide > 0.3f) sin(t * 14f * PI.toFloat()) * 4f * hide else 0f

                nagi = nagi.copy(
                    x = centerX - 46f * u,
                    y = groundY - pop * 18f * u - laugh * 6f * u,
                    scaleX = 1f - 0.06f * pop,
                    scaleY = 1f + 0.08f * pop,
                    hatDrop = hide * 28f - pop * 7f,
                    hatTilt = wobble - pop * 12f,
                    lookX = 0.7f,
                    emote = when {
                        hide > 0.5f -> PlayEmote.Hidden
                        t in 0.44f..0.66f -> PlayEmote.Starry
                        else -> PlayEmote.Giggle
                    },
                    blush = if (t > 0.62f) 0.85f else 0f,
                )
                val rX = if (t < 0.46f) mix(68f, 22f, creep) else mix(22f, 58f, smoothstep(0.46f, 0.68f, t))
                ritsu = ritsu.copy(
                    x = centerX + rX * u,
                    y = groundY - (if (t < 0.44f) abs(sin(creep * 3f * PI.toFloat())) * 5f else startle * 24f + laugh * 7f) * u,
                    bodyRot = -11f * hide + 15f * startle,
                    lookX = -0.9f,
                    emote = when {
                        t < 0.46f -> PlayEmote.Peek
                        t in 0.46f..0.66f -> PlayEmote.Surprised
                        else -> PlayEmote.Giggle
                    },
                    blush = if (t > 0.66f) 0.85f else 0f,
                )
                if (t in 0.14f..0.42f) {
                    cues.add(PlayCue(CueKind.Question, Offset(ritsu.x + 2f * u, groundY - 76f * u), sin(PI * clamp01((t - 0.14f) / 0.28f)).toFloat()))
                }
                if (t in 0.45f..0.67f) {
                    cues.add(PlayCue(CueKind.Exclaim, Offset(ritsu.x + 10f * u, groundY - 84f * u), sin(PI * clamp01((t - 0.45f) / 0.22f)).toFloat()))
                }
                if (t > 0.66f) {
                    cues.add(PlayCue(CueKind.Sparkle, Offset(centerX + 4f * u, groundY - 86f * u), clamp01((t - 0.66f) / 0.20f)))
                }
            }

            MascotPlaySet.SproutWatering -> {
                // Set 4: Ritsu arcs sparkling drops onto Nagi's sprout; sprout shakes freshly & blooms a mini-flower!
                val approach = smoothstep(0f, 0.18f, t)
                val lean = sin(PI * clamp01((t - 0.08f) / 0.48f)).toFloat()
                waterArcPhase = clamp01((t - 0.12f) / 0.46f)
                val bloomT = smoothstep(0.46f, 0.72f, t)
                val perk = clamp01((t - 0.44f) / 0.40f)
                val sproutShake = if (perk > 0f) sin(perk * 4f * PI.toFloat()) * (1f - perk) * 18f else 0f
                val joyHop = hopArc(clamp01((t - 0.66f) / 0.28f))

                ritsu = ritsu.copy(
                    x = centerX + mix(62f, 44f, approach) * u - lean * 6f * u,
                    y = groundY - joyHop * 14f * u,
                    bodyRot = -15f * lean + 6f * joyHop,
                    lookX = -0.9f,
                    lookY = -0.35f * lean,
                    emote = when {
                        t >= 0.66f -> PlayEmote.Wink
                        t >= 0.50f -> PlayEmote.Happy
                        else -> PlayEmote.Focus
                    },
                    blush = if (t >= 0.64f) 0.75f else 0f,
                )
                nagi = nagi.copy(
                    x = centerX - 44f * u,
                    y = groundY - joyHop * 16f * u,
                    hatTilt = -7f * joyHop,
                    sproutWave = sproutShake,
                    bloom = bloomT,
                    lookX = 0.7f,
                    lookY = -0.6f * lean,
                    emote = when {
                        t >= 0.54f -> PlayEmote.Starry
                        t >= 0.44f -> PlayEmote.Surprised
                        else -> PlayEmote.Focus
                    },
                    blush = bloomT * 0.85f,
                )
                if (t > 0.50f) {
                    cues.add(PlayCue(CueKind.Sparkle, Offset(nagi.x + 2f * u, groundY - 94f * u), sin(PI * clamp01((t - 0.50f) / 0.44f)).toFloat()))
                }
                if (t > 0.70f) {
                    cues.add(PlayCue(CueKind.Heart, Offset(ritsu.x + 12f * u, groundY - 76f * u), clamp01((t - 0.70f) / 0.20f), 0.9f))
                }
            }

            MascotPlaySet.SpinDance -> {
                // Set 5: Figure-8 cross-weave dance -> joyful mid-air caping-to-drop high-five with music notes!
                if (t < 0.48f) {
                    val w = t / 0.48f
                    val angle = w * 2f * PI.toFloat()
                    val nx = centerX - 58f * u * cos(angle * 0.5f)
                    val rx = centerX + 58f * u * cos(angle * 0.5f)
                    val ny = groundY - abs(sin(angle)) * 12f * u
                    val ry = groundY - abs(sin(angle + 0.5f)) * 14f * u
                    ritsuBehind = sin(angle * 0.5f) > 0f
                    nagi = nagi.copy(
                        x = nx,
                        y = ny,
                        bodyRot = sin(angle) * 10f,
                        hatTilt = -sin(angle) * 12f,
                        lookX = if (rx >= nx) 0.7f else -0.7f,
                        emote = PlayEmote.Happy,
                        blush = 0.55f,
                    )
                    ritsu = ritsu.copy(
                        x = rx,
                        y = ry,
                        bodyRot = -sin(angle) * 12f,
                        lookX = if (nx >= rx) 0.7f else -0.7f,
                        emote = PlayEmote.Wink,
                        blush = 0.55f,
                    )
                    cues.add(PlayCue(CueKind.Note, Offset(centerX - 38f * u, groundY - (78f + 12f * w) * u), sin(PI * w).toFloat()))
                    cues.add(PlayCue(CueKind.Note, Offset(centerX + 42f * u, groundY - (72f + 14f * w) * u), sin(PI * w).toFloat(), 0.85f))
                } else {
                    val hi = clamp01((t - 0.48f) / 0.30f)
                    val settle = smoothstep(0.76f, 1f, t)
                    val meet = sin(PI * hi).toFloat()
                    val hop = hopArc(hi)
                    nagi = nagi.copy(
                        x = centerX + mix(58f, -46f, smoothstep(0.48f, 0.96f, t)) * u - meet * 12f * u,
                        y = groundY - hop * 24f * u,
                        bodyRot = -12f * meet,
                        hatTilt = -10f * meet,
                        lookX = if (t < 0.72f) -0.75f else 0.75f,
                        emote = if (hi in 0.35f..0.85f) PlayEmote.Starry else PlayEmote.Happy,
                        blush = 0.85f,
                    )
                    ritsu = ritsu.copy(
                        x = centerX + mix(-58f, 50f, smoothstep(0.48f, 0.96f, t)) * u + meet * 12f * u,
                        y = groundY - hop * 28f * u,
                        bodyRot = 14f * meet,
                        lookX = if (t < 0.72f) 0.75f else -0.75f,
                        emote = if (hi in 0.35f..0.85f) PlayEmote.Starry else PlayEmote.Wink,
                        blush = 0.85f,
                    )
                    if (hi in 0.30f..0.85f) {
                        cues.add(PlayCue(CueKind.Sparkle, Offset(centerX, groundY - 78f * u), sin(PI * clamp01((hi - 0.30f) / 0.55f)).toFloat(), 1.15f))
                    }
                    if (settle > 0.1f) {
                        cues.add(PlayCue(CueKind.Note, Offset(centerX + 12f * u, groundY - (76f + 10f * settle) * u), sin(PI * settle).toFloat()))
                    }
                }
            }

            MascotPlaySet.HideAndSlide -> {
                // Set 6: Ritsu zips BEHIND Nagi (z-order), peeks out left then right while Nagi searches with "?"!
                val nx = centerX - 6f * u
                when {
                    t < 0.30f -> {
                        val p = smoothstep(0f, 0.24f, t)
                        ritsuBehind = true
                        ritsu = ritsu.copy(
                            x = centerX + mix(68f, -44f, p) * u,
                            y = groundY - abs(sin(p * 3f * PI.toFloat())) * 7f * u,
                            bodyRot = -14f * (1f - p) - 10f * p,
                            lookX = 0.85f,
                            emote = if (p > 0.7f) PlayEmote.Peek else PlayEmote.Giggle,
                        )
                        nagi = nagi.copy(
                            x = nx,
                            y = groundY,
                            hatTilt = 6f * p,
                            lookX = 0.95f,
                            emote = PlayEmote.Focus,
                        )
                        if (t > 0.14f) {
                            cues.add(PlayCue(CueKind.Question, Offset(nx + 24f * u, groundY - 88f * u), clamp01((t - 0.14f) / 0.12f)))
                        }
                    }
                    t < 0.58f -> {
                        val p = smoothstep(0.30f, 0.54f, t)
                        ritsuBehind = true
                        ritsu = ritsu.copy(
                            x = centerX + mix(-44f, 44f, p) * u,
                            y = groundY - abs(sin(p * 3f * PI.toFloat())) * 8f * u,
                            bodyRot = 12f,
                            lookX = -0.85f,
                            emote = PlayEmote.Giggle,
                            blush = 0.7f,
                        )
                        nagi = nagi.copy(
                            x = nx,
                            y = groundY,
                            hatTilt = mix(6f, -7f, p),
                            lookX = mix(0.95f, -0.95f, smoothstep(0.32f, 0.48f, t)),
                            emote = PlayEmote.Focus,
                        )
                        cues.add(PlayCue(CueKind.Question, Offset(nx - 24f * u, groundY - 88f * u), sin(PI * clamp01((t - 0.32f) / 0.24f)).toFloat()))
                    }
                    t < 0.76f -> {
                        // Ritsu pops out front-right -> Nagi whips around surprised!
                        val p = smoothstep(0.58f, 0.74f, t)
                        val hop = hopArc(clamp01((t - 0.58f) / 0.18f))
                        ritsuBehind = false
                        ritsu = ritsu.copy(
                            x = centerX + mix(44f, 64f, p) * u,
                            y = groundY - hop * 20f * u,
                            bodyRot = 10f * hop,
                            lookX = -0.9f,
                            emote = PlayEmote.Wink,
                            blush = 0.75f,
                        )
                        nagi = nagi.copy(
                            x = nx - hop * 8f * u,
                            y = groundY - hop * 12f * u,
                            hatTilt = 12f * hop,
                            lookX = 0.95f,
                            emote = PlayEmote.Surprised,
                        )
                        cues.add(PlayCue(CueKind.Exclaim, Offset(nx + 4f * u, groundY - 92f * u), hop))
                    }
                    else -> {
                        val end = clamp01((t - 0.76f) / 0.24f)
                        val bounce = abs(sin(end * 2f * PI.toFloat()))
                        nagi = nagi.copy(
                            x = mix(nx, centerX - 38f * u, end),
                            y = groundY - bounce * 8f * u,
                            lookX = 0.8f,
                            emote = PlayEmote.Giggle,
                            blush = 0.85f,
                        )
                        ritsu = ritsu.copy(
                            x = centerX + 60f * u,
                            y = groundY - bounce * 10f * u,
                            lookX = -0.8f,
                            emote = PlayEmote.Happy,
                            blush = 0.85f,
                        )
                        cues.add(PlayCue(CueKind.Sparkle, Offset(centerX + 12f * u, groundY - 84f * u), sin(PI * end).toFloat()))
                    }
                }
            }

            MascotPlaySet.LeafCatch -> {
                // Set 7: A drifting leaf flutters down in an S-curve; both scurry beneath it until Nagi catches it on his caping!
                val fall = clamp01(t / 0.68f)
                val caught = t >= 0.68f
                val sway = sin(fall * 2.5f * PI.toFloat())
                val lx = centerX + (-20f + sway * 46f * (1f - 0.35f * fall)) * u
                val ly = mix(14f * u, groundY - 78f * u, smoothstep(0f, 1f, fall))
                val catchHop = hopArc(clamp01((t - 0.64f) / 0.24f))
                val cheerHop = hopArc(clamp01((t - 0.72f) / 0.26f))

                val nX = if (!caught) {
                    centerX + (-20f + sin((fall - 0.06f).coerceAtLeast(0f) * 2.5f * PI.toFloat()) * 42f * (1f - 0.35f * fall)) * u
                } else {
                    centerX - 20f * u + sin(2.5f * PI.toFloat()) * 46f * 0.65f * u
                }
                val nStep = if (!caught) abs(sin(fall * 7f * PI.toFloat())) else 0f
                nagi = nagi.copy(
                    x = nX,
                    y = groundY - nStep * 7f * u - catchHop * 16f * u,
                    scaleX = 1f - 0.05f * catchHop,
                    scaleY = 1f + 0.07f * catchHop,
                    hatTilt = if (!caught) cos(fall * 2.5f * PI.toFloat()) * 9f else -6f * catchHop,
                    lookX = if (!caught) ((lx - nX) / (30f * u)).coerceIn(-0.9f, 0.9f) else 0.45f,
                    lookY = if (!caught) -0.85f else -0.4f,
                    emote = if (caught) PlayEmote.Starry else PlayEmote.Focus,
                    blush = if (caught) 0.85f else 0f,
                )
                ritsu = ritsu.copy(
                    x = (nX + 64f * u).coerceAtMost(centerX + 86f * u),
                    y = groundY - nStep * 9f * u - cheerHop * 22f * u,
                    bodyRot = if (!caught) cos(fall * 2.5f * PI.toFloat()) * 11f else -10f * cheerHop,
                    lookX = -0.75f,
                    lookY = if (!caught) -0.85f else -0.2f,
                    emote = if (caught) PlayEmote.Happy else PlayEmote.Focus,
                    blush = if (caught) 0.8f else 0f,
                )
                leafAt = if (!caught) Offset(lx, ly) else Offset(nagi.x + 2f * u, nagi.y - 78f * u)
                leafRot = if (!caught) sway * 28f else -10f * catchHop
                leafAlpha = minOf(1f, t * 8f)
                if (!caught && fall > 0.08f) {
                    dustAt = Offset(nagi.x - 18f * u, groundY - 3f * u)
                    dustAlpha = 0.42f * sin(PI * fall).toFloat()
                }
                if (caught) {
                    cues.add(PlayCue(CueKind.Sparkle, Offset(nagi.x + 4f * u, groundY - 96f * u), sin(PI * clamp01((t - 0.68f) / 0.30f)).toFloat(), 1.1f))
                }
            }

            MascotPlaySet.SynchronizedCheer -> {
                // Set 8: Expressive alternate warm-up hops -> crouch -> synchronized starry duo celebration!
                val h1 = hopArc(clamp01(t / 0.30f))
                val h2 = hopArc(clamp01((t - 0.24f) / 0.30f))
                val crouch = sin(PI * clamp01((t - 0.52f) / 0.12f)).toFloat()
                val hBoth = hopArc(clamp01((t - 0.62f) / 0.34f))
                val nHop = maxOf(h1, hBoth)
                val rHop = maxOf(h2, hBoth)

                nagi = nagi.copy(
                    x = centerX - 44f * u,
                    y = groundY - nHop * 28f * u,
                    scaleX = 1f - 0.06f * nHop + 0.09f * crouch,
                    scaleY = 1f + 0.08f * nHop - 0.09f * crouch,
                    hatTilt = -11f * nHop,
                    sproutWave = 14f * hBoth,
                    lookX = 0.45f,
                    emote = when {
                        t >= 0.64f -> PlayEmote.Starry
                        h1 > 0.25f -> PlayEmote.Wink
                        else -> PlayEmote.Happy
                    },
                    blush = if (t >= 0.60f) 0.85f else 0.4f,
                )
                ritsu = ritsu.copy(
                    x = centerX + 48f * u,
                    y = groundY - rHop * 32f * u,
                    scaleX = 1f - 0.07f * rHop + 0.10f * crouch,
                    scaleY = 1f + 0.09f * rHop - 0.10f * crouch,
                    bodyRot = -9f * rHop,
                    lookX = -0.45f,
                    emote = when {
                        t >= 0.64f -> PlayEmote.Giggle
                        h2 > 0.25f -> PlayEmote.Starry
                        else -> PlayEmote.Happy
                    },
                    blush = if (t >= 0.60f) 0.85f else 0.4f,
                )
                if (t > 0.64f) {
                    val p = clamp01((t - 0.64f) / 0.34f)
                    cues.add(PlayCue(CueKind.Heart, Offset(centerX + 2f * u, groundY - (72f + 16f * p) * u), sin(PI * p).toFloat()))
                    cues.add(PlayCue(CueKind.Sparkle, Offset(centerX - 44f * u, groundY - 92f * u), sin(PI * p).toFloat(), 0.9f))
                }
            }
        }

        // Subtle soft ground mist line so running & chasing feel grounded
        drawRoundRect(
            color = (if (dark) Color.White else Color(0xFF18211B)).copy(alpha = if (dark) 0.07f else 0.06f),
            topLeft = Offset(centerX - 118f * u, groundY - 1.5f * u),
            size = Size(236f * u, 3f * u),
            cornerRadius = CornerRadius(2f * u, 2f * u),
        )

        // Speed lines behind sprinting mascots (TagChase)
        if (speedAlpha > 0.04f && speedDir != 0f) {
            val lineColor = (if (dark) Color(0xFFE4F2C9) else Color(0xFF4B7A45)).copy(alpha = speedAlpha * 0.45f)
            for (k in 0..2) {
                val len = (18f + k * 7f) * u
                val yOff = speedTrailY + (k - 1) * 11f * u
                val x0 = speedTrailX - speedDir * (k * 6f) * u
                drawLine(lineColor, Offset(x0, yOff), Offset(x0 - speedDir * len, yOff), 2f * u, cap = StrokeCap.Round)
            }
        }

        // Tiny dust puffs under running feet
        if (dustAt != null && dustAlpha > 0.04f) {
            val puffColor = (if (dark) Color(0xFFD5E1CE) else Color(0xFF6B7B6F)).copy(alpha = dustAlpha * 0.45f)
            drawCircle(puffColor, 4.2f * u, dustAt)
            drawCircle(puffColor.copy(alpha = puffColor.alpha * 0.65f), 2.8f * u, dustAt + Offset(-8f * u, -4f * u))
        }

        // Draw Nagi & Ritsu with dynamic depth z-order (e.g. Ritsu ducks behind Nagi in HideAndSlide & SpinDance!)
        if (ritsuBehind) {
            drawPlayRitsu(ritsu, 50f * u, dark, warnColor, sunColor, scratchPath)
            drawPlayNagi(nagi, 82f * u, dark, warnColor, sunColor, scratchPath)
        } else {
            drawPlayNagi(nagi, 82f * u, dark, warnColor, sunColor, scratchPath)
            drawPlayRitsu(ritsu, 50f * u, dark, warnColor, sunColor, scratchPath)
        }

        // Watering arc droplets (SproutWatering)
        if (waterArcPhase > 0f && waterArcPhase < 1f) {
            val from = Offset(ritsu.x - 10f * u, ritsu.y - 44f * u)
            val to = Offset(nagi.x + 2f * u, nagi.y - 72f * u)
            for (i in 0..3) {
                val q = clamp01((waterArcPhase - i * 0.13f) / 0.56f)
                if (q <= 0f || q >= 1f) continue
                val px = mix(from.x, to.x, q)
                val py = mix(from.y, to.y, q) - 24f * u * sin(PI * q).toFloat()
                val a = minOf(1f, q * 5f, (1f - q) * 5f)
                drawCircle(waterColor.copy(alpha = a), 3.3f * u, Offset(px, py))
            }
        }

        // Bouncing dewdrop orb & splash rings (DewdropCatch)
        if (dewOrb != null && dewAlpha > 0.04f) {
            drawCircle(waterColor.copy(alpha = dewAlpha * 0.25f), 9.5f * u, dewOrb)
            drawCircle(waterColor.copy(alpha = dewAlpha), 5.4f * u, dewOrb)
            drawCircle(Color.White.copy(alpha = dewAlpha * 0.78f), 1.8f * u, dewOrb + Offset(-1.6f * u, -1.6f * u))
        }
        if (splashAt != null && splashPhase in 0.01f..0.99f) {
            val ringAlpha = (1f - splashPhase) * 0.7f
            drawCircle(waterColor.copy(alpha = ringAlpha), (5f + 13f * splashPhase) * u, splashAt, style = Stroke(1.8f * u))
        }

        // Drifting catchable leaf (LeafCatch)
        if (leafAt != null && leafAlpha > 0.04f) {
            withTransform({
                translate(leafAt.x, leafAt.y)
                rotate(leafRot, Offset.Zero)
            }) {
                drawOval(leafColor.copy(alpha = leafAlpha), Offset(-8f * u, -4.2f * u), Size(16f * u, 8.4f * u))
                drawLine(leafLightColor.copy(alpha = leafAlpha * 0.85f), Offset(-6f * u, 0f), Offset(6f * u, 0f), 1.4f * u, cap = StrokeCap.Round)
            }
        }

        // Expressive floating emote cues (?, !, ♪, ♥, ✦)
        for (cue in cues) {
            if (cue.alpha <= 0.04f) continue
            drawPlayCue(cue, u, sunColor, warnColor, waterColor, dark, scratchPath)
        }
    }
}

private fun DrawScope.drawPlayCue(
    cue: PlayCue,
    u: Float,
    sunColor: Color,
    warnColor: Color,
    waterColor: Color,
    dark: Boolean,
    path: Path,
) {
    val s = u * cue.scale
    val a = cue.alpha.coerceIn(0f, 1f)
    when (cue.kind) {
        CueKind.Sparkle -> {
            val c = sunColor.copy(alpha = a * 0.9f)
            for (k in 0..2) {
                val ang = (-55f + k * 55f) * (PI / 180.0)
                val r0 = 6f * s
                val r1 = (12f + 4f * a) * s
                drawLine(
                    c,
                    Offset(cue.at.x + (sin(ang) * r0).toFloat(), cue.at.y - (cos(ang) * r0).toFloat()),
                    Offset(cue.at.x + (sin(ang) * r1).toFloat(), cue.at.y - (cos(ang) * r1).toFloat()),
                    strokeWidth = 2.2f * s,
                    cap = StrokeCap.Round,
                )
            }
        }
        CueKind.Question -> {
            val c = (if (dark) Color(0xFFE4F2C9) else waterColor).copy(alpha = a * 0.92f)
            path.reset()
            path.moveTo(cue.at.x - 4.2f * s, cue.at.y - 6f * s)
            path.cubicTo(
                cue.at.x - 4.2f * s, cue.at.y - 12f * s,
                cue.at.x + 5.2f * s, cue.at.y - 12f * s,
                cue.at.x + 4.2f * s, cue.at.y - 6f * s,
            )
            path.quadraticTo(cue.at.x + 3.6f * s, cue.at.y - 2.5f * s, cue.at.x, cue.at.y - 1.2f * s)
            drawPath(path, c, style = Stroke(2.4f * s, cap = StrokeCap.Round))
            drawCircle(c, 1.5f * s, Offset(cue.at.x, cue.at.y + 3.2f * s))
        }
        CueKind.Exclaim -> {
            val c = warnColor.copy(alpha = a * 0.95f)
            drawLine(c, Offset(cue.at.x, cue.at.y - 10.5f * s), Offset(cue.at.x, cue.at.y - 1.8f * s), 2.8f * s, cap = StrokeCap.Round)
            drawCircle(c, 1.6f * s, Offset(cue.at.x, cue.at.y + 3.2f * s))
        }
        CueKind.Heart -> {
            val c = warnColor.copy(alpha = a * 0.85f)
            path.reset()
            path.moveTo(cue.at.x, cue.at.y + 5f * s)
            path.cubicTo(
                cue.at.x - 8f * s, cue.at.y - 0.5f * s,
                cue.at.x - 7f * s, cue.at.y - 8f * s,
                cue.at.x, cue.at.y - 3.2f * s,
            )
            path.cubicTo(
                cue.at.x + 7f * s, cue.at.y - 8f * s,
                cue.at.x + 8f * s, cue.at.y - 0.5f * s,
                cue.at.x, cue.at.y + 5f * s,
            )
            path.close()
            drawPath(path, c)
        }
        CueKind.Note -> {
            val c = sunColor.copy(alpha = a * 0.92f)
            drawOval(c, Offset(cue.at.x - 5.5f * s, cue.at.y + 0.5f * s), Size(6.5f * s, 4.6f * s))
            drawLine(c, Offset(cue.at.x + 0.5f * s, cue.at.y + 2f * s), Offset(cue.at.x + 0.5f * s, cue.at.y - 9.5f * s), 2f * s, cap = StrokeCap.Round)
            drawLine(c, Offset(cue.at.x + 0.5f * s, cue.at.y - 9.5f * s), Offset(cue.at.x + 6f * s, cue.at.y - 6.8f * s), 2f * s, cap = StrokeCap.Round)
        }
    }
}

private fun hopArc(p: Float): Float = if (p <= 0f || p >= 1f) 0f else sin(PI * p).toFloat()

private fun DrawScope.drawPlayNagi(
    st: PlayState,
    widthPx: Float,
    dark: Boolean,
    warnColor: Color,
    sunColor: Color,
    eyePath: Path,
) {
    val s = widthPx / 188f
    val heightPx = 174f * s
    val left = st.x - widthPx / 2f
    val top = st.y - heightPx
    val faceColor = if (dark) Color(0xFF4A574E) else Color(0xFF1B2A20)
    val eyeColor = Color(0xFFF3F5EE)
    val hatA = if (dark) Color(0xFF7E9C78) else Color(0xFF2F5A3C)
    val hatB = if (dark) Color(0xFF90AE89) else Color(0xFF3C6A47)
    val weave = if (dark) Color(0xBFB3CBA8) else Color(0xBF4B7A45)
    val brim = if (dark) Color(0xFFE4F2C9) else Color(0xFFC3DF95)
    val stem = if (dark) Color(0xFF9DB78E) else Color(0xFF4D7A3E)
    val leafA = if (dark) Color(0xFFA9C495) else Color(0xFF6E9A52)
    val leafB = if (dark) Color(0xFFE4F2C9) else Color(0xFFC3DF95)
    val shadow = if (dark) Color(0x66000000) else Color(0x1F18211B)

    // Ground shadow stays on floor and softens subtly when jumping
    val liftShare = clamp01((size.height * 0.88f - st.y) / (40f * s.coerceAtLeast(0.1f)))
    drawOval(
        shadow.copy(alpha = shadow.alpha * (1f - liftShare * 0.45f)),
        Offset(st.x - 36f * s * (1f - liftShare * 0.25f), size.height * 0.88f - 4f * s),
        Size(72f * s * (1f - liftShare * 0.25f), 8f * s),
    )

    withTransform({
        translate(left, top)
        scale(s, s, Offset.Zero)
        translate(-26f, -16f)
        scale(st.scaleX, st.scaleY, Offset(120f, 180f))
        rotate(st.bodyRot, Offset(120f, 150f))
    }) {
        drawPath(PLAY_NAGI_FACE, faceColor)
        if (st.blush > 0.02f) {
            val cheek = warnColor.copy(alpha = 0.28f * st.blush)
            drawOval(cheek, Offset(82f, 145f), Size(16f, 9f))
            drawOval(cheek, Offset(140f, 143f), Size(16f, 9f))
        }
        drawPlayEyes(104.5f, 135.5f, 133.5f, 133.5f, st, eyeColor, sunColor, eyePath)
        withTransform({
            translate(0f, st.hatDrop)
            rotate(st.hatTilt, Offset(120f, 118f))
        }) {
            drawPath(PLAY_HAT_A, hatA)
            drawPath(PLAY_HAT_B, hatB)
            drawPath(PLAY_HAT_WEAVE, weave, style = Stroke(1.6f))
            drawPath(PLAY_HAT_BRIM, brim, style = Stroke(3f, cap = StrokeCap.Round))
            withTransform({ rotate(st.sproutWave, Offset(120f, 52f)) }) {
                drawPath(PLAY_STEM, stem, style = Stroke(3.2f, cap = StrokeCap.Round))
                drawPath(PLAY_LEAF_L, leafA)
                drawPath(PLAY_LEAF_R, leafB)
                if (st.bloom > 0.05f) {
                    val bud = Offset(124f, 30f)
                    val k = st.bloom
                    val petalColor = Color(0xFFF7F8F2).copy(alpha = k)
                    for (j in 0 until 5) {
                        val ang = 2f * PI.toFloat() * j / 5f
                        drawCircle(petalColor, 4.6f * k, bud + Offset(cos(ang) * 5.2f * k, sin(ang) * 5.2f * k))
                    }
                    drawCircle(sunColor.copy(alpha = k), 3.4f * k, bud)
                }
            }
        }
    }
}

private fun DrawScope.drawPlayRitsu(
    st: PlayState,
    widthPx: Float,
    dark: Boolean,
    warnColor: Color,
    sunColor: Color,
    eyePath: Path,
) {
    val s = widthPx / 152f
    val heightPx = 190f * s
    val left = st.x - widthPx / 2f
    val top = st.y - heightPx
    val drop = if (dark) Color(0xFF5A9BB2) else Color(0xFF2E6E84)
    val deep = if (dark) Color(0xFF477F94) else Color(0xFF245A6C)
    val shine = if (dark) Color(0xFFC6E2EA) else Color(0xFF9CC3CF)
    val eyeColor = Color(0xFFF3F5EE)
    val shadow = if (dark) Color(0x66000000) else Color(0x1F18211B)

    val liftShare = clamp01((size.height * 0.88f - st.y) / (40f * s.coerceAtLeast(0.1f)))
    drawOval(
        shadow.copy(alpha = shadow.alpha * (1f - liftShare * 0.45f)),
        Offset(st.x - 32f * s * (1f - liftShare * 0.25f), size.height * 0.88f - 4f * s),
        Size(64f * s * (1f - liftShare * 0.25f), 8f * s),
    )

    withTransform({
        translate(left, top)
        scale(s, s, Offset.Zero)
        translate(-44f, -14f)
        scale(st.scaleX, st.scaleY, Offset(120f, 194f))
        rotate(st.bodyRot, Offset(120f, 145f))
    }) {
        drawPath(PLAY_DROP, drop)
        drawPath(PLAY_DROP_DEEP, deep)
        drawPath(PLAY_DROP_SHINE, shine.copy(alpha = 0.65f), style = Stroke(4.5f, cap = StrokeCap.Round))
        if (st.blush > 0.02f) {
            val cheek = warnColor.copy(alpha = 0.26f * st.blush)
            drawOval(cheek, Offset(96f, 148f), Size(15f, 9f))
            drawOval(cheek, Offset(146f, 146f), Size(15f, 9f))
        }
        drawPlayEyes(117.5f, 136f, 142.5f, 134f, st, eyeColor, sunColor, eyePath)
    }
}

private fun DrawScope.drawPlayEyes(
    lx: Float,
    ly: Float,
    rx: Float,
    ry: Float,
    st: PlayState,
    eyeColor: Color,
    sunColor: Color,
    path: Path,
) {
    val dx = st.lookX * 5.2f
    val dy = st.lookY * 3.6f
    val coords = listOf(Triple(lx + dx, ly + dy, false), Triple(rx + dx, ry + dy, true))
    for ((cx, cy, isRight) in coords) {
        when (st.emote) {
            PlayEmote.Happy -> {
                path.reset()
                path.moveTo(cx - 6.2f, cy + 4f)
                path.quadraticTo(cx, cy - 9.2f, cx + 6.2f, cy + 4f)
                drawPath(path, eyeColor, style = Stroke(4.5f, cap = StrokeCap.Round))
            }
            PlayEmote.Wink -> if (isRight) {
                path.reset()
                path.moveTo(cx - 6.2f, cy + 3.5f)
                path.quadraticTo(cx, cy - 8.5f, cx + 6.2f, cy + 3.5f)
                drawPath(path, eyeColor, style = Stroke(4.5f, cap = StrokeCap.Round))
            } else {
                drawRoundRect(eyeColor, Offset(cx - 5.5f, cy - 9.5f), Size(11f, 19f), CornerRadius(5.5f, 5.5f))
            }
            PlayEmote.Giggle -> {
                path.reset()
                if (!isRight) {
                    path.moveTo(cx - 5.5f, cy - 5.5f)
                    path.lineTo(cx + 5.5f, cy)
                    path.lineTo(cx - 5.5f, cy + 5.5f)
                } else {
                    path.moveTo(cx + 5.5f, cy - 5.5f)
                    path.lineTo(cx - 5.5f, cy)
                    path.lineTo(cx + 5.5f, cy + 5.5f)
                }
                drawPath(path, eyeColor, style = Stroke(4.2f, cap = StrokeCap.Round))
            }
            PlayEmote.Hidden -> {
                path.reset()
                path.moveTo(cx - 6f, cy)
                path.quadraticTo(cx, cy + 7f, cx + 6f, cy)
                drawPath(path, eyeColor, style = Stroke(4.5f, cap = StrokeCap.Round))
            }
            PlayEmote.Starry -> {
                val w = 13f
                val h = 21.5f
                drawRoundRect(eyeColor, Offset(cx - w / 2f, cy - h / 2f), Size(w, h), CornerRadius(w / 2f, w / 2f))
                drawCircle(sunColor, 3.6f, Offset(cx + 1.4f, cy - 3.6f))
                drawCircle(Color.White, 1.8f, Offset(cx - 2f, cy + 4f))
            }
            PlayEmote.Focus -> {
                val w = 11.5f
                val h = 13f
                drawRoundRect(eyeColor, Offset(cx - w / 2f, cy - h / 2f + 1.5f), Size(w, h), CornerRadius(w / 2f, w / 2f))
            }
            PlayEmote.Peek -> {
                val w = 11f
                val h = 11f
                drawRoundRect(eyeColor, Offset(cx - w / 2f, cy - h / 2f + 2f), Size(w, h), CornerRadius(w / 2f, w / 2f))
            }
            PlayEmote.Surprised -> {
                val w = 13.8f
                val h = 23f
                drawRoundRect(eyeColor, Offset(cx - w / 2f, cy - h / 2f), Size(w, h), CornerRadius(w / 2f, w / 2f))
            }
            PlayEmote.Neutral -> {
                val w = 11f
                val h = (19f * (1f - 0.85f * st.blink)).coerceAtLeast(2.6f)
                val r = minOf(w, h) / 2f
                drawRoundRect(eyeColor, Offset(cx - w / 2f, cy - h / 2f), Size(w, h), CornerRadius(r, r))
            }
        }
    }
}
