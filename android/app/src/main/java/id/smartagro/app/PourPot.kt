package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.translate

internal fun waterAmount(text: String) = text.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= 100_000 }
internal fun waterFraction(amount: Double) = (amount / 1000).toFloat().coerceIn(.05f, 1f)
internal fun snappedWater(fraction: Float) = (fraction.coerceIn(.05f, 1f) * 20).roundToInt() * 50.0

// The pot is the subject here, so the plant's canvas is drawn larger than the box and its leaves fade out above it.
private const val ZOOM = 2.4f
private const val WINDOW_TOP = .79f
// The open soil inside the rim, where granules come to rest.
private const val SOIL_TOP = .697f
private const val WINDOW_BASE = .945f

/** Where [share] of the plant canvas lands in a box of [height], with the canvas standing on the box's floor. */
internal fun potY(share: Float, height: Float) = height - height * ZOOM * (1f - share)

@Composable internal fun PourPot(render: PlantRender?, amount: Double, saving: Boolean,
    kind: String = "watering", compactJournal: Boolean = false, inspection: InspectionState? = null,
    onInspect: (InspectionState) -> Unit = {}, onAmount: (Double) -> Unit) {
    val p = palette
    val still = LocalReducedMotion.current
    val watering = kind == "watering"
    val inspecting = kind == "inspection"
    val feeding = kind == "fertilizing"
    val compact = largeText() || LocalConfiguration.current.screenHeightDp <= 640
    val haptics = rememberHaptics()
    val update by rememberUpdatedState(onAmount)
    val current by rememberUpdatedState(amount)
    val level = remember { Animatable(waterFraction(amount)) }
    var finger by remember { mutableFloatStateOf(Float.NaN) }
    var dragging by remember { mutableStateOf(false) }
    var releaseId by remember { mutableIntStateOf(0) }
    var speed by remember { mutableFloatStateOf(0f) }
    val tilt = animateFloatAsState(if (still) 0f else speed, if (still) snap() else Motion.liquid(), label = "Permukaan")
    LaunchedEffect(speed) { if (speed != 0f) { delay(80); speed = 0f } }
    LaunchedEffect(amount, dragging, still, releaseId) {
        if (dragging) return@LaunchedEffect
        val release = !finger.isNaN()
        if (release) {
            level.snapTo(finger)
            finger = Float.NaN
        }
        val target = waterFraction(amount)
        if (still) level.snapTo(target) else level.animateTo(target, if (release) Motion.element() else Motion.screen())
    }
    val soak = animateFloatAsState(if (saving) 1f else 0f, if (still) snap() else Motion.fade(420), label = "Meresap")
    val number = amount.toBigDecimal().stripTrailingZeros().toPlainString().replace('.', ',')
    val label = if (amount == 1000.0) "1 L" else "$number mL"
    val scope = rememberCoroutineScope()
    val drops = remember { mutableStateListOf<Granules>() }
    val fade = if (still) Motion.REDUCED_FADE else 220
    val water = animateFloatAsState(if (watering) 1f else 0f, Motion.fade(fade), label = "Air")
    val feed = animateFloatAsState(if (feeding) 1f else 0f, Motion.fade(fade), label = "Pupuk")
    // Watering and feeding happen at the soil, so the pot is close. A check or a note is about the plant, so the view
    // steps back until all of it stands in the frame.
    val whole = animateFloatAsState(if (render != null && (inspecting || kind == "note")) 1f else 0f,
        if (still) snap() else Motion.screen(), label = "Jarak pandang")
    val lean = remember { Animatable((inspection?.ordinal ?: 0) / 2f) }
    var direct by remember { mutableFloatStateOf(Float.NaN) }
    val status by rememberUpdatedState(inspection)
    val inspect by rememberUpdatedState(onInspect)
    LaunchedEffect(inspection, inspecting, still, direct.isNaN()) {
        if (!direct.isNaN()) return@LaunchedEffect
        val target = if (inspecting) (inspection?.ordinal ?: 0) / 2f else 0f
        if (still) lean.snapTo(target) else lean.animateTo(target, Motion.screen())
    }
    fun scatter(x: Float, y: Float) {
        if (drops.size >= 12) return
        val batch = Granules(x, y, Animatable(if (still) 1f else 0f))
        drops.add(batch)
        if (!still) scope.launch { batch.fall.animateTo(1f, Motion.fade(320)) }
    }
    val action = if (feeding) Modifier.semantics {
        contentDescription = "Tabur pupuk"
        onClick { scatter(.5f, .1f); true }
    }.pointerInput(still) {
        var last = Float.NaN
        fun add(at: Offset) {
            scatter(at.x / size.width, at.y / size.height)
            last = at.x
        }
        horizontalTouch(start = { last = Float.NaN }, tap = ::add, end = {}) { at, _ ->
            if (last.isNaN() || abs(at.x - last) >= 12.dp.toPx()) add(at)
        }
    } else if (inspecting) Modifier.pointerInput(still) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val initial = lean.value
            var horizontal: Boolean? = null
            var previous = status
            try {
                while (true) {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.isConsumed || !change.pressed) break
                    val d = change.position - down.position
                    if (horizontal == null) {
                        if (d.getDistance() <= viewConfiguration.touchSlop) continue
                        horizontal = abs(d.x) >= abs(d.y)
                    }
                    change.consume()
                    val travel = if (horizontal) d.x else d.y
                    val value = (initial + travel / (size.height * .6f)).coerceIn(0f, 1f)
                    val next = InspectionState.entries[(value * 2).roundToInt()]
                    direct = if (still) next.ordinal / 2f else value
                    if (previous != next) { previous = next; haptics.tick(); inspect(next) }
                }
            } finally {
                if (!direct.isNaN()) {
                    val start = direct
                    scope.launch { lean.snapTo(start); direct = Float.NaN }
                }
            }
        }
    } else Modifier
    val semantics = if (!watering) Modifier else Modifier.clearAndSetSemantics {
        contentDescription = "Takaran air"
        stateDescription = "$number mililiter"
        progressBarRangeInfo = ProgressBarRangeInfo(amount.toFloat().coerceIn(50f, 1000f), 50f..1000f, 18)
        setProgress { target ->
            if (!target.isFinite()) return@setProgress false
            val next = snappedWater(target / 1000)
            if (next == amount) false else { haptics.tick(); onAmount(next); true }
        }
    }
    Column(Modifier.fillMaxWidth().then(semantics), horizontalAlignment = Alignment.CenterHorizontally) {
        val tall = if (compactJournal) 96.dp else if (compact) 120.dp else 210.dp
        val gesture = if (!watering) action else Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                var previous = current
                val top = potY(WINDOW_TOP, size.height.toFloat())
                val depth = potY(WINDOW_BASE, size.height.toFloat()) - top
                // On the soil the water comes to the finger; from the leaves the drag starts at the present level.
                val onSoil = down.position.y in top..(top + depth)
                val offset = if (onSoil) 0f else top + depth * level.value - down.position.y
                fun pour(y: Float, press: Boolean = false) {
                    finger = ((y + offset - top) / depth).coerceIn(.05f, 1f)
                    val next = snappedWater(finger)
                    if (next != previous) {
                        haptics.tick()
                        previous = next
                        update(next)
                    } else if (press) update(next)
                }
                dragging = true
                try {
                    if (onSoil) pour(down.position.y, press = true)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        change.consume()
                        if (!change.pressed) break
                        val dt = (change.uptimeMillis - change.previousUptimeMillis).coerceAtLeast(1)
                        speed = ((change.previousPosition.y - change.position.y) / density / dt).coerceIn(-1f, 1f)
                        pour(change.position.y)
                    }
                } finally {
                    speed = 0f
                    dragging = false
                    releaseId++
                }
            }
        }
        PotBody(render, tall, gesture, drops, feed, water, whole, soak, tilt,
            { if (direct.isNaN()) lean.value else direct }) { if (finger.isNaN()) level.value else finger }
        if (watering) {
            if (dragging) Text(label, style = T.title1.copy(fontFeatureSettings = "tnum"), color = p.ink)
            else RollingText(label, T.title1, p.ink)
        }
    }
}

private class Granules(val x: Float, val y: Float, val fall: Animatable<Float, *>)

@Composable private fun PotBody(render: PlantRender?, tall: Dp, gesture: Modifier, drops: List<Granules>,
    feed: State<Float>, water: State<Float>, whole: State<Float>, soak: State<Float>, tilt: State<Float>,
    wilt: () -> Float, fraction: () -> Float) {
    val p = palette
    Box(Modifier.size(260.dp, tall).then(gesture)
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithCache {
            val rim = potY(PlantRender.RIM, size.height)
            val fade = minOf(64.dp.toPx(), rim * .92f)
            val veil = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, endY = fade)
            onDrawWithContent {
                drawContent()
                // Up close the leaves run out of the frame and melt away; the veil leaves as the whole plant comes in.
                if (render != null && fade > 0f && whole.value < 1f) translate(top = -fade * whole.value) {
                    drawRect(veil, size = Size(size.width, fade), blendMode = BlendMode.DstIn)
                }
            }
        }
        .graphicsLayer {
            transformOrigin = TransformOrigin(.5f, 1f)
            scaleX = 1f + (1f / ZOOM - 1f) * whole.value
            scaleY = scaleX
        }) {
        if (render != null) PlantStage(render, Modifier.align(Alignment.BottomCenter)
            .wrapContentSize(Alignment.BottomCenter, unbounded = true)
            .requiredSize(tall * ZOOM * (PlantRender.WIDTH / PlantRender.HEIGHT), tall * ZOOM), wilt = wilt)
        Spacer(Modifier.matchParentSize().graphicsLayer { alpha = 1f - whole.value }.drawWithCache {
            val w = size.height * ZOOM * PlantRender.WIDTH / PlantRender.HEIGHT
            val cx = size.width / 2
            val inset = 9.dp.toPx()
            val top = potY(WINDOW_TOP, size.height)
            val bottom = potY(WINDOW_BASE, size.height)
            val half = w * .155f - inset
            val foot = w * .140f - inset
            val round = minOf(12.dp.toPx(), foot, (bottom - top) / 2)
            val soil = Path().apply {
                moveTo(cx - half + round, top)
                lineTo(cx + half - round, top)
                quadraticTo(cx + half, top, cx + half, top + round)
                lineTo(cx + foot, bottom - round)
                quadraticTo(cx + foot, bottom, cx + foot - round, bottom)
                lineTo(cx - foot + round, bottom)
                quadraticTo(cx - foot, bottom, cx - foot, bottom - round)
                lineTo(cx - half, top + round)
                quadraticTo(cx - half, top, cx - half + round, top)
                close()
            }
            val dry = lerp(p.soilDry, Soil, .8f)
            val wet = p.soilWet
            val rim = potY(PlantRender.RIM, size.height)
            val floor = potY(PlantRender.POT_BASE, size.height)
            val wall = Path().apply {
                moveTo(cx - w * .16f, rim); lineTo(cx + w * .16f, rim); lineTo(cx + w * .13f, floor); lineTo(cx - w * .13f, floor); close()
            }
            val roots = Path().apply {
                for ((x, y) in listOf(-.62f to .5f, -.3f to .86f, .04f to .66f, .34f to .9f, .66f to .46f)) {
                    moveTo(cx + half * x * .18f, top)
                    quadraticTo(cx + half * x * .3f, top + (bottom - top) * y * .6f, cx + half * x, top + (bottom - top) * y)
                }
            }
            val damp = 18.dp.toPx()
            val glow = Brush.verticalGradient(0f to p.water.copy(alpha = 0f), 1f to p.water.copy(alpha = .62f), startY = -damp, endY = 0f)
            val surface = potY(SOIL_TOP, size.height)
            val front = Path()
            val boundary = Path()
            val line = Stroke(1.5.dp.toPx())
            val root = Stroke(1.3.dp.toPx(), cap = StrokeCap.Round)
            val shade = Stroke(9.dp.toPx())
            val edge = Stroke(1.dp.toPx())
            val ripples = FloatArray(33) { i ->
                val a = i * PI / 16
                (sin(a * 2) + .46 * sin(a * 3 + .8)).toFloat() * 1.6.dp.toPx()
            }
            onDrawBehind {
                if (render == null) {
                    drawPath(wall, p.pot)
                    drawLine(p.potRim, Offset(cx - w * .165f, rim), Offset(cx + w * .165f, rim), 12.dp.toPx(), StrokeCap.Round)
                }
                val t = soak.value
                val fraction = fraction()
                val progress = fraction + (1f - fraction) * t
                val y = top + (bottom - top) * progress
                val slope = tilt.value.coerceIn(-1f, 1f) * 4.dp.toPx()
                clipPath(soil) {
                    drawRect(dry)
                    front.reset()
                    boundary.reset()
                    front.moveTo(cx - half, top)
                    for (i in 0..32) {
                        val x = i / 16f - 1f
                        val px = cx + half * x
                        val py = y + (ripples[i] + x * slope) * minOf(1f, (1f - progress) * 10)
                        front.lineTo(px, py)
                        if (i == 0) boundary.moveTo(px, py) else boundary.lineTo(px, py)
                    }
                    front.lineTo(cx + half, top)
                    front.close()
                    drawPath(front, lerp(wet, dry, .16f * t), alpha = water.value)
                    clipPath(front) {
                        translate(top = y + 4.dp.toPx()) {
                            drawRect(glow, Offset(cx - half, -damp), Size(half * 2, damp), alpha = water.value * (1f - t))
                        }
                    }
                    drawPath(boundary, p.water, alpha = water.value * .7f * (1f - t), style = line)
                    for (i in 1..30) {
                        val at = Offset(cx + half * ((i * 37 % 101) / 50f - 1f), top + (bottom - top) * (i * 19 % 31) / 31f)
                        drawCircle(if (i % 3 == 0) Color.White else Color.Black, (.7f + i % 4 * .4f).dp.toPx(), at, alpha = .16f)
                    }
                    drawPath(roots, Color.White, alpha = .34f, style = root)
                    drawPath(soil, Color.Black, alpha = .13f, style = shade)
                }
                drawPath(soil, Color.White, alpha = .28f, style = edge)
                if (feed.value > 0f) for (i in drops.indices) {
                    val batch = drops[i]
                    val progress = batch.fall.value
                    val startX = batch.x * size.width
                    val startY = batch.y * size.height
                    for (j in 0..4) {
                        val x = cx + ((startX - cx) * .55f + ((i * 7 + j * 13) % 23 - 11) * half / 11)
                            .coerceIn(-half * .85f, half * .85f)
                        val y = surface + ((i * 3 + j * 7) % 9 - 4) * .9f * density + t * 5.dp.toPx()
                        drawCircle(if (j % 2 == 0) p.sun else p.onTint, (1.6f + j % 3 * .35f) * density,
                            Offset(startX + (x - startX) * progress, startY + (y - startY) * progress),
                            alpha = feed.value * (1 - t))
                    }
                }
            }
        })
    }
}
