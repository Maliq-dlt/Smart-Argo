package id.smartagro.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.asinh
import kotlin.math.cosh
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tanh

/*
 * The introduction a new account gets once (section 11 of docs/superpowers/plans/2026-12-06-android-premium-maskot-grafik-tanaman.md,
 * revised in 12a), whether it was made with an email or is a Google account signing in for the first time. Nagi and Ritsu
 * stand in Welcome's garden. Between steps the camera takes one smooth zoom-and-pan path from the speaker to the next
 * (pulling back a little as it pans), the hills drifting slower than the pair; a finger can drag it along that path to the
 * next step or back. Ritsu reads the pot on his step, Nagi plants a sign with the owner's name on the name step, and both
 * watch a finger wherever it touches the stage. Reduced motion keeps the wide view and only fades the words.
 */

/** What the camera frames on a step. (Who says a step's words is Assistant.kt's [Speaker]; the bubble's tail points at him.) */
internal enum class Frame { Nagi, Ritsu, Naming, Watering, Pair }

/** The introduction, in order. The headline of [Ready] takes the owner's first name. */
internal enum class IntroStep(val speaker: Speaker, val headline: String, val body: String, val frame: Frame) {
    Hello(Speaker.Nagi, "Halo, aku Nagi!", "Aku yang mengabari kapan pot perlu disiram. Ketuk aku kapan saja untuk kabar pot.", Frame.Nagi),
    Ritsu(Speaker.Ritsu, "Aku Ritsu.", "Aku membaca sensor di pot: kelembapan tanah, suhu, dan pH. Angkanya aku serahkan ke Nagi.", Frame.Ritsu),
    Name(Speaker.Nagi, "Aku panggil siapa?", "Nama ini aku pakai untuk menyapa. Bisa diganti nanti di Akun.", Frame.Naming),
    Water(Speaker.Nagi, "Kalau tanah mulai kering, aku kabari.", "Siram secukupnya, Ritsu mencatat airnya. Panel surya pot mengubah cahaya jadi Sinar.", Frame.Watering),
    Ready(Speaker.Nagi, "Siap!", "Hari ini menunjukkan semua pot dan apa yang perlu dilakukan.", Frame.Pair);

    fun headline(name: String): String = if (this == Ready) firstName(name)?.let { "Siap, $it!" } ?: headline else headline
}

/** What Nagi calls the owner: the first word of the name they gave. */
internal fun firstName(name: String) = name.trim().substringBefore(' ').takeIf { it.isNotEmpty() }

/** Where the pair, the watered sprout and the name sign stand in the stage's world, in px (the world is the stage's size). */
internal data class Cast(val nagi: Rect, val ritsu: Rect, val sprout: Rect, val sign: Rect, val fit: Float)

/** A camera position: the world point brought to the stage's eye, and the zoom (1 = the whole world). */
internal data class Shot(val scale: Float, val x: Float, val y: Float)

private const val NAGI_DP = 150f
private const val RITSU_DP = 58f
private const val SPROUT_W = 30f
private const val SPROUT_H = 56f
/** The name sign left of Nagi: the room its stake takes in the row, its height, and the widest its board grows. */
private const val SIGN_DP = 52f
private const val SIGN_H = 44f
private const val BOARD_DP = 64f
private const val TROUPE_DP = SIGN_DP + 4f + NAGI_DP + 6f + RITSU_DP + 2f + SPROUT_W
private const val GROUND_DP = 22f
/** The eye sits a little below the middle, so a framed face keeps some sky over it. */
private const val EYE = .56f

/**
 * The row as on Welcome (Nagi, Ritsu, then the sprout Ritsu waters), with room for the name sign on Nagi's left, standing
 * on the front hill, centered. On a small stage (a short phone, large text, the keyboard up) it shrinks about its feet,
 * never below half size.
 */
internal fun castOn(w: Float, h: Float, dp: Float): Cast {
    val nagiH = NAGI_DP / NAGI_RATIO
    val fit = minOf(1f, (w - 32f * dp) / (TROUPE_DP * dp), (h - 72f * dp) / (nagiH * dp)).coerceAtLeast(.5f)
    val ground = h - GROUND_DP * dp
    val u = dp * fit
    val left = w / 2f - TROUPE_DP * u / 2f
    val stake = left + SIGN_DP / 2f * u
    val sign = Rect(stake - BOARD_DP / 2f * u, ground - SIGN_H * u, stake + BOARD_DP / 2f * u, ground)
    val nagiLeft = left + (SIGN_DP + 4f) * u
    val nagi = Rect(nagiLeft, ground - nagiH * u, nagiLeft + NAGI_DP * u, ground)
    val ritsuLeft = nagi.right + 6f * u
    val ritsu = Rect(ritsuLeft, ground - RITSU_DP / RITSU_RATIO * u, ritsuLeft + RITSU_DP * u, ground)
    val sproutLeft = ritsu.right + 2f * u
    return Cast(nagi, ritsu, Rect(sproutLeft, ground - SPROUT_H * u, sproutLeft + SPROUT_W * u, ground), sign, fit)
}

/**
 * The camera for a step: tight on a face while he speaks, wider while something happens or more is in the picture. Held
 * inside the world, so the edge never has to stop the camera mid-move.
 */
internal fun IntroStep.shot(cast: Cast, w: Float, h: Float): Shot {
    fun on(subject: Rect, fill: Float, most: Float, x: Float = subject.center.x) = Shot((fill * h / subject.height).coerceIn(1f, most), x, subject.center.y)
    fun span(left: Float, right: Float, fill: Float, most: Float, y: Float) = Shot((w * fill / (right - left)).coerceIn(1f, most), (left + right) / 2f, y)
    return when (frame) {
        Frame.Nagi -> on(cast.nagi, .62f, 2f)
        Frame.Ritsu -> on(cast.ritsu, .5f, 2.4f, cast.ritsu.center.x + cast.ritsu.width * .3f)
        // Nagi reads the sign as it is written: the frame runs from the board to his far side.
        Frame.Naming -> span(cast.sign.left, cast.nagi.right, .9f, 1.7f, (cast.nagi.center.y + cast.sign.center.y) / 2f)
        // Nagi speaks while Ritsu waters, so the frame runs from Nagi's face to the sprout: the zoom is what that span allows.
        Frame.Watering -> span(cast.nagi.center.x - cast.nagi.width * .25f, cast.sprout.right + cast.sprout.width * .3f, .9f, 2f,
            (cast.nagi.center.y + cast.ritsu.center.y) / 2f)
        Frame.Pair -> span(cast.sign.left, cast.sprout.right, .8f, 1.4f, cast.nagi.center.y)
    }.held(w, h)
}

/** The shot moved just enough that its whole view lies inside the world. */
internal fun Shot.held(w: Float, h: Float): Shot {
    val k = scale.coerceAtLeast(1f)
    val minX = w / (2f * k); val maxX = (w - minX).coerceAtLeast(minX)
    val minY = h * EYE / k; val maxY = (h - h * (1f - EYE) / k).coerceAtLeast(minY)
    return Shot(k, x.coerceIn(minX, maxX), y.coerceIn(minY, maxY))
}

/**
 * The translation that brings a shot's point to the eye, held so the world's edge never shows (scale is at least 1). With
 * both ends of a move [held], the hold only touches the middle of a pull-back, by under 1 dp of speed a frame (12a; a
 * softplus bend measured worse, as its radius has to shrink with the room left).
 */
internal fun lensX(scale: Float, x: Float, w: Float) = (w * .5f - x * scale).coerceIn(w - w * scale, 0f)
internal fun lensY(scale: Float, y: Float, h: Float) = (h * EYE - y * scale).coerceIn(h - h * scale, 0f)

/** ρ of the zoom path: how much it trades panning for zooming out (√2, the value van Wijk & Nuij found most comfortable). */
private const val RHO = 1.4142135623730951

private fun pathStart(w0: Double, w1: Double, d: Double) = -asinh((w1 * w1 - w0 * w0 + RHO * RHO * RHO * RHO * d * d) / (2.0 * w0 * RHO * RHO * d))
private fun pathEnd(w0: Double, w1: Double, d: Double) = -asinh((w1 * w1 - w0 * w0 - RHO * RHO * RHO * RHO * d * d) / (2.0 * w1 * RHO * RHO * d))

/**
 * The camera [t] of the way from [a] to [b] on the smooth zoom-and-pan path of van Wijk & Nuij (2003; d3.interpolateZoom):
 * it pulls back as it pans and pushes in as it arrives, one curve at an even perceived pace. [w] turns zoom into view width.
 */
internal fun zoomAt(a: Shot, b: Shot, w: Float, t: Float): Shot {
    if (t <= 0f) return a
    if (t >= 1f) return b
    val w0 = w / a.scale.toDouble()
    val w1 = w / b.scale.toDouble()
    val dx = (b.x - a.x).toDouble()
    val dy = (b.y - a.y).toDouble()
    val d = sqrt(dx * dx + dy * dy)
    if (d < 1e-3) return Shot((w / (w0 * (w1 / w0).pow(t.toDouble()))).toFloat(), a.x + t * dx.toFloat(), a.y + t * dy.toFloat())
    val r0 = pathStart(w0, w1, d)
    val r = r0 + t * (pathEnd(w0, w1, d) - r0)
    val u = w0 / (RHO * RHO * d) * (cosh(r0) * tanh(r) - sinh(r0))
    return Shot((w * cosh(r) / (w0 * cosh(r0))).toFloat(), (a.x + u * dx).toFloat(), (a.y + u * dy).toFloat())
}

/** How long the path from [a] to [b] is (the paper's S): a short hop is quick, a long one unhurried. */
internal fun zoomLength(a: Shot, b: Shot, w: Float): Float {
    val w0 = w / a.scale.toDouble()
    val w1 = w / b.scale.toDouble()
    val d = sqrt(((b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y)).toDouble())
    return (if (d < 1e-3) abs(ln(w1 / w0)) else pathEnd(w0, w1, d) - pathStart(w0, w1, d)).toFloat() / RHO.toFloat()
}

internal fun glideMs(length: Float) = (450f + 650f * length).roundToInt().coerceIn(600, 1_200)

/** A camera move: eases in and lands long and soft. */
internal val GLIDE =CubicBezierEasing(.45f, 0f, .2f, 1f)
/** The rest of a move a finger let go of: already moving, so it starts at speed. */
private val RELEASE = CubicBezierEasing(.2f, .5f, .3f, 1f)

/**
 * The camera: a path from where it was ([from], kept as stage fractions so a resize carries it along) to a step's shot,
 * and how far along it is. The shots are worked out again every frame from the stage as it is, so the keyboard or the
 * name field changing the stage's size re-aims the same move instead of restarting it.
 */
@Stable private class Camera {
    var from by mutableStateOf(Shot(1f, .5f, .5f))
    /** Where the move goes; null is the wide view the introduction opens on. */
    var to by mutableStateOf<IntroStep?>(null)
    val t = Animatable(0f, .0005f)
    /** How far a finger has dragged the camera along the path; while set, it stands in for [t]. */
    var drag by mutableStateOf<Float?>(null)

    fun shot(cast: Cast, w: Float, h: Float): Shot {
        val end = to?.shot(cast, w, h) ?: Shot(1f, w / 2f, h / 2f).held(w, h)
        val p = drag ?: t.value
        return if (p >= 1f) end else zoomAt(Shot(from.scale, from.x * w, from.y * h), end, w, p)
    }

    fun startAt(now: Shot, next: IntroStep, w: Float, h: Float) { from = Shot(now.scale, now.x / w, now.y / h); to = next }

    /** A new move from wherever the camera is now (mid-move or dragged included) to [next]. */
    suspend fun glide(next: IntroStep, cast: Cast, w: Float, h: Float, easing: Easing = GLIDE, lead: Long = 0L, ms: Int? = null) {
        t.stop()
        val now = shot(cast, w, h)
        drag = null
        startAt(now, next, w, h)
        t.snapTo(0f)
        if (lead > 0L) delay(lead)
        t.animateTo(1f, tween(ms ?: glideMs(zoomLength(now, next.shot(cast, w, h), w)), easing = easing))
    }

    /** The rest of the move a swipe began, from where the finger let go. */
    suspend fun land(cast: Cast, w: Float, h: Float) {
        drag?.let { t.snapTo(it); drag = null }
        val next = to ?: return
        if (t.value >= 1f) return
        val full = glideMs(zoomLength(Shot(from.scale, from.x * w, from.y * h), next.shot(cast, w, h), w))
        t.animateTo(1f, tween(((1f - t.value) * full).roundToInt().coerceAtLeast(240), easing = RELEASE))
    }
}

/** Ritsu reading the pot on his step: three sensor labels rise from the soil into him, then he hands them to Nagi. */
@Stable private class RitsuRead {
    val progress = Animatable(0f)
    var face by mutableStateOf<Face?>(null)
    suspend fun run() {
        face = Face.Focus
        progress.snapTo(0f)
        progress.animateTo(1f, tween(1_800, easing = LinearEasing))
        face = Face.Happy
        delay(1_100)
        face = null
    }
}

@Composable internal fun Introduction(state: AppState, model: AgroViewModel) {
    val p = palette
    val density = LocalDensity.current
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val steps = IntroStep.entries
    var index by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[index]
    var name by rememberSaveable { mutableStateOf(state.displayName) }
    var nameFocused by remember { mutableStateOf(false) }
    val beat = remember { WelcomeBeat() }
    val cam = remember { Camera() }
    val reading = remember { RitsuRead() }
    var stage by remember { mutableStateOf(IntSize.Zero) }
    val w = stage.width.toFloat()
    val h = stage.height.toFloat()
    val cast = remember(stage) { castOn(w, h, density.density) }
    val canGo = step != IntroStep.Name || name.isNotBlank()
    val next = { if (canGo) { if (index < steps.lastIndex) { haptics.tick(); index++ } else model.finishIntro(name) } }
    BackHandler(index > 0) { index-- }
    // What the camera shows now, read in the draw phase by the world, the hills and the bubble's tail alike.
    val view = { if (still) Shot(1f, w / 2f, h / 2f) else cam.shot(cast, w, h) }

    // The camera follows the step: only a step change starts a move. The first is a slow push in on Nagi from the wide
    // view; after a swipe it runs the rest of the way the finger took it.
    LaunchedEffect(step, still) {
        if (still) { cam.drag = null; return@LaunchedEffect }
        val size = snapshotFlow { stage }.first { it != IntSize.Zero }
        val sw = size.width.toFloat()
        val sh = size.height.toFloat()
        val here = castOn(sw, sh, density.density)
        when (cam.to) {
            step -> cam.land(here, sw, sh)
            null -> cam.glide(step, here, sw, sh, lead = 250L, ms = 1_300)
            else -> cam.glide(step, here, sw, sh)
        }
    }
    // What the pair do on each step: Ritsu reads the pot on his own step, waters the sprout on "Water" (and again
    // whenever he is tapped there).
    val jobs = remember { arrayOfNulls<Job>(2) }
    LaunchedEffect(step, still) {
        beat.rest()
        beat.drops.snapTo(0f)
        jobs.forEach { it?.cancel() }
        reading.progress.snapTo(0f)
        reading.face = null
        when (step) {
            IntroStep.Ritsu -> if (!still) { delay(1_100); if (jobs[0]?.isActive != true) jobs[0] = launch { reading.run() } }
            IntroStep.Water -> if (still) beat.growth.snapTo(1f) else { delay(900); beat.water() }
            else -> Unit
        }
    }
    // Both watch a finger wherever it is on the stage (a step of a quarter, so the eyes ease between few positions).
    var finger by remember { mutableStateOf<Offset?>(null) }
    val watching by remember(cast, w, h, still) {
        derivedStateOf {
            finger?.let { f ->
                val s = view()
                val k = s.scale.coerceAtLeast(1f)
                val x = (f.x - lensX(k, s.x, w)) / k
                fun from(r: Rect) = (((x - r.center.x) / r.width).coerceIn(-1f, 1f) * 4f).roundToInt() / 4f
                from(cast.nagi) to from(cast.ritsu)
            }
        }
    }
    val nagiFace = when (step) {
        IntroStep.Hello, IntroStep.Ready -> Face.Happy
        IntroStep.Ritsu -> if (reading.face == Face.Happy) Face.Happy else Face.Neutral
        IntroStep.Name -> if (nameFocused) Face.Focus else Face.Happy
        IntroStep.Water -> beat.nagiFace
    }
    val nagiLook = watching?.first ?: when (step) {
        IntroStep.Ritsu -> 1f
        // Reading the sign on his left as it is written.
        IntroStep.Name -> if (nameFocused) -1f + min(1f, name.length / 24f) * .35f else null
        IntroStep.Water -> beat.nagiLook
        else -> null
    }
    val ritsuFace = when (step) {
        IntroStep.Ritsu -> reading.face ?: Face.Happy
        IntroStep.Ready -> Face.Happy
        IntroStep.Water -> beat.ritsuFace
        else -> Face.Neutral
    }
    val ritsuLook = watching?.second ?: when (step) {
        IntroStep.Hello, IntroStep.Name -> -1f
        IntroStep.Ritsu -> when (reading.face) { Face.Focus -> 1f; Face.Happy -> -1f; else -> null }
        IntroStep.Water -> beat.ritsuLook
        else -> null
    }
    val first = firstName(name)
    val signUp = animateFloatAsState(if (index >= IntroStep.Name.ordinal && first != null) 1f else 0f,
        if (still) snap() else spring(1f, 220f), label = "Papan nama")
    // The speaker's x on screen, read where the bubble draws: the tail follows him through every camera move.
    val speakerX = {
        val s = view()
        val k = s.scale.coerceAtLeast(1f)
        val subject = if (step.speaker == Speaker.Nagi) cast.nagi else cast.ritsu
        subject.center.x * k + lensX(k, s.x, w)
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(p.canvas)) {
        val tall = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = tall)) {
            Row(Modifier.statusBarsPadding().fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { if (index > 0) PlainButton("Kembali", { index-- }) }
                Dashes(index, steps.size)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (index < steps.lastIndex) PlainButton("Lewati", { model.finishIntro(null) })
                }
            }
            // The stage: the garden and the pair in one world under the camera. The garden lags a fifth of every pan.
            // Its top and bottom edges melt into the page: zoomed in, the garden's own fade no longer meets the canvas there.
            Box(Modifier.fillMaxWidth().weight(1f).heightIn(min = 220.dp).onSizeChanged { stage = it }.clipToBounds().testTag("intro-stage")
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) finger = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed }?.position
                    }
                }
                // A sideways drag moves the camera along the path to the next step (leftwards) or the one before, and on
                // release finishes the move or slides back. The name step will not go on without a name: it only gives a little.
                .pointerInput(still) {
                    val tracker = VelocityTracker()
                    var dx = 0f
                    var base = 0
                    var toward = 0
                    fun allowed(dir: Int) = dir != 0 && base + dir in steps.indices && (dir < 0 || steps[base] != IntroStep.Name || name.isNotBlank())
                    fun along(): Float {
                        val raw = abs(dx) / (size.width * .7f)
                        return if (allowed(toward)) raw.coerceAtMost(1f) else .08f * raw / (.08f + raw)
                    }
                    fun settle() {
                        val sw = size.width.toFloat()
                        val sh = size.height.toFloat()
                        scope.launch { cam.glide(steps[index], castOn(sw, sh, density.density), sw, sh, RELEASE) }
                    }
                    detectHorizontalDragGestures(
                        onDragStart = {
                            tracker.resetTracking(); dx = 0f; toward = 0; base = index
                            if (!still) {
                                val sw = size.width.toFloat()
                                val sh = size.height.toFloat()
                                cam.startAt(cam.shot(castOn(sw, sh, density.density), sw, sh), steps[base], sw, sh)
                                cam.drag = 0f
                                scope.launch { cam.t.stop() }
                            }
                        },
                        onDragEnd = {
                            val speed = -tracker.calculateVelocity().x * toward
                            val go = allowed(toward) && speed > -400.dp.toPx() && (along() > .3f || speed > 500.dp.toPx())
                            if (go) { haptics.tick(); index = base + toward } else if (!still) settle()
                        },
                        onDragCancel = { if (!still) settle() },
                    ) { change, amount ->
                        change.consume()
                        tracker.addPointerInputChange(change)
                        dx += amount
                        toward = if (dx < 0f) 1 else if (dx > 0f) -1 else 0
                        if (!still) {
                            cam.to = steps[if (base + toward in steps.indices) base + toward else base]
                            cam.drag = along()
                        }
                    }
                }
                .drawWithCache {
                    val fade = 40.dp.toPx()
                    val top = Brush.verticalGradient(0f to p.canvas, 1f to Color.Transparent, startY = 0f, endY = fade)
                    val bottom = Brush.verticalGradient(0f to Color.Transparent, 1f to p.canvas, startY = size.height - fade, endY = size.height)
                    onDrawWithContent {
                        drawContent()
                        drawRect(top, size = Size(size.width, fade))
                        drawRect(bottom, Offset(0f, size.height - fade), Size(size.width, fade))
                    }
                }) {
                if (stage != IntSize.Zero) Box(Modifier.fillMaxSize().graphicsLayer {
                    val s = view()
                    val k = s.scale.coerceAtLeast(1f)
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = k; scaleY = k
                    translationX = lensX(k, s.x, w); translationY = lensY(k, s.y, h)
                }) {
                    WelcomeGarden(beat, { 0f }, Modifier.fillMaxSize().graphicsLayer {
                        val s = view()
                        val k = s.scale.coerceAtLeast(1f)
                        translationX = -.2f * lensX(k, s.x, w) / k
                    })
                    fun Modifier.at(r: Rect) = offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                        .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                    NameSign(first, cast, signUp)
                    Nagi(Modifier.at(cast.nagi).nagiSeat("intro"), face = nagiFace, look = nagiLook, interactive = true)
                    SensorChips(reading.progress, cast)
                    Ritsu(Modifier.at(cast.ritsu), face = ritsuFace, look = ritsuLook, interactive = true, onTap = {
                        if (!still && step == IntroStep.Ritsu && jobs[0]?.isActive != true) jobs[0] = scope.launch { reading.run() }
                        if (!still && step == IntroStep.Water && jobs[1]?.isActive != true) jobs[1] = scope.launch { beat.water() }
                    }, tapLabel = when (step) {
                        IntroStep.Ritsu -> "Minta Ritsu membaca pot"
                        IntroStep.Water -> "Minta Ritsu menyiram tunas"
                        else -> null
                    })
                    // Drawn at its Welcome size and scaled with the pair, so the falling drops still start at Ritsu.
                    WaterSprout(beat, Modifier.offset { IntOffset(cast.sprout.left.roundToInt(), cast.sprout.top.roundToInt()) }
                        .size(SPROUT_W.dp, SPROUT_H.dp).graphicsLayer { transformOrigin = TransformOrigin(0f, 0f); scaleX = cast.fit; scaleY = cast.fit })
                }
            }
            val tail = with(density) { 16.dp.toPx() }
            SpeechBubble(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), tailX = { speakerX() - tail }) {
                // The bubble is as tall as its longest words on every step, so the stage above never changes size
                // between steps and the pair never slide while the camera moves.
                Box {
                    steps.forEach { s ->
                        Column(Modifier.fillMaxWidth().alpha(0f).clearAndSetSemantics {}) {
                            Text(s.headline(name), style = T.title1)
                            Text(s.body, Modifier.padding(top = 6.dp), style = T.callout)
                        }
                    }
                    AnimatedContent(step, Modifier.fillMaxWidth(), transitionSpec = {
                        val rise = if (still) fadeIn(tween(Motion.REDUCED_FADE))
                        else fadeIn(tween(220, easing = Motion.Emphasized)) + slideInVertically(Motion.element()) { it / 10 }
                        (rise togetherWith fadeOut(tween(140, easing = Motion.Emphasized))).using(SizeTransform(clip = false))
                    }, label = "Kata perkenalan") { shownStep ->
                        // One polite live region: TalkBack reads each step's words as they arrive.
                        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                            Text(shownStep.headline(name), Modifier.semantics { heading() }, style = T.title1, color = p.ink)
                            Text(shownStep.body, Modifier.padding(top = 6.dp), style = T.callout, color = p.secondary)
                        }
                    }
                }
            }
            AnimatedVisibility(step == IntroStep.Name, enter = expandVertically(Springs.smooth()) + fadeIn(tween(220)),
                exit = shrinkVertically(Springs.smooth()) + fadeOut(tween(160))) {
                Group(Modifier.padding(top = 14.dp)) {
                    FieldRow("Nama", name, { if (it.length <= 40) name = it }, placeholder = "Nama panggilan", type = ContentType.PersonFullName,
                        capitalize = true, ime = ImeAction.Done, onIme = next, onFocus = { nameFocused = it })
                }
            }
            PrimaryButton(if (index == steps.lastIndex) "Ke Hari ini" else "Lanjut", next,
                Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp).fillMaxWidth(), enabled = canGo)
        }
    }
}

private val SENSORS = listOf("Lembap", "Suhu", "pH")

/**
 * Ritsu's reading, in world px: the three labels leave the soil by the sprout one after another, arc over his head and
 * sink into the top of the drop (drawn behind him, clear of his eyes). Placed and faded in the layout and draw phases, so
 * the moving labels never recompose. Decorative: the step's words say what he reads.
 */
@Composable private fun SensorChips(progress: Animatable<Float, *>, cast: Cast) {
    val p = palette
    val density = LocalDensity.current
    val u = density.density * cast.fit
    val style = T.caption.copy(fontSize = with(density) { (6.5f * cast.fit).dp.toSp() }, lineHeight = with(density) { (8f * cast.fit).dp.toSp() })
    val start = Offset(cast.sprout.center.x, cast.sprout.bottom - 4f * u)
    val end = Offset(cast.ritsu.center.x + cast.ritsu.width * .08f, cast.ritsu.top + cast.ritsu.height * .34f)
    val bend = Offset((start.x + end.x) / 2f + 6f * u, cast.ritsu.top - 26f * u)
    SENSORS.forEachIndexed { i, label ->
        Text(label, Modifier.clearAndSetSemantics {}.layout { measurable, _ ->
            val chip = measurable.measure(Constraints())
            layout(0, 0) {
                val q = ((progress.value - i * .16f) / .68f).coerceIn(0f, 1f)
                if (q > 0f && q < 1f) {
                    val e = FastOutSlowInEasing.transform(q)
                    val a = 1f - e
                    val x = a * a * start.x + 2f * a * e * bend.x + e * e * end.x
                    val y = a * a * start.y + 2f * a * e * bend.y + e * e * end.y
                    chip.placeWithLayer((x - chip.width / 2f).roundToInt(), (y - chip.height / 2f).roundToInt()) {
                        alpha = minOf(1f, q / .15f, (1f - q) / .2f)
                        val s = minOf(1f, .6f + q * 2.5f) * (1f - .5f * ((q - .7f) / .3f).coerceIn(0f, 1f))
                        scaleX = s; scaleY = s
                    }
                }
            }
        }.background(p.raised, CircleShape).padding(horizontal = (5f * cast.fit).dp, vertical = (2f * cast.fit).dp),
            style = style, color = p.wetInk, maxLines = 1, softWrap = false)
    }
}

/**
 * The sign Nagi plants on the name step: the name he will call the owner by, written as it is typed, on a small board on
 * a stake left of him. It grows up out of the ground and stays in the garden to the end. Decorative: the field holds the
 * name for a screen reader.
 */
@Composable private fun NameSign(first: String?, cast: Cast, up: State<Float>) {
    val p = palette
    val density = LocalDensity.current
    val fit = cast.fit
    // The last name written stays on the board while it sinks, so clearing the field never empties it on the way down.
    val written = remember { arrayOf("") }
    if (first != null) written[0] = first
    val stake = cast.sign.center.x
    val ground = cast.sign.bottom
    Column(Modifier.clearAndSetSemantics {}.layout { measurable, _ ->
        val sign = measurable.measure(Constraints(maxWidth = (BOARD_DP * fit * density.density).roundToInt()))
        layout(0, 0) {
            val g = up.value
            if (g > 0f) sign.placeWithLayer((stake - sign.width / 2f).roundToInt(), (ground - sign.height).roundToInt()) {
                transformOrigin = TransformOrigin(.5f, 1f)
                scaleY = g; scaleX = .7f + .3f * g
                alpha = minOf(1f, g * 2.5f)
            }
        }
    }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(written[0], Modifier.animateContentSize(spring(1f, 600f)).widthIn(min = (36f * fit).dp)
            .background(p.soilDry, RoundedCornerShape((5f * fit).dp)).padding(horizontal = (7f * fit).dp, vertical = (3f * fit).dp),
            style = T.caption.copy(fontSize = with(density) { (10f * fit).dp.toSp() }, lineHeight = with(density) { (13f * fit).dp.toSp() },
                fontWeight = FontWeight.SemiBold),
            color = p.soilWet, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Box(Modifier.size((4f * fit).dp, (20f * fit).dp).background(p.potRim, RoundedCornerShape((2f * fit).dp)))
    }
}

/** Continuous calm step progress capsule (Tiimo onboarding feel), read as one line ("Langkah 2 dari 5"). */
@Composable private fun Dashes(at: Int, count: Int) {
    val p = palette
    val still = LocalReducedMotion.current
    val target = ((at + 1f) / count.coerceAtLeast(1)).coerceIn(0f, 1f)
    val fill by animateFloatAsState(target, if (still) snap() else Motion.element(), label = "Progres langkah")
    Box(
        Modifier
            .width(88.dp)
            .height(6.dp)
            .clip(CircleShape)
            .background(p.separator)
            .clearAndSetSemantics { contentDescription = "Langkah ${at + 1} dari $count" },
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fill.coerceAtLeast(.08f))
                .clip(CircleShape)
                .background(p.tint),
        )
    }
}

/**
 * A mascot's speech bubble: a raised card with a soft tail on its top edge, pointing up at whoever speaks. [tailX] is
 * the tail's x in the bubble (read while drawing, so it can follow a moving speaker); null centers it.
 */
@Composable internal fun SpeechBubble(modifier: Modifier = Modifier, tailX: (() -> Float)? = null, content: @Composable ColumnScope.() -> Unit) {
    val fill = palette.raised
    val path = remember { Path() }
    Column(modifier.padding(top = 10.dp).drawBehind {
        val r = 22.dp.toPx()
        val half = 10.dp.toPx()
        val tip = 10.dp.toPx()
        val x = (tailX?.invoke() ?: (size.width / 2f)).coerceIn(r + half, size.width - r - half)
        path.reset()
        path.addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
        path.moveTo(x - half, 1f)
        path.cubicTo(x - half * .45f, 1f, x - 2.dp.toPx(), -tip + 1.5.dp.toPx(), x, -tip)
        path.cubicTo(x + 2.dp.toPx(), -tip + 1.5.dp.toPx(), x + half * .45f, 1f, x + half, 1f)
        path.close()
        drawPath(path, fill)
    }.padding(horizontal = 18.dp, vertical = 14.dp), content = content)
}
