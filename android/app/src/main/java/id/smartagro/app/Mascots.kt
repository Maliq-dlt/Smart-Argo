package id.smartagro.app

import java.util.concurrent.ConcurrentHashMap
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Brush
import android.graphics.BitmapFactory
import android.content.res.Resources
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
import androidx.compose.ui.geometry.CornerRadius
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
 * Nagi (凪, calm: a dark, soft face under a woven, sprouting caping) and Ritsu (律, rhythm: a water drop with eyes): Blender
 * pictures (design-previews/nagi-3d/lapis.py), one per moving part, on the brand sheet's 240-unit grid; the eyes are drawn. Roles and moments:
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
                     onTap: (() -> Unit)? = null, onDoubleTap: (() -> Unit)? = null, draggable: Boolean = true, lookY: Float? = null, cheerOnTap: Boolean = true) =
    Mascot("Nagi", modifier.aspectRatio(NAGI_RATIO), face, look, lookY, interactive, draggable, ::nagiPose, onTap, onDoubleTap, cheerOnTap = cheerOnTap,
        parts = if (palette.dark) NAGI_DARK else NAGI_LIGHT) { pose, dx, dy, parts, scratch ->
        withTransform({ scale(size.width / 188f, size.width / 188f, Offset.Zero); translate(-26f, -16f) }) {
            ground(120f, 181f)
            withTransform({ translate(0f, pose.lift); scale(1f, pose.stretch, Offset(120f, 180f)) }) {
                part(parts[0], 68, 82, 104, 103)
                eye(scratch, 104.5f, 135.5f, pose, dx, dy, false)
                eye(scratch, 133.5f, 133.5f, pose, dx, dy, true)
                withTransform({ translate(0f, pose.hat); rotate(pose.tilt, Offset(120f, 118f)) }) {
                    part(parts[1], 30, 25, 180, 100)
                }
            }
        }
    }

/** Ritsu. Same faces as Nagi (he has no caping, so Hidden and Peek read as closed and watching eyes). */
@Composable fun Ritsu(modifier: Modifier = Modifier, face: Face = Face.Neutral, interactive: Boolean = false,
                      onTap: (() -> Unit)? = null, onDoubleTap: (() -> Unit)? = null, look: Float? = null, tapLabel: String? = null,
                      lookY: Float? = null, cheerOnTap: Boolean = true) =
    Mascot("Ritsu", modifier.aspectRatio(RITSU_RATIO), face, look, lookY, interactive, true, ::ritsuPose, onTap, onDoubleTap, tapLabel, cheerOnTap,
        if (palette.dark) RITSU_DARK else RITSU_LIGHT) { pose, dx, dy, parts, scratch ->
        withTransform({ scale(size.width / 152f, size.width / 152f, Offset.Zero); translate(-44f, -14f) }) {
            ground(120f, 194f)
            val foot = Offset(120f, 194f)
            withTransform({ translate(0f, pose.lift); rotate(pose.tilt, foot); scale(2f - pose.stretch, pose.stretch, foot) }) {
                part(parts[0], 61, 34, 118, 160)
                eye(scratch, 117.5f, 136f, pose, dx, dy, false)
                eye(scratch, 142.5f, 134f, pose, dx, dy, true)
            }
        }
    }

@Composable private fun Mascot(name: String, modifier: Modifier, face: Face, look: Float?, lookY: Float?, interactive: Boolean, draggable: Boolean, poseOf: (Face) -> Pose,
                               onTap: (() -> Unit)?, onDoubleTap: (() -> Unit)?, tapLabel: String? = null, cheerOnTap: Boolean = true,
                               parts: IntArray, draw: DrawScope.(Pose, Float, Float, List<ImageBitmap>, Path) -> Unit) {
    val haptics = rememberHaptics()
    val scratch = remember { Path() }
    val resources = LocalContext.current.resources
    val pictures = remember(parts) { parts.map { MascotArt.of(resources, it) } }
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
    val shown = if (cheer && cheerOnTap || held) Face.Happy else face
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
        draw(now, lerp(now.dx, aimAt.value * 5f, aimed.value), lerp(now.dy, yShift, aimedY.value), pictures, scratch)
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

// Exact brand-sheet poses (v2.html): crisp 11x19 vertical capsule eyes, curved happy smile arcs, and slanted sad/worried lids.
private fun nagiPose(face: Face) = eyes(face).copy(
    lift = when (face) { Face.Happy -> -5f; Face.Sad -> 3f; Face.Surprised -> -2f; else -> 0f },
    tilt = when (face) { Face.Happy -> -7f; Face.Sad -> 8f; Face.Closed -> 4f; Face.Worried -> 5f; Face.Focus -> 3f; Face.Peek -> -5f; else -> 0f },
    stretch = when (face) { Face.Surprised -> 1.05f; Face.Sad -> .96f; else -> 1f },
    hat = when (face) { Face.Hidden -> 28f; Face.Peek -> 6f; else -> 0f })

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

/** One eye: an upright pill that eases into a happy or closed arc; the slanted lids of the sad and worried faces cut it off. */
private fun DrawScope.eye(scratch: Path, cx: Float, cy: Float, p: Pose, dx: Float, dy: Float, right: Boolean) {
    val x = cx + dx
    val y = cy + dy
    if (p.open > .01f) {
        val h = lerp(4.5f, p.h, p.open)
        val r = minOf(p.w, h) / 2f
        val pill = { drawRoundRect(EyeWhite.copy(alpha = minOf(1f, p.open * 2f)), Offset(x - p.w / 2f, y - h / 2f), Size(p.w, h), CornerRadius(r, r)) }
        if (abs(p.brow) <= .01f) pill() else {
            val out = if (right) 1f else -1f
            val side = if (p.brow < 0f) out else -out
            val drop = if (p.brow < 0f) 14f else 13f
            scratch.rewind()
            scratch.moveTo(x + side * 9f, cy - 12f)
            scratch.lineTo(x - side * 4f, cy - 12f)
            scratch.lineTo(x + side * 9f, cy - 12f + drop * abs(p.brow))
            scratch.close()
            clipPath(scratch, ClipOp.Difference) { pill() }
        }
    }
    if (p.open < .99f) drawPath(scratch.apply {
        rewind()
        moveTo(x - 6f, y + p.arcEnd); quadraticTo(x, y + p.arcMid, x + 6f, y + p.arcEnd)
    }, EyeWhite.copy(alpha = minOf(1f, (1f - p.open) * 2f)), style = lidStroke)
}

/** A picture in its place on the grid. */
private fun DrawScope.part(image: ImageBitmap, x: Int, y: Int, w: Int, h: Int) =
    drawImage(image, dstOffset = IntOffset(x, y), dstSize = IntSize(w, h), filterQuality = FilterQuality.Medium)

/** The soft shadow under the feet; it stays on the ground when the mascot lifts. */
private fun DrawScope.ground(x: Float, y: Float) = withTransform({ scale(1f, .13f, Offset(x, y)) }) {
    drawCircle(Brush.radialGradient(0f to Color(0x661A0C05), .55f to Color(0x331A0C05), 1f to Color(0x001A0C05), center = Offset(x, y), radius = 48f), 48f, Offset(x, y))
}

private val EyeWhite = Color(0xFFF6F3EA)
private val lidStroke = Stroke(4.5f, cap = StrokeCap.Round)
// In the dark the face is lit from the front, so it stands off the near-black page.
private val NAGI_LIGHT = intArrayOf(R.drawable.nagi_body, R.drawable.nagi_hat)
private val NAGI_DARK = intArrayOf(R.drawable.nagi_body_dark, R.drawable.nagi_hat)
private val RITSU_LIGHT = intArrayOf(R.drawable.ritsu_body)
private val RITSU_DARK = intArrayOf(R.drawable.ritsu_body_dark)

/** The mascots' pictures, decoded once per process (5 MB together) and shared by every Nagi and Ritsu on screen. */
internal object MascotArt {
    private val kept = ConcurrentHashMap<Int, ImageBitmap>()
    // Mipmaps: the same picture is shown from 24 dp to 200 dp, and a plain filter would make the weave shimmer when small.
    fun of(resources: Resources, id: Int): ImageBitmap = kept.getOrPut(id) {
        requireNotNull(BitmapFactory.decodeResource(resources, id)).apply { setHasMipMap(true) }.asImageBitmap()
    }
    fun warm(resources: Resources) = (NAGI_LIGHT + NAGI_DARK + RITSU_LIGHT + RITSU_DARK).forEach { of(resources, it) }
}
