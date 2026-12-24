package id.smartagro.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.*

/*
 * The Sinar card (Maliq 2026-12-24): the balance lives on one card, as in a bank or crypto app. On Akun it stands in its
 * leather pocket ([SinarPocket]); in the wallet the same card lies free and turns over under the finger ([SinarCard]).
 */

internal fun cardBack(angle: Float) = Math.floorMod((angle / 180f).roundToInt(), 2) == 1

/** The side a card thrown at [speed] degrees a second comes to rest on, at most one turn from where it was taken up. */
internal fun cardRest(from: Float, angle: Float, speed: Float): Float {
    val start = (from / 180f).roundToInt() * 180f
    return (((angle + speed * .16f) / 180f).roundToInt() * 180f).coerceIn(start - 180f, start + 180f)
}

private const val CARD = 1.585f

/** The product's sprout, large and cut by the card's edge. */
private fun sprout(size: Size): Path = Path().apply {
    val foot = Offset(size.width * .8f, size.height * .72f)
    val long = size.width * .3f
    fun leaf(turn: Float) {
        val c = cos(turn)
        val s = sin(turn)
        fun at(x: Float, y: Float) = Offset(foot.x + (x * c - y * s) * long, foot.y - (x * s + y * c) * long)
        val (a, b, end) = listOf(at(.2f, .42f), at(.72f, .34f), at(1f, 0f))
        val (d, e) = listOf(at(.72f, -.34f), at(.2f, -.42f))
        moveTo(foot.x, foot.y)
        cubicTo(a.x, a.y, b.x, b.y, end.x, end.y)
        cubicTo(d.x, d.y, e.x, e.y, foot.x, foot.y)
        close()
    }
    leaf(.62f)
    leaf(PI.toFloat() - .62f)
    addRoundRect(RoundRect(foot.x - long * .055f, foot.y, foot.x + long * .055f, size.height * 1.2f, CornerRadius(long * .05f)))
}

/** Satin terracotta. The light lies where the phone is tilted, runs with a turn, and crosses once when Sinar arrive ([sweep] 0 to 1). */
private fun Modifier.satin(tilt: FloatState, sweep: () -> Float = { 1f }, turn: () -> Float = { 0f }) = drawWithCache {
    val outline = Path().apply { addRoundRect(RoundRect(size.toRect(), CornerRadius(size.width * .05f))) }
    val body = Brush.linearGradient(listOf(CardTone.lit, CardTone.deep), Offset(size.width * .1f, 0f), Offset(size.width * .9f, size.height))
    val mark = sprout(size)
    val reach = size.width * .62f
    val glow = Brush.radialGradient(listOf(Color.White.copy(alpha = .22f), Color.Transparent), Offset.Zero, reach)
    val wide = size.width * .3f
    val band = Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .34f), Color.Transparent), Offset(-wide, -wide * .4f), Offset(wide, wide * .4f))
    val edge = Brush.verticalGradient(0f to Color.White.copy(alpha = .55f), .3f to Color.White.copy(alpha = .08f), 1f to Color.Black.copy(alpha = .28f))
    val line = Stroke(1.dp.toPx())
    onDrawBehind {
        drawPath(outline, body)
        clipPath(outline) {
            if (!cardBack(turn())) { // the back carries text there
                translate(0f, 1.dp.toPx()) { drawPath(mark, Color.White, alpha = .16f) }
                drawPath(mark, CardTone.deep)
            }
            val lean = tilt.floatValue * .5f + sin(Math.toRadians(turn().toDouble())).toFloat() * .8f
            translate(size.width * (.62f + lean), size.height * -.1f) { drawCircle(glow, reach, Offset.Zero) }
            val s = sweep()
            if (s > 0f && s < 1f) translate(-wide + (size.width + 2 * wide) * s, size.height / 2) { drawRect(band, Offset(-wide, -size.height), Size(wide * 2, size.height * 2)) }
        }
        drawPath(outline, edge, style = line)
    }
}

/** What is printed on the card: how much, the sun it is counted in, and whose it is. */
@Composable private fun BoxScope.CardFront(name: String, number: @Composable () -> Unit) {
    Row(Modifier.align(Alignment.TopStart).padding(end = 52.dp), verticalAlignment = Alignment.Bottom) {
        Box(Modifier.weight(1f, fill = false)) { number() }
        Text(Sinar.NAME, Modifier.padding(start = 8.dp, bottom = 7.dp),
            style = T.body.copy(fontWeight = FontWeight.Medium, fontSize = capped(18), lineHeight = capped(22)), color = CardTone.ink)
    }
    SinarFace(Modifier.align(Alignment.TopEnd).zoom("sinar-coin").size(36.dp))
    Text(name, Modifier.align(Alignment.BottomStart).padding(end = 96.dp),
        style = T.body.copy(fontWeight = FontWeight.Medium, fontSize = capped(16), lineHeight = capped(20)), color = CardTone.ink, maxLines = 2)
}

/** Very long balances shrink to the card instead of being cut. */
internal fun Modifier.fitWidth() = layout { measurable, constraints ->
    val full = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val fit = minOf(1f, constraints.maxWidth.toFloat() / full.width.coerceAtLeast(1))
    layout((full.width * fit).roundToInt(), (full.height * fit).roundToInt()) {
        full.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = fit
            scaleY = fit
        }
    }
}

/** The card by itself: a finger across it turns it, a tap turns it over. On arrival it leans a little, so the other side is no secret. */
@Composable internal fun SinarCard(name: String, tilt: FloatState, modifier: Modifier = Modifier, sweep: () -> Float = { 1f },
                                   back: @Composable ColumnScope.() -> Unit, number: @Composable () -> Unit) {
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val angle = remember { Animatable(0f) }
    val hand = remember { floatArrayOf(0f, 0f) } // the side it rests on, and where the finger holds it
    var move by remember { mutableStateOf<Job?>(null) }
    val turned by remember { derivedStateOf { cardBack(angle.value) } }
    fun turn(to: Float, speed: Float = 0f) {
        move?.cancel()
        if (to != hand[0]) {
            haptics.tick()
            UiSounds.play(context, UiSounds.Cue.Pull)
        }
        hand[0] = to
        move = scope.launch { if (still) angle.snapTo(to) else angle.animateTo(to, settle(.62f), speed) }
    }
    if (rememberFirst("Kartu Sinar")) LaunchedEffect(Unit) {
        delay(900)
        if (move == null) move = scope.launch {
            angle.animateTo(-16f, settle(.7f))
            angle.animateTo(0f, settle(.9f))
        }
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val degrees = 180f / with(LocalDensity.current) { maxWidth.toPx() * .8f }
        // Its own shadow: the system's keeps a hole the shape of the card, which shows as a pale patch while it turns.
        Box(Modifier.fillMaxWidth().aspectRatio(CARD).drawWithCache {
            val rx = size.width * .56f
            val soft = Brush.radialGradient(0f to CardTone.shade.copy(alpha = .5f), .72f to CardTone.shade.copy(alpha = .3f), 1f to Color.Transparent,
                center = Offset.Zero, radius = rx)
            onDrawBehind {
                val facing = abs(cos(Math.toRadians(angle.value.toDouble()))).toFloat()
                translate(size.width / 2, size.height * .94f) {
                    scale(.2f + .8f * facing, .17f, Offset.Zero) { drawCircle(soft, rx, Offset.Zero) }
                }
            }
        })
        Box(Modifier.fillMaxWidth().aspectRatio(CARD)
            // draggable, not detectHorizontalDragGestures: next to clickable the latter gives up on a finger's small first steps.
            .draggable(rememberDraggableState { dx ->
                hand[1] += dx * degrees
                val at = hand[1]
                scope.launch { angle.snapTo(at) }
            }, Orientation.Horizontal, enabled = !still, onDragStarted = {
                move?.cancel()
                move = null
                hand[1] = angle.value
            }, onDragStopped = { speed ->
                turn(cardRest(hand[0], hand[1], speed * degrees), (speed * degrees).coerceIn(-900f, 900f))
            })
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = "Balik kartu") { turn(hand[0] + 180f) }
            .semantics(mergeDescendants = true) { }
            .graphicsLayer {
                rotationY = angle.value + tilt.floatValue * 5f
                cameraDistance = 16f * density
            }
            .satin(tilt, sweep) { angle.value }) {
            Box(Modifier.fillMaxSize().then(if (turned) Modifier.clearAndSetSemantics { } else Modifier)
                .graphicsLayer { alpha = if (turned) 0f else 1f }.padding(20.dp)) { CardFront(name, number) }
            Column(Modifier.fillMaxSize().then(if (turned) Modifier else Modifier.clearAndSetSemantics { })
                .graphicsLayer { scaleX = -1f; alpha = if (turned) 1f else 0f }.padding(20.dp),
                verticalArrangement = Arrangement.Center, content = back)
        }
    }
}

// The pocket's pictures share one frame of 3.66 by 1.39 units (kartu.py); the card is 3.28 wide and stands LIFT above it.
private const val FRAME = 3.66f
private const val LIFT = 1.3f

/**
 * The card in its pocket. A press lifts it, a tap opens the wallet, and holding it lets the finger draw it out; a plain
 * upward swipe stays the page's own scroll.
 */
@Composable internal fun SinarPocket(balance: Long?, name: String, line: String, onClick: () -> Unit) {
    val p = palette
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val peek = animateFloatAsState(if (pressed) 1f else 0f, if (still) snap() else settle(.4f), label = "Kartu terangkat")
    val pull = remember { Animatable(0f) }
    val first = rememberFirst("Saku Sinar")
    val rise = remember { Animatable(if (first) 0f else 1f) }
    LaunchedEffect(Unit) { if (rise.value < 1f) rise.animateTo(1f, tween(900, 160, Motion.EaseOut)) }
    val tilt = rememberTilt(true, damped = true)
    val large = largeText()
    fun open() {
        UiSounds.play(context, UiSounds.Cue.Pull)
        onClick()
    }
    fun back() = scope.launch { pull.animateTo(0f, if (still) snap() else settle(.5f)) }
    Column(Modifier.arrive().fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 14.dp)
        .clickable(touch, null, role = Role.Button, onClickLabel = "Buka dompet", onClick = ::open).semantics(mergeDescendants = true) { }) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val unit = maxWidth / FRAME
            val room = 14.dp
            val lip = unit * LIFT + room
            Box(Modifier.fillMaxWidth().height(lip + unit * 1.39f)) {
                val leather = Modifier.offset(y = lip).fillMaxWidth().height(unit * 1.39f)
                Image(painterResource(R.drawable.pocket_back), null, leather.drawBehind {
                    // The pocket lies on the page: a soft shadow under its lower edge.
                    val r = size.width * .5f
                    val at = Offset(center.x, size.height - 6.dp.toPx())
                    scale(1f, .12f, at) {
                        drawCircle(Brush.radialGradient(listOf(CardTone.shade.copy(alpha = if (p.dark) .9f else .6f), Color.Transparent), at, r), r, at)
                    }
                }, contentScale = ContentScale.FillBounds)
                Box(Modifier.fillMaxWidth().height(lip + unit * 1.36f).clipToBounds()) {
                    Box(Modifier.offset(x = unit * .19f, y = room).size(unit * 3.28f, unit * 3.28f / CARD).graphicsLayer {
                        translationY = (1f - rise.value) * unit.toPx() * .7f - peek.value * 8.dp.toPx() - pull.value
                        translationX = tilt.floatValue * 3.dp.toPx()
                        rotationZ = tilt.floatValue * .7f
                    }.zoom("sinar-card").satin(tilt).pointerInput(still) {
                        val far = 64.dp.toPx()
                        detectDragGesturesAfterLongPress(onDragStart = { haptics.tick() }, onDragCancel = { back() }, onDragEnd = {
                            if (pull.value > far) {
                                open()
                                scope.launch { delay(700); pull.snapTo(0f) }
                            } else back()
                        }) { change, by ->
                            change.consume()
                            val to = (pull.value - by.y).coerceIn(0f, far * 1.7f)
                            scope.launch { pull.snapTo(to) }
                        }
                    }) {
                        // Printed where it can be read: above the lip.
                        Box(Modifier.fillMaxWidth().height(unit * (LIFT + .06f)).padding(start = 20.dp, top = 14.dp, end = 18.dp, bottom = 8.dp)) { CardFront(name) {
                            Text(balance?.let(::grouped) ?: "…", Modifier.fitWidth(), style = T.figure.copy(fontSize = capped(52), lineHeight = capped(58),
                                fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), color = CardTone.ink, maxLines = 1)
                        } }
                    }
                }
                Image(painterResource(R.drawable.pocket_front), null, leather.drawBehind {
                    // The lip shades the card behind it.
                    val u = size.width / FRAME
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .4f)), .02f * u, .42f * u), Offset(u * .19f, .02f * u), Size(u * 3.28f, u * .4f))
                }, contentScale = ContentScale.FillBounds)
                if (!large) Column(Modifier.align(Alignment.BottomStart).padding(start = unit * .3f, end = unit * .3f, bottom = unit * .22f)) {
                    Text("Dompet ${Sinar.NAME}", style = T.headline, color = CardTone.ink)
                    Text(line, Modifier.padding(top = 1.dp), style = T.footnote, color = CardTone.ink.copy(alpha = .84f))
                }
            }
        }
        if (large) {
            Text("Dompet ${Sinar.NAME}", Modifier.padding(start = 8.dp, top = 12.dp), style = T.title3, color = p.ink)
            Text(line, Modifier.padding(start = 8.dp), style = T.subhead, color = p.secondary)
        }
    }
}
