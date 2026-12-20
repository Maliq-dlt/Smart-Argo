package id.smartagro.app

import android.os.SystemClock
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.*

internal fun coinBack(angle: Float) = Math.floorMod((angle / 180f).roundToInt(), 2) == 1
internal fun coinFront(angle: Float) = (angle / 360f).roundToInt() * 360f
internal fun coinThickness(angle: Float) = .1f * abs(sin(Math.toRadians(angle.toDouble()))).toFloat()

private var lastSpinSound = -3000L

/** Where the finger holds the coin, in degrees; read only by the gesture. */
private class CoinHand { var start = 0f; var at = 0f; var face = 0 }

@Composable internal fun SinarCoin(tilt: FloatState, modifier: Modifier = Modifier) {
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val angle = remember { Animatable(0f) }
    var spin by remember { mutableStateOf<Job?>(null) }
    var back by remember { mutableStateOf(false) }
    val side = animateFloatAsState(if (back) 1f else 0f, Motion.fade(Motion.REDUCED_FADE), label = "Koin")
    fun flip() {
        spin?.cancel()
        back = !back
        if (still) { haptics.tick(); return }
        spin = scope.launch {
            val target = ((angle.value / 180f).roundToInt() + 1) * 180f
            back = coinBack(target)
            angle.animateTo(target, Motion.screen(), initialVelocity = 0f)
            haptics.tick()
        }
    }
    LaunchedEffect(still) { spin?.cancel(); angle.snapTo(if (back) 180f else 0f) }
    val face = if (largeText()) 56.dp else 72.dp
    val degrees = 180f / with(LocalDensity.current) { face.toPx() }
    val hand = remember { CoinHand() }
    fun checkFace(at: Float) {
        val next = (at / 180f).roundToInt()
        if (next != hand.face && (at - next * 180f) * (next - hand.face) >= -.1f) {
            hand.face = next
            haptics.tick()
        }
    }
    fun release(speed: Float) {
        spin = scope.launch {
            if (abs(speed) > 20f) {
                angle.animateDecay(speed, exponentialDecay(frictionMultiplier = 1.2f, absVelocityThreshold = 5f)) { checkFace(value) }
            }
            val target = coinFront(angle.value)
            angle.animateTo(target, Motion.element(), initialVelocity = 0f) { checkFace(value) }
            back = coinBack(target)
            val now = SystemClock.elapsedRealtime()
            if (abs(target - hand.start) >= 360f && now - lastSpinSound >= 3000) {
                lastSpinSound = now
                UiSounds.play(context, UiSounds.Cue.Shine)
            }
        }
    }
    // draggable, not detectHorizontalDragGestures: next to clickable the latter gives up on a finger's small first steps.
    val drag = Modifier.draggable(rememberDraggableState { dx ->
        hand.at += dx * degrees
        checkFace(hand.at)
        val next = hand.at
        scope.launch { angle.snapTo(next) }
    }, Orientation.Horizontal, enabled = !still, onDragStarted = {
        spin?.cancel()
        hand.start = angle.value
        hand.at = hand.start
        hand.face = (hand.start / 180f).roundToInt()
    }, onDragStopped = { speed -> release((speed * degrees).coerceIn(-3600f, 3600f)) })
    SinarFace(modifier.size(face).then(drag)
        .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = "Balik koin", onClick = ::flip)
        .semantics { contentDescription = "Koin Sinar" }, tilt, if (still) side else null) { if (still) 0f else angle.value }
}

// The capsule prints the same sun face without an input handler or a tilt subscription.
@Composable internal fun SinarFace(modifier: Modifier, tilt: FloatState? = null, side: State<Float>? = null, rotation: () -> Float = { 0f }) {
    val sun = palette.sun
    val seeds = remember { sinarSeeds() }
    Canvas(modifier
        .drawWithCache {
            val r = size.minDimension * .46f
            val c = Offset(size.width / 2f, size.height / 2f)
            val pale = lerp(sun, Color.White, .55f)
            val dark = lerp(sun, Color.Black, .42f)
            val rim = Brush.linearGradient(listOf(pale, sun, dark, pale, sun), Offset.Zero, Offset(size.width, size.height))
            val metal = Brush.linearGradient(listOf(sun, pale, sun, dark), Offset.Zero, Offset(size.width, size.height))
            val line = Stroke(r * .032f)
            val face = Path().apply { addOval(Rect(c, r * .96f)) }
            val gloss = Brush.linearGradient(listOf(pale.copy(alpha = 0f), pale.copy(alpha = .62f), pale.copy(alpha = 0f)),
                c - Offset(r * .48f, r * .14f), c + Offset(r * .48f, r * .14f))
            val shadow = Brush.radialGradient(listOf(dark.copy(alpha = .38f), dark.copy(alpha = 0f)), c, r * .82f)
            onDrawBehind {
                val degrees = rotation()
                val rad = Math.toRadians(degrees.toDouble())
                val width = abs(cos(rad)).toFloat()
                val edge = coinThickness(degrees) * 2f * r
                val offset = if (sin(2 * rad) < 0) edge / 2 else -edge / 2
                val reverse = side?.value ?: if (coinBack(degrees)) 1f else 0f
                translate(0f, r) { scale(.35f + width * .65f, .075f, c) { drawCircle(shadow, r) } }
                if (edge > .01f) {
                    for (i in 0 until 52) {
                        val a = (i + .5) * PI / 52
                        val x = c.x - sign(offset) * sin(a).toFloat() * width * r
                        val y = c.y + cos(a).toFloat() * r
                        val h = sin(a).toFloat() * r * .062f
                        drawRect(dark, Offset(x - edge / 2, y - h / 2), Size(edge, h + 1f))
                        drawLine(if (i % 2 == 0) pale else sun, Offset(x - edge / 2, y), Offset(x + edge / 2, y), h * .56f)
                    }
                }
                if (width > .001f) translate(offset, 0f) {
                    scale(width, 1f, c) {
                        drawCircle(rim, r)
                        drawCircle(dark, r * .89f, c)
                        drawCircle(metal, r * .86f, c)
                        drawCircle(pale, r * .82f, c, style = line)
                        if (reverse < 1f) {
                            drawCircle(pale, r * .31f, c + Offset(0f, r * .032f), alpha = 1f - reverse)
                            drawCircle(dark, r * .31f, c, alpha = 1f - reverse)
                            drawCircle(sun, r * .265f, alpha = 1f - reverse)
                            for (i in 0 until 12) {
                                val a = i * PI / 6
                                val d = Offset(cos(a).toFloat(), sin(a).toFloat()) * r
                                val end = c + d * if (i % 2 == 0) .68f else .55f
                                drawLine(dark, c + d * .41f, end, r * .064f, StrokeCap.Round, alpha = 1f - reverse)
                            }
                        }
                        if (reverse > 0f) for (i in 0 until 207 step 3) {
                            val at = c + Offset(seeds[i], seeds[i + 1]) * r
                            val dot = r * (.025f + .036f * seeds[i + 2])
                            drawCircle(pale, dot, at + Offset(0f, .8.dp.toPx()), alpha = reverse)
                            drawCircle(dark, dot, at, alpha = reverse)
                        }
                        clipPath(face) {
                            translate((sin(2 * rad).toFloat() * .85f + (tilt?.floatValue ?: 0f) * .34f - .18f) * r) {
                                drawRect(gloss, Offset(-r * 2, 0f), Size(r * 6, size.height))
                            }
                        }
                    }
                }
            }
        }) { }
}
