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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Native 60fps loading choreography chosen by Maliq (2026-12-07):
 * 1) App Launch Loading (Opsi 1 — "Tunas & Tirai"): zero-blink handoff from Android system splash, botanical brim/sprout
 *    wake + capsule eye blink + Fraunces wordmark clip-reveal + progress bar + smooth rounded-curtain lift.
 * 2) Login -> Dashboard Loading (Opsi 3 — "Kabut Pagi"): frosted morning-fog curtain with 3 live telemetry bars +
 *    5 rotating playful Nagi & Ritsu sets (Hop, Chase, Peekaboo, Watering, Nudge), evaporating upward into Hari ini.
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
 * Five rotating playful mascot scenes shown inside the Login -> Dashboard morning-fog loading screen.
 * Each login cycles cleanly through all 5 sets without ever repeating the same set twice in a row.
 */
internal enum class MascotPlaySet {
    JoyfulHop,      // 1. Loncat ceria bergantian + lompatan bareng
    PlayfulChase,   // 2. Kejar-kejaran lincah kiri-kanan
    CapingPeekaboo, // 3. Cilukba caping Nagi + reaksi Ritsu
    WateringPlay,   // 4. Ritsu menyiram tunas caping Nagi
    FriendlyNudge,  // 5. Bercanda senggolan lembut
}

internal object MascotPlayRotation {
    private val cursor = AtomicInteger(0)
    fun next(): MascotPlaySet {
        val entries = MascotPlaySet.entries
        return entries[cursor.getAndIncrement() % entries.size]
    }
    internal fun resetForTest() { cursor.set(0) }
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
 * Opsi 3 — Login -> Dashboard Loading ("Kabut Pagi + 3 Bar Telemetri + 5 Set Maskot Bermain"):
 * Frosted morning-fog curtain sweeps smoothly from bottom, plays one of 5 rotating Nagi & Ritsu playful sets
 * while 3 sensor telemetry bars fill smoothly, then evaporates upward cleanly into Hari ini.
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
    val greetingTitle = if (firstName.isNotBlank()) "Membuka kebun\n$firstName…" else "Membuka kebun\nTane…"

    LaunchedEffect(playSet) {
        try {
            // Phase 1 (320 ms): frosted fog curtain sweeps smoothly upward from bottom
            rise.animateTo(1f, tween(320, easing = CurtainEase))
            // Phase 2 (1180 ms): Nagi & Ritsu play set + 3 live telemetry bars + diagonal sunbeam
            play.animateTo(1f, tween(1180, easing = LinearEasing))
            // Phase 3 (520 ms): morning fog evaporates upward cleanly into Hari ini
            clear.animateTo(1f, tween(520, easing = AppleEase))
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
            // 5-Set Animated Mascot Play Stage (Nagi & Ritsu playing!)
            val stageIn = AppleEase.transform(clamp01(t / 0.20f))
            MascotPlayStage(
                playSet = playSet,
                progress = { t },
                dark = p.dark,
                waterColor = p.water,
                sunColor = p.sun,
                modifier = Modifier
                    .size(width = 240.dp, height = 112.dp)
                    .graphicsLayer {
                        alpha = stageIn
                        translationY = (1f - stageIn) * 14.dp.toPx()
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
                    .width(236.dp)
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

@Composable private fun TelemetryLoadingRow(
    label: String,
    fill: Float,
    color: Color,
    track: Color,
    ink: Color,
    valueText: String,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.width(82.dp), style = T.caption, color = ink, maxLines = 1)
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
        Text(valueText, Modifier.width(42.dp), style = T.caption, color = ink, textAlign = TextAlign.End, maxLines = 1)
    }
}

// ---------- Single-Canvas 60fps 5-Set Mascot Play Renderer (zero recomposition per frame) ----------

private data class PlayState(
    val x: Float = 0f,
    val y: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val bodyRot: Float = 0f,
    val hatDrop: Float = 0f,
    val hatTilt: Float = 0f,
    val sproutWave: Float = 0f,
    val lookX: Float = 0f,
    val lookY: Float = 0f,
    val happy: Boolean = false,
    val surprised: Boolean = false,
    val hidden: Boolean = false,
)

@Composable private fun MascotPlayStage(
    playSet: MascotPlaySet,
    progress: () -> Float,
    dark: Boolean,
    waterColor: Color,
    sunColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val t = progress()
        val u = size.height / 112f // responsive scale unit
        val groundY = size.height * 0.88f
        val centerX = size.width / 2f

        var nagi = PlayState(x = centerX - 38f * u, y = groundY)
        var ritsu = PlayState(x = centerX + 42f * u, y = groundY)
        var dropsPhase = -1f
        var sparkleAt: Offset? = null
        var sparkleAlpha = 0f

        when (playSet) {
            MascotPlaySet.JoyfulHop -> {
                // Set 1: Alternating joyful hops -> synchronized duo hop!
                val h1 = hopArc(clamp01(t / 0.36f))
                val h2 = hopArc(clamp01((t - 0.26f) / 0.36f))
                val hBoth = hopArc(clamp01((t - 0.58f) / 0.38f))
                val nHop = maxOf(h1, hBoth)
                val rHop = maxOf(h2, hBoth)
                nagi = nagi.copy(
                    y = groundY - nHop * 26f * u,
                    scaleX = 1f - 0.06f * nHop + 0.05f * landingSquash(clamp01(t / 0.36f)),
                    scaleY = 1f + 0.07f * nHop - 0.05f * landingSquash(clamp01(t / 0.36f)),
                    hatTilt = -9f * nHop,
                    lookX = 0.35f,
                    happy = nHop > 0.25f || t > 0.62f,
                )
                ritsu = ritsu.copy(
                    y = groundY - rHop * 30f * u,
                    scaleX = 1f - 0.07f * rHop + 0.06f * landingSquash(clamp01((t - 0.26f) / 0.36f)),
                    scaleY = 1f + 0.08f * rHop - 0.06f * landingSquash(clamp01((t - 0.26f) / 0.36f)),
                    bodyRot = -6f * rHop,
                    lookX = -0.35f,
                    happy = rHop > 0.25f || t > 0.62f,
                )
                if (hBoth > 0.4f) {
                    sparkleAt = Offset(centerX, groundY - 68f * u)
                    sparkleAlpha = sin(PI * clamp01((t - 0.62f) / 0.30f)).toFloat()
                }
            }

            MascotPlaySet.PlayfulChase -> {
                // Set 2: Ritsu zooms left -> right -> loops playfully while Nagi chases after!
                val rWave = sin(t * 2f * PI.toFloat() * 1.15f)
                val nWave = sin(((t - 0.14f).coerceAtLeast(0f)) * 2f * PI.toFloat() * 1.15f)
                val rDir = cos(t * 2f * PI.toFloat() * 1.15f)
                val nDir = cos(((t - 0.14f).coerceAtLeast(0f)) * 2f * PI.toFloat() * 1.15f)
                val rStep = abs(sin(t * 6f * PI.toFloat()))
                val nStep = abs(sin(t * 6f * PI.toFloat() + 0.8f))
                ritsu = ritsu.copy(
                    x = centerX + rWave * 74f * u,
                    y = groundY - rStep * 11f * u,
                    bodyRot = rDir * 14f,
                    lookX = if (rDir >= 0f) 0.8f else -0.8f,
                    happy = true,
                )
                nagi = nagi.copy(
                    x = centerX + nWave * 66f * u - 14f * u,
                    y = groundY - nStep * 9f * u,
                    hatTilt = nDir * 11f,
                    lookX = if (ritsu.x >= nagi.x) 0.9f else -0.9f,
                    happy = t > 0.55f,
                )
            }

            MascotPlaySet.CapingPeekaboo -> {
                // Set 3: Nagi pulls caping down (0..0.44), then POPS up! Ritsu peeks curiously then jumps happily.
                val hide = clamp01(t / 0.18f) * (1f - clamp01((t - 0.42f) / 0.12f))
                val pop = hopArc(clamp01((t - 0.44f) / 0.34f))
                val rReact = hopArc(clamp01((t - 0.48f) / 0.34f))
                nagi = nagi.copy(
                    y = groundY - pop * 16f * u,
                    hatDrop = hide * 28f - pop * 7f,
                    hatTilt = hide * 4f - pop * 11f,
                    hidden = hide > 0.55f,
                    surprised = t in 0.46f..0.60f,
                    happy = t > 0.60f,
                )
                ritsu = ritsu.copy(
                    x = centerX + mix(42f, 24f, hide) * u + rReact * 10f * u,
                    y = groundY - rReact * 22f * u,
                    bodyRot = -10f * hide + 8f * rReact,
                    lookX = -0.9f,
                    surprised = t in 0.48f..0.62f,
                    happy = t > 0.62f,
                )
                if (t > 0.46f && t < 0.82f) {
                    sparkleAt = Offset(nagi.x + 8f * u, groundY - 72f * u)
                    sparkleAlpha = sin(PI * clamp01((t - 0.46f) / 0.36f)).toFloat()
                }
            }

            MascotPlaySet.WateringPlay -> {
                // Set 4: Ritsu arcs 3 water drops onto Nagi's sprout; sprout shakes freshly & both smile!
                val lean = sin(PI * clamp01(t / 0.58f)).toFloat()
                dropsPhase = clamp01((t - 0.12f) / 0.56f)
                val perk = clamp01((t - 0.46f) / 0.48f)
                val sproutShake = if (perk > 0f) sin(perk * 4f * PI.toFloat()) * (1f - perk) * 18f else 0f
                val joyHop = hopArc(clamp01((t - 0.58f) / 0.34f))
                ritsu = ritsu.copy(
                    x = centerX + 46f * u - lean * 8f * u,
                    y = groundY - joyHop * 14f * u,
                    bodyRot = -14f * lean,
                    lookX = -0.9f,
                    lookY = -0.3f * lean,
                    happy = t > 0.56f,
                )
                nagi = nagi.copy(
                    x = centerX - 36f * u,
                    y = groundY - joyHop * 16f * u,
                    hatTilt = -6f * joyHop,
                    sproutWave = sproutShake,
                    lookX = 0.7f,
                    lookY = -0.5f * lean,
                    happy = t > 0.50f,
                )
                if (t > 0.48f && t < 0.88f) {
                    sparkleAt = Offset(nagi.x, groundY - 76f * u)
                    sparkleAlpha = sin(PI * clamp01((t - 0.48f) / 0.40f)).toFloat()
                }
            }

            MascotPlaySet.FriendlyNudge -> {
                // Set 5: Ritsu scoots in to nudge Nagi playfully, recoils smiling; Nagi turns & nudges back!
                val nudge1 = sin(PI * clamp01((t - 0.08f) / 0.34f)).toFloat()
                val recoil = sin(PI * clamp01((t - 0.22f) / 0.28f)).toFloat()
                val nudge2 = sin(PI * clamp01((t - 0.54f) / 0.34f)).toFloat()
                ritsu = ritsu.copy(
                    x = centerX + (44f - nudge1 * 40f + nudge2 * 14f) * u,
                    y = groundY - nudge1 * 6f * u - nudge2 * 10f * u,
                    bodyRot = -14f * nudge1 + 10f * nudge2,
                    lookX = -0.8f,
                    happy = t > 0.30f,
                )
                nagi = nagi.copy(
                    x = centerX + (-38f - recoil * 14f + nudge2 * 22f) * u,
                    y = groundY - nudge2 * 8f * u,
                    hatTilt = -12f * recoil + 10f * nudge2,
                    lookX = 0.85f,
                    surprised = t in 0.22f..0.40f,
                    happy = t > 0.44f,
                )
                if (nudge1 > 0.7f || nudge2 > 0.65f) {
                    sparkleAt = Offset(centerX + 2f * u, groundY - 46f * u)
                    sparkleAlpha = maxOf(nudge1, nudge2) * 0.85f
                }
            }
        }

        // Draw Nagi & Ritsu cleanly in a single Canvas draw pass
        drawPlayNagi(nagi, 82f * u, dark)
        drawPlayRitsu(ritsu, 48f * u, dark)

        // Optional water drops (Set 4 — WateringPlay)
        if (dropsPhase > 0f && dropsPhase < 1f) {
            val from = Offset(ritsu.x - 10f * u, ritsu.y - 44f * u)
            val to = Offset(nagi.x + 2f * u, nagi.y - 68f * u)
            for (i in 0..2) {
                val q = clamp01((dropsPhase - i * 0.16f) / 0.62f)
                if (q <= 0f || q >= 1f) continue
                val px = mix(from.x, to.x, q)
                val py = mix(from.y, to.y, q) - 22f * u * sin(PI * q).toFloat()
                val a = minOf(1f, q * 5f, (1f - q) * 5f)
                drawCircle(waterColor.copy(alpha = a), 3.4f * u, Offset(px, py))
            }
        }

        // Joyful minimal sparkle burst
        if (sparkleAt != null && sparkleAlpha > 0.05f) {
            val c = sunColor.copy(alpha = sparkleAlpha * 0.85f)
            for (k in 0..2) {
                val ang = (-55f + k * 55f) * (PI / 180.0)
                val r0 = 7f * u
                val r1 = (13f + 4f * sparkleAlpha) * u
                drawLine(
                    c,
                    Offset(sparkleAt.x + (sin(ang) * r0).toFloat(), sparkleAt.y - (cos(ang) * r0).toFloat()),
                    Offset(sparkleAt.x + (sin(ang) * r1).toFloat(), sparkleAt.y - (cos(ang) * r1).toFloat()),
                    strokeWidth = 2.2f * u,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

private fun hopArc(p: Float): Float = if (p <= 0f || p >= 1f) 0f else sin(PI * p).toFloat()
private fun landingSquash(p: Float): Float = if (p in 0.82f..1f) sin(PI * ((p - 0.82f) / 0.18f)).toFloat() else 0f

private fun DrawScope.drawPlayNagi(st: PlayState, widthPx: Float, dark: Boolean) {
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
        drawPlayEyes(104.5f, 135.5f, 133.5f, 133.5f, st, eyeColor)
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
            }
        }
    }
}

private fun DrawScope.drawPlayRitsu(st: PlayState, widthPx: Float, dark: Boolean) {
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
        drawPlayEyes(117.5f, 136f, 142.5f, 134f, st, eyeColor)
    }
}

private fun DrawScope.drawPlayEyes(lx: Float, ly: Float, rx: Float, ry: Float, st: PlayState, eyeColor: Color) {
    val dx = st.lookX * 5f
    val dy = st.lookY * 3.5f
    for ((cx, cy) in listOf(lx + dx to ly + dy, rx + dx to ry + dy)) {
        when {
            st.happy -> drawPath(
                Path().apply { moveTo(cx - 6f, cy + 4f); quadraticTo(cx, cy - 9f, cx + 6f, cy + 4f) },
                eyeColor,
                style = Stroke(4.5f, cap = StrokeCap.Round),
            )
            st.hidden -> drawPath(
                Path().apply { moveTo(cx - 6f, cy); quadraticTo(cx, cy + 7f, cx + 6f, cy) },
                eyeColor,
                style = Stroke(4.5f, cap = StrokeCap.Round),
            )
            else -> {
                val w = if (st.surprised) 13.5f else 11f
                val h = if (st.surprised) 22.5f else 19f
                val r = w / 2f
                drawRoundRect(eyeColor, Offset(cx - w / 2f, cy - h / 2f), Size(w, h), CornerRadius(r, r))
            }
        }
    }
}
