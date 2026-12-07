package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.random.Random
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing

/*
 * Nagi (凪, calm: a dark face under a sprouting caping) and Ritsu (律, rhythm: a water drop with eyes), drawn from the
 * brand sheet's shapes (design-previews/brand-2026-12-05/v2.html, 240-unit grid). Roles and moments:
 * docs/superpowers/specs/2026-12-05-maskot-nagi-ritsu.md. A face never switches: every number that differs between
 * two faces eases from one to the other, so an expression change reads as one movement (no blink, no bounce).
 */

/** What a mascot's face says. Hidden and Peek are Nagi pulling his caping over his eyes, or lifting its brim to look. */
enum class Face(val said: String) {
    Neutral("Tenang"), Happy("Senang"), Sad("Sedih"), Closed("Mata tertutup"), Surprised("Kaget"), Focus("Memperhatikan"),
    Worried("Khawatir"), Hidden("Menjaga sandi"), Peek("Mengintip"),
}

const val NAGI_RATIO = 188f / 174f

/** Where an edge cuts Nagi when he peeks over it: a little under his eyes, as on the app icon. */
const val NAGI_PEEK = .78f

/**
 * Hides Nagi below [NAGI_PEEK] of his box, for drawing and for touch alike, so he peeks over whatever edge lies there and
 * the hidden part never takes a tap meant for what is under it. The outline reaches past the sides and the top, so a
 * tilted caping is never clipped.
 */
fun Modifier.peeking(): Modifier = graphicsLayer { clip = true; shape = PeekShape }
private val PeekShape = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rectangle(Rect(-size.width, -size.height, size.width * 2f, size.height * NAGI_PEEK))
}
const val RITSU_RATIO = 152f / 190f

/**
 * Nagi. [look] (-1 left … 1 right) and [lookY] (-1 up … 1 down) point his eyes, for a face that follows what is typed or
 * looks up at a pot/chart; a finger held on him does the same. A tap makes him happy for a moment.
 */
@Composable fun Nagi(modifier: Modifier = Modifier, face: Face = Face.Neutral, look: Float? = null, interactive: Boolean = false,
                     onTap: (() -> Unit)? = null, onDoubleTap: (() -> Unit)? = null, draggable: Boolean = true, lookY: Float? = null) =
    Mascot("Nagi", modifier.aspectRatio(NAGI_RATIO), face, look, lookY, interactive, draggable, ::nagiPose, onTap, onDoubleTap) { pose, dx, dy, ink ->
        withTransform({ scale(size.width / 188f, size.width / 188f, Offset.Zero); translate(-26f, -16f) }) {
            drawOval(ink.shadow, Offset(84f, 179f), Size(72f, 8f))
            withTransform({ translate(0f, pose.lift); scale(1f, pose.stretch, Offset(120f, 180f)) }) {
                drawPath(NAGI_FACE, ink.face)
                // Level and wholly under the brim: set higher, the brim cut their tops on a slant and he looked cross (6 Des).
                // One unit lower than the round eyes were, so the taller ovals keep the same gap under the brim.
                eye(104.5f, 139.5f, pose, dx, dy, false, ink.eye, ink.face)
                eye(133.5f, 139.5f, pose, dx, dy, true, ink.eye, ink.face)
                withTransform({ translate(0f, pose.hat); rotate(pose.tilt, Offset(120f, 118f)) }) {
                    drawPath(HAT_LEFT, ink.hatA)
                    drawPath(HAT_RIGHT, ink.hatB)
                    drawPath(HAT_WEAVE, ink.weave, style = Stroke(1.6f))
                    drawPath(HAT_BRIM, ink.brim, style = Stroke(3f, cap = StrokeCap.Round))
                    drawPath(SPROUT_STEM, ink.stem, style = Stroke(3.2f, cap = StrokeCap.Round))
                    drawPath(SPROUT_LEFT, ink.leafA)
                    drawPath(SPROUT_RIGHT, ink.leafB)
                }
            }
        }
    }

/** Ritsu. Same faces as Nagi (he has no caping, so Hidden and Peek read as closed and watching eyes). */
@Composable fun Ritsu(modifier: Modifier = Modifier, face: Face = Face.Neutral, interactive: Boolean = false,
                      onTap: (() -> Unit)? = null, onDoubleTap: (() -> Unit)? = null, look: Float? = null, tapLabel: String? = null,
                      lookY: Float? = null) =
    Mascot("Ritsu", modifier.aspectRatio(RITSU_RATIO), face, look, lookY, interactive, true, ::ritsuPose, onTap, onDoubleTap, tapLabel) { pose, dx, dy, ink ->
        withTransform({ scale(size.width / 152f, size.width / 152f, Offset.Zero); translate(-44f, -14f) }) {
            drawOval(ink.shadow, Offset(84f, 192f), Size(72f, 8f))
            val foot = Offset(120f, 194f)
            withTransform({ translate(0f, pose.lift); rotate(pose.tilt, foot); scale(2f - pose.stretch, pose.stretch, foot) }) {
                drawPath(DROP, ink.drop)
                drawPath(DROP_DEEP, ink.dropDeep)
                // The shine dims when he is sad.
                drawPath(DROP_SHINE, ink.shine.copy(alpha = .75f + .35f * minOf(0f, pose.brow)), style = Stroke(5f, cap = StrokeCap.Round))
                drawCircle(ink.shine.copy(alpha = .6f), 4.5f, Offset(84f, 134f))
                eye(117.5f, 136f, pose, dx, dy, false, ink.eye, ink.drop)
                eye(142.5f, 134f, pose, dx, dy, true, ink.eye, ink.drop)
            }
        }
    }

@Composable private fun Mascot(name: String, modifier: Modifier, face: Face, look: Float?, lookY: Float?, interactive: Boolean, draggable: Boolean, poseOf: (Face) -> Pose,
                               onTap: (() -> Unit)?, onDoubleTap: (() -> Unit)?, tapLabel: String? = null,
                               draw: DrawScope.(Pose, Float, Float, MascotInk) -> Unit) {
    val haptics = rememberHaptics()
    val ink = if (palette.dark) DarkInk else LightInk
    var taps by remember { mutableIntStateOf(0) }
    var cheer by remember { mutableStateOf(false) }
    LaunchedEffect(taps) { if (taps > 0) { cheer = true; delay(900); cheer = false } }
    var touch by remember { mutableStateOf<Float?>(null) }
    // Held after a long press, the mascot follows the finger against a pull that grows with distance (never past 56 dp),
    // and on release slides home on a critically damped spring: it never passes its resting place, so it cannot bounce.
    val still = LocalReducedMotion.current
    val pull = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var held by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shown = if (cheer || held) Face.Happy else face
    val pose = rememberMorph(poseOf(shown))
    // A blink every 3 to 6.5 s, sometimes two in a row: the lids close in 110 ms and open in 160 ms, eased, so it reads as
    // a living face and never as a flicker.
    val blink = remember { Animatable(0f) }
    LaunchedEffect(still) {
        if (!still) while (true) {
            delay(Random.nextLong(3_000, 6_500))
            repeat(if (Random.nextFloat() < .2f) 2 else 1) {
                blink.animateTo(1f, tween(110, easing = FastOutLinearInEasing))
                blink.animateTo(0f, tween(160, easing = LinearOutSlowInEasing))
                delay(90)
            }
        }
    }
    val aim = touch ?: look
    val aimY = if (touch != null) null else lookY
    val gazeMs = if (still) 0 else 220
    val aimed = animateFloatAsState(if (aim != null) 1f else 0f, tween(gazeMs, easing = FastOutSlowInEasing), label = "$name melirik")
    val aimAt = animateFloatAsState(aim ?: 0f, tween(gazeMs, easing = FastOutSlowInEasing), label = "$name arah mata")
    val aimedY = animateFloatAsState(if (aimY != null) 1f else 0f, tween(gazeMs, easing = FastOutSlowInEasing), label = "$name melirik vertikal")
    val aimAtY = animateFloatAsState(aimY ?: 0f, tween(gazeMs, easing = FastOutSlowInEasing), label = "$name arah mata vertikal")
    // A tap cheers him (and says something, where he talks); two taps ask him (spec 2026-12-06). With a double tap to wait
    // for, the single tap lands after the system's double-tap timeout.
    val press = if (onDoubleTap == null) Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button,
            onClickLabel = tapLabel ?: if (onTap != null) "Dengar $name" else "Sapa $name") { haptics.tick(); taps++; onTap?.invoke() }
        else Modifier.combinedClickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClickLabel = "Dengar $name",
            onDoubleClick = { haptics.tick(); taps++; onDoubleTap() }) { haptics.tick(); taps++; onTap?.invoke() }
    val play = if (!interactive) Modifier.semantics { contentDescription = name } else Modifier
        .then(press)
        .semantics {
            contentDescription = name; stateDescription = shown.said
            if (onDoubleTap != null) customActions = listOf(CustomAccessibilityAction("Tanya $name") { onDoubleTap(); true })
        }
        // Where the whole mascot is moved by its host (the floating Nagi), the host owns the drag.
        .then(if (!draggable) Modifier else Modifier.pointerInput(still) {
            val limit = 56.dp.toPx()
            fun resist(d: Float) = if (still) 0f else d * limit / (limit + abs(d))
            var raw = Offset.Zero
            val home = { held = false; scope.launch { pull.animateTo(Offset.Zero, spring(1f, Spring.StiffnessMediumLow)) } }
            detectDragGesturesAfterLongPress(
                onDragStart = { raw = Offset.Zero; held = true; haptics.tick() },
                onDragEnd = { home() }, onDragCancel = { home() },
            ) { change, amount ->
                change.consume()
                raw += amount
                scope.launch { pull.snapTo(Offset(resist(raw.x), resist(raw.y))) }
            }
        })
        // A finger held on the mascot draws its eyes after it.
        .pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val point = awaitPointerEvent().changes.firstOrNull { it.pressed }
                    touch = point?.let { (it.position.x / size.width.coerceAtLeast(1) * 2f - 1f).coerceIn(-1f, 1f) }
                }
            }
        }
    // Every animated value is read here, in the draw phase: a changing face redraws, it never recomposes.
    // The pull moves only the drawing (inside the touch area), so the drag's own coordinates stay still under the finger.
    Canvas(modifier.then(play).graphicsLayer { translationX = pull.value.x; translationY = pull.value.y }) {
        val now = pose().let { if (blink.value > 0f) it.copy(h = lerp(it.h, 2.5f, blink.value)) else it }
        // Upward gaze stays modest so Nagi's eyes never touch his caping brim.
        val yShift = if (aimAtY.value < 0f) aimAtY.value * 3.2f else aimAtY.value * 4.2f
        draw(now, lerp(now.dx, aimAt.value * 5f, aimed.value), lerp(now.dy, yShift, aimedY.value), ink)
    }
}

/** Everything that differs between two faces, in brand-sheet units, so one face eases into the next. */
private data class Pose(
    val open: Float = 1f,                       // 1: pill eyes; 0: arc eyes (happy or closed)
    val w: Float = 11f, val h: Float = 19f, val dx: Float = 0f, val dy: Float = 0f,
    val brow: Float = 0f,                       // -1: sad slant over the eyes; 1: worried slant
    val arcEnd: Float = 2f, val arcMid: Float = 2f, // arc eyes: ends and middle below the eye's center (flat until a face curves it)
    val lift: Float = 0f, val tilt: Float = 0f, val stretch: Float = 1f, val hat: Float = 0f,
)

private fun lerp(a: Pose, b: Pose, t: Float) = Pose(lerp(a.open, b.open, t), lerp(a.w, b.w, t), lerp(a.h, b.h, t), lerp(a.dx, b.dx, t),
    lerp(a.dy, b.dy, t), lerp(a.brow, b.brow, t), lerp(a.arcEnd, b.arcEnd, t), lerp(a.arcMid, b.arcMid, t), lerp(a.lift, b.lift, t),
    lerp(a.tilt, b.tilt, t), lerp(a.stretch, b.stretch, t), lerp(a.hat, b.hat, t))

private fun eyes(face: Face) = when (face) {
    Face.Neutral -> Pose()
    Face.Happy -> Pose(open = 0f, arcEnd = 4f, arcMid = -9f)
    Face.Sad -> Pose(h = 16f, dy = 3f, brow = -1f)
    Face.Closed, Face.Hidden -> Pose(open = 0f, arcEnd = 0f, arcMid = 7f)
    Face.Surprised -> Pose(w = 14f, h = 23f)
    Face.Focus, Face.Peek -> Pose(h = 12f, dx = 4f, dy = 2f)
    Face.Worried -> Pose(h = 18f, dy = 1f, brow = 1f)
}

// The brand sheet's poses. Nagi's caping comes down over his eyes to hide them, and stays a little lower to peek. His open
// eyes are soft upright ovals (w:h = 5:7), level, with no brow cut: under a brim, any corner on an eye (a slanted cut, a
// squeezed pill) reads as a frown (Maliq, 6 Des), and perfect circles looked plain (7 Des, Grok Bot / OpenAI dots as the
// reference). A face is told by the oval's size, where it looks and the caping instead.
private fun nagiPose(face: Face) = eyes(face).let { val d = (it.w + 3f) * it.h / 19f; it.copy(w = d * .8f, h = d * 1.12f, brow = 0f) }.copy(
    lift = when (face) { Face.Happy -> -5f; Face.Sad -> 3f; Face.Surprised -> -2f; else -> 0f },
    tilt = when (face) { Face.Happy -> -7f; Face.Sad -> 8f; Face.Closed -> 4f; Face.Worried -> 5f; Face.Focus -> 3f; Face.Peek -> -5f; else -> 0f },
    stretch = when (face) { Face.Surprised -> 1.05f; Face.Sad -> .96f; else -> 1f },
    hat = when (face) { Face.Hidden -> 28f; Face.Peek -> 8f; else -> 0f })   // Peek: the brim stops just above his eyes, never cuts them

private fun ritsuPose(face: Face) = eyes(face).copy(
    lift = when (face) { Face.Happy -> -6f; Face.Sad -> 4f; Face.Surprised -> -3f; else -> 0f },
    tilt = when (face) { Face.Focus, Face.Peek -> 5f; Face.Worried -> -4f; else -> 0f },
    stretch = when (face) { Face.Happy -> 1.03f; Face.Sad -> .93f; Face.Surprised -> 1.07f; Face.Closed, Face.Hidden -> .97f; else -> 1f })

/** The pose shown now: a new target eases in from wherever the last one had got to, so an interrupted change never jumps. */
@Composable private fun rememberMorph(target: Pose): () -> Pose {
    val t = remember { Animatable(1f) }
    val ends = remember { arrayOf(target, target) }
    LaunchedEffect(target) {
        if (ends[1] == target) return@LaunchedEffect
        ends[0] = lerp(ends[0], ends[1], t.value)
        ends[1] = target
        t.snapTo(0f)
        t.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
    }
    return { lerp(ends[0], ends[1], t.value) }
}

/** One eye: a pill that squeezes into a line as an arc curves out of it, and a slant of [face] color cut over it. */
private fun DrawScope.eye(cx: Float, cy: Float, p: Pose, dx: Float, dy: Float, right: Boolean, ink: Color, face: Color) {
    val x = cx + dx
    if (p.open > .01f) {
        val h = lerp(4.5f, p.h, p.open)
        // A true ellipse, never a pill: a pill's straight sides, squeezed in a blink or seen up close, read as a hard edge.
        drawOval(ink.copy(alpha = minOf(1f, p.open * 2f)), Offset(x - p.w / 2f, cy + dy - h / 2f), Size(p.w, h))
    }
    if (p.open < .99f) drawPath(Path().apply {
        moveTo(x - 6f, cy + p.arcEnd); quadraticTo(x, cy + p.arcMid, x + 6f, cy + p.arcEnd)
    }, ink.copy(alpha = minOf(1f, (1f - p.open) * 2f)), style = Stroke(4.5f, cap = StrokeCap.Round))
    if (abs(p.brow) > .01f) {
        // Sad: the cut falls toward the nose; worried: toward the temple. Its depth grows with the face.
        val out = if (right) 1f else -1f
        val side = if (p.brow < 0f) out else -out
        val depth = abs(p.brow)
        drawPath(Path().apply {
            moveTo(x + side * 9f, cy - 12f); lineTo(x - side * 4f, cy - 12f); lineTo(x + side * 9f, cy - 12f + 14f * depth); close()
        }, face)
    }
}

private class MascotInk(val face: Color, val eye: Color, val hatA: Color, val hatB: Color, val weave: Color, val brim: Color, val stem: Color,
                        val leafA: Color, val leafB: Color, val drop: Color, val dropDeep: Color, val shine: Color, val shadow: Color)

// Light: the brand sheet's colors. Dark: the same characters lifted a step and faded toward sage, so the dark face and the
// caping still stand off the near-black canvas (the dark palette's "not too green" rule holds for them too).
private val LightInk = MascotInk(face = Color(0xFF1B2A20), eye = Color(0xFFF3F5EE), hatA = Color(0xFF2F5A3C), hatB = Color(0xFF3C6A47),
    weave = Color(0xBF4B7A45), brim = Color(0xFFC3DF95), stem = Color(0xFF4D7A3E), leafA = Color(0xFF6E9A52), leafB = Color(0xFFC3DF95),
    drop = Color(0xFF2E6E84), dropDeep = Color(0xFF245A6C), shine = Color(0xFF9CC3CF), shadow = Color(0x1F18211B))
// Dark: lit from the front, not dimmed. The face sits a clear step above the canvas (#111210) and the caping near the
// app's tint, so the pair reads on the dark canvas instead of sinking into it.
private val DarkInk = MascotInk(face = Color(0xFF4A574E), eye = Color(0xFFF3F5EE), hatA = Color(0xFF7E9C78), hatB = Color(0xFF90AE89),
    weave = Color(0xBFB3CBA8), brim = Color(0xFFE4F2C9), stem = Color(0xFF9DB78E), leafA = Color(0xFFA9C495), leafB = Color(0xFFE4F2C9),
    drop = Color(0xFF5A9BB2), dropDeep = Color(0xFF477F94), shine = Color(0xFFC6E2EA), shadow = Color(0x66000000))

private fun shape(d: String): Path = PathParser().parsePathString(d).toPath()
private val NAGI_FACE = shape("M72 132 C72 104 94 92 120 92 C146 92 168 104 168 132 C168 162 148 180 120 180 C92 180 72 162 72 132 Z")
private val HAT_LEFT = shape("M34 112 Q120 136 206 106 L120 52 Z")
private val HAT_RIGHT = shape("M120 52 L206 106 Q164 122 120 124 Z")
private val HAT_WEAVE = shape("M120 52 L82 120 M120 52 L158 121 M120 52 L101 123")
private val HAT_BRIM = shape("M40 113 Q120 135 200 108")
private val SPROUT_STEM = shape("M120 53 C120 46 121 41 124 36")
private val SPROUT_LEFT = shape("M123 38 C113 29 103 31 99 38 C107 43 116 43 123 38 Z")
private val SPROUT_RIGHT = shape("M124 36 C129 25 140 22 147 27 C143 36 133 40 124 36 Z")
private val DROP = shape("M124 34 C138 66 178 96 178 138 C178 172 152 194 120 194 C88 194 62 172 62 138 C62 100 100 70 124 34 Z")
private val DROP_DEEP = shape("M64 150 C72 178 98 194 120 194 C150 194 172 176 177 148 C150 166 92 168 64 150 Z")
private val DROP_SHINE = shape("M86 116 C93 96 107 81 120 67")
