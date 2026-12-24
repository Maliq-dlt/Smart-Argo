package id.smartagro.app

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.Job
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SmoothCrossfadeEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * The appearance chosen in Akun › Tampilan: 0 follows the phone, 1 is light, 2 is dark. Kept in its own preferences so
 * signing out keeps it. On a switch, a picture of the screen as it was is faded out seamlessly over the new one,
 * starting at alpha = 1 on the exact first frame of recomposition so light/dark never blinks.
 */
object Appearance {
    var choice by mutableIntStateOf(0)
        private set
    internal var before by mutableStateOf<ImageBitmap?>(null)
    /** 1f while the old snapshot still dominates (> 0.5f), dropping to 0f as the new theme settles. */
    internal var overlayAlpha by mutableFloatStateOf(0f)
    internal var capture: (suspend () -> ImageBitmap)? = null
    private fun prefs(context: Context) = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    /** Akun › Tampilan › "Kabar pot di bilah atas": native OS event-driven Island (HyperIsland / Live Updates). */
    var island by mutableStateOf(true)
        private set

    fun setIsland(context: Context, on: Boolean) {
        island = on
        prefs(context).edit().putBoolean("island", on).apply()
        if (!on) LiveIslandNotifications.cancel(context)
    }

    /** Akun › Tampilan › "Suara": the interface sounds, played at the phone's media volume. */
    var sounds by mutableStateOf(true)
        private set

    fun setSounds(context: Context, on: Boolean) {
        sounds = on
        prefs(context).edit().putBoolean("sounds", on).apply()
    }

    /** Whether the first-entry notification confirmation sheet has already been answered. */
    var islandPromptAnswered by mutableStateOf(false)
        private set

    fun markIslandPromptAnswered(context: Context, answered: Boolean = true) {
        islandPromptAnswered = answered
        prefs(context).edit().putBoolean("islandPromptAnswered", answered).apply()
    }

    fun load(context: Context) {
        island = prefs(context).getBoolean("island", true)
        sounds = prefs(context).getBoolean("sounds", true)
        islandPromptAnswered = prefs(context).getBoolean("islandPromptAnswered", false)
        choice = prefs(context).getInt("choice", 0).coerceIn(0, 2)
        syncSystemNightMode(context, choice)
    }

    suspend fun choose(context: Context, value: Int) {
        if (value == choice) return
        // Capture cleanly before mutating theme state, then publish snapshot + new choice in one atomic snapshot so
        // Compose never renders a single unmasked frame of the new theme (zero light/dark blink).
        val captured = runCatching { capture?.invoke() }.getOrNull()
        Snapshot.withMutableSnapshot {
            before = captured
            overlayAlpha = if (captured != null) 1f else 0f
            choice = value
        }
        prefs(context).edit().putInt("choice", value).apply()
        syncSystemNightMode(context, value)
    }

    /**
     * Persists the user's light/dark/auto preference into Android 12+'s per-app UiModeManager so cold-start
     * SplashScreen launches directly in the app's chosen theme (e.g. Light on a Dark phone) with zero dark->light
     * glitch. MainActivity declares android:configChanges="uiMode" so updating this never recreates the Activity.
     */
    internal fun syncSystemNightMode(context: Context, value: Int = choice) {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            val uiMode = context.getSystemService(UiModeManager::class.java) ?: return
            val target = when (value) {
                1 -> UiModeManager.MODE_NIGHT_NO
                2 -> UiModeManager.MODE_NIGHT_YES
                else -> UiModeManager.MODE_NIGHT_AUTO
            }
            uiMode.setApplicationNightMode(target)
        }
    }

    /** Light or dark for this appearance, given whether the phone is in dark mode. */
    fun dark(system: Boolean) = when (choice) { 1 -> false; 2 -> true; else -> system }
}

/**
 * On the app's root: draws it into a hardware layer (so [Appearance] can snapshot it cleanly) and dissolves that
 * snapshot smoothly over the recomposed theme. Keying [Animatable] on [before] starts alpha at 1f on frame 0 before
 * [LaunchedEffect] runs, preventing the 1-frame new-old-new flash.
 */
@Composable internal fun Modifier.appearanceFade(reduced: Boolean): Modifier {
    val shot = rememberGraphicsLayer()
    DisposableEffect(shot) {
        Appearance.capture = { shot.toImageBitmap() }
        onDispose { Appearance.capture = null }
    }
    val before = Appearance.before
    val fade = remember(before) { Animatable(if (before != null) 1f else 0f) }
    LaunchedEffect(before, reduced) {
        if (before == null) { Appearance.overlayAlpha = 0f; return@LaunchedEffect }
        if (reduced) {
            Appearance.overlayAlpha = 0f
            if (Appearance.before === before) Appearance.before = null
            return@LaunchedEffect
        }
        // Let the new theme (and any UiModeManager config update on "Otomatis") finish layout/draw behind the opaque
        // snapshot before dissolving cleanly.
        withFrameNanos { }
        withFrameNanos { }
        fade.animateTo(0f, tween(380, easing = SmoothCrossfadeEasing)) {
            Appearance.overlayAlpha = value
        }
        Appearance.overlayAlpha = 0f
        if (Appearance.before === before) Appearance.before = null
    }
    return drawWithContent {
        shot.record { this@drawWithContent.drawContent() }
        drawLayer(shot)
        before?.let { img ->
            val a = fade.value.coerceIn(0f, 1f)
            if (a > 0.001f) {
                drawImage(
                    image = img,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(img.width, img.height),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                    alpha = a,
                )
            }
        }
    }
}

/** From "Terang" on the left to "Gelap" on the right, as a share of the picture's width. */
private const val CROSSING = .6f

@Composable internal fun AppearancePicker() {
    val p = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val still = LocalReducedMotion.current
    val phone = isSystemInDarkTheme()
    val dark = Appearance.dark(phone)
    var automatic by remember { mutableStateOf(Appearance.choice == 0) }
    var selected by remember { mutableStateOf(dark) }
    var position by remember { mutableFloatStateOf(if (dark) 1f else 0f) }
    var settling by remember { mutableStateOf<Job?>(null) }
    val haptics = rememberHaptics()
    fun settle(night: Boolean, follow: Boolean = false) {
        settling?.cancel()
        if (!follow && night != selected) haptics.tick()
        automatic = follow
        selected = night
        settling = scope.launch {
            val target = if (night) 1f else 0f
            animate(position, target, animationSpec = if (still) Motion.fade(Motion.REDUCED_FADE) else Motion.screen()) { value, _ ->
                position = value.coerceIn(0f, 1f)
            }
            if (!follow) {
                withFrameNanos { }
                Appearance.choose(context, if (night) 2 else 1)
            }
        }
    }
    LaunchedEffect(phone, Appearance.choice) {
        if (automatic && Appearance.choice == 0) settle(phone, true)
    }
    val label = T.subhead.copy(fontSize = capped(15, 1.3f), lineHeight = capped(20, 1.3f))
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(22.dp)).selectableGroup()
            .pointerInput(still) {
                var origin = 0f
                horizontalTouch(start = {
                    settling?.cancel()
                    origin = position
                    automatic = false
                }, end = { settle(position >= .5f) }) { _, delta ->
                    // The light crosses this much of the width, so it stays under the finger that carries it.
                    val x = (origin + delta.x / (size.width * CROSSING)).coerceIn(0f, 1f)
                    val night = x >= .5f
                    if (night != selected) haptics.tick()
                    selected = night
                    position = x
                }
            }.drawWithCache {
                val w = size.width
                val h = size.height
                fun hill(left: Float, a: Float, b: Float, right: Float) = Path().apply {
                    moveTo(0f, h * left)
                    cubicTo(w * .34f, h * a, w * .64f, h * b, w, h * right)
                    lineTo(w, h); lineTo(0f, h)
                    close()
                }
                val ridge = hill(.74f, .5f, .74f, .5f)
                val far = hill(.9f, .88f, .46f, .64f)
                val near = hill(.66f, .56f, 1.02f, .9f)
                // Each sky runs from its own colour to a pale horizon, so the light seems to come from behind the hills.
                fun sky(top: Color, horizon: Color) = Brush.verticalGradient(listOf(top, horizon), endY = h * .86f)
                val day = sky(lerp(Sky.Day.bottom, Color.White, .34f), lerp(LightPalette.canvas, Sky.Dawn.light, .5f))
                val dusk = sky(Sky.Dusk.top, lerp(Sky.Dusk.bottom, Sky.Dusk.light, .45f))
                val night = sky(Sky.Night.top, lerp(Sky.Night.bottom, Sky.Night.light, .12f))
                val stars = floatArrayOf(.09f, .28f, .38f, .13f, .47f, .34f, .63f, .22f, .77f, .12f, .92f, .31f)
                val body = h * .115f
                val glow = h * .62f
                val sunlight = Brush.radialGradient(0f to Sky.Day.light.copy(alpha = .9f), .3f to lerp(Sky.Day.light, LightPalette.sun, .25f).copy(alpha = .34f),
                    1f to Color.Transparent, center = Offset.Zero, radius = glow)
                val nightfall = Brush.horizontalGradient(.25f to Color.Transparent, 1f to Sky.Night.top.copy(alpha = .7f))
                val moonlight = Brush.radialGradient(listOf(Sky.Night.light.copy(alpha = .4f), Color.Transparent), Offset.Zero, glow * .8f)
                val moon = Path.combine(PathOperation.Difference, Path().apply {
                    addOval(Rect(Offset.Zero, h * .115f))
                }, Path().apply { addOval(Rect(Offset(h * .055f, -h * .038f), h * .1f)) })
                // Shoots along the near hill: where each stands across, how high the ground is there, and how tall it is.
                val shoots = floatArrayOf(.1f, .655f, .13f, .24f, .68f, .1f, .56f, .85f, .12f, .86f, .93f, .14f)
                val stem = Stroke(1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                val blade = Path()
                fun DrawScope.land(t: Float) {
                    drawRect(if (t <= .5f) day else dusk)
                    drawRect(if (t <= .5f) dusk else night, alpha = if (t <= .5f) 2 * t else 2 * t - 1)
                    val shine = (3 * t - 2).coerceIn(0f, 1f)
                    if (shine > 0f) for (i in stars.indices step 2) {
                        drawCircle(Sky.Day.light, (if (i % 4 == 0) 1.2f else .8f) * density,
                            Offset(w * stars[i], h * stars[i + 1]), alpha = (shine * 2 - (1 - stars[i])).coerceIn(0f, 1f)) // the right ones first
                    }
                    // Night comes in from its own side, the right.
                    drawRect(nightfall, alpha = 4 * t * (1 - t))
                    // One light crosses from left to right under the finger: the sun goes down behind the hills in the middle
                    // and comes up beyond them as the moon.
                    val dip = kotlin.math.sin(Math.PI.toFloat() * t).let { it * it }
                    translate(w * (.2f + CROSSING * t), h * (.27f + .7f * dip)) {
                        if (t < .5f) {
                            drawCircle(sunlight, glow, Offset.Zero, alpha = 1f - t)
                            drawCircle(lerp(Sky.Day.light, Sky.Dusk.light, 2 * t), body, Offset.Zero)
                        } else {
                            drawCircle(moonlight, glow * .8f, Offset.Zero, alpha = 2 * t - 1)
                            drawPath(moon, Sky.Day.light)
                        }
                    }
                    // Nearer ground is deeper in colour; the farthest ridge is half lost in the haze of the sky.
                    val haze = lerp(LightPalette.canvas, Sky.Night.bottom, t)
                    val hill = lerp(LightPalette.pot, lerp(DarkPalette.potRim, Sky.Night.bottom, .35f), t)
                    val ground = lerp(LightPalette.potRim, lerp(DarkPalette.soilWet, Sky.Night.top, .4f), t)
                    drawPath(ridge, lerp(hill, haze, .62f))
                    drawPath(far, lerp(hill, haze, .3f))
                    drawPath(near, ground)
                    for (i in shoots.indices step 3) {
                        val x = w * shoots[i]
                        val y = h * shoots[i + 1]
                        val tall = h * shoots[i + 2]
                        val leaf = lerp(LightPalette.leaf2, lerp(DarkPalette.leaf, Sky.Night.bottom, .35f), t)
                        drawLine(leaf, Offset(x, y + 2 * density), Offset(x, y - tall * .5f), stem.width, stem.cap)
                        for (side in -1..1 step 2) {
                            blade.rewind()
                            blade.moveTo(x, y - tall * .45f)
                            blade.quadraticTo(x + side * tall * .62f, y - tall * .42f, x + side * tall * .62f, y - tall)
                            blade.quadraticTo(x + side * tall * .08f, y - tall * .98f, x, y - tall * .45f)
                            drawPath(blade, leaf)
                        }
                    }
                }
                if (still) {
                    val darkScene = obtainGraphicsLayer()
                    darkScene.record { land(1f) }
                    onDrawBehind {
                        land(0f)
                        darkScene.alpha = position
                        drawLayer(darkScene)
                    }
                } else onDrawBehind { land(position) }
            }) {
            for (i in 0..1) {
                val night = i == 1
                Spacer(Modifier.weight(1f).fillMaxHeight().selectable(selected == night, role = Role.RadioButton) {
                    settle(night)
                }.semantics { contentDescription = if (night) "Gelap" else "Terang" })
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Terang", Modifier.clickable { settle(false) }, style = label, color = if (!selected) p.ink else p.secondary)
            Text("Gelap", Modifier.clickable { settle(true) }, style = label, color = if (selected) p.ink else p.secondary)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(automatic, role = Role.Switch) { follow ->
            haptics.tick()
            if (follow) {
                settling?.cancel()
                automatic = true
                settling = scope.launch { Appearance.choose(context, 0) }
            } else settle(selected)
        }, verticalAlignment = Alignment.CenterVertically) {
            Text("Ikuti HP", Modifier.weight(1f), style = label, color = p.ink)
            AgroSwitch(automatic)
        }
    }
}
