package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/* Rincian's pot through the last day: one hour marker moves the soil's water, the sky, the number and the sentence. */

/** Minutes the marker can travel back. */
internal const val DAY_MINUTES = 1440f
/** Two readings further apart than this are not joined: the hours between them are unknown, not guessed. */
private const val GAP_MINUTES = 90f

/** The trusted moisture of the 24 hours up to [end], as minutes before it, oldest first. */
internal class SoilDay(readings: List<Reading>, latest: Reading?) {
    private val all = chartSegments(readings + listOfNotNull(latest), Sensor.Moisture).flatten().distinctBy { it.at }
    val end: Instant? = all.lastOrNull()?.at
    private val points = all.filter { Duration.between(it.at, end).toMinutes() <= DAY_MINUTES }
    val back = FloatArray(points.size) { Duration.between(points[it].at, end).toMillis() / 60_000f }
    val value = FloatArray(points.size) { points[it].value!!.toFloat() }
    /** Enough of a day to travel through. */
    val ready get() = back.size >= 4 && back[0] >= 60f

    /** The moisture [minutes] before the last reading, between the readings around it; null where nothing was measured. */
    fun at(minutes: Float): Float? {
        if (back.isEmpty() || minutes > back[0] + .5f) return null
        val i = back.indexOfLast { it >= minutes }.coerceAtLeast(0)
        val j = (i + 1).coerceAtMost(back.lastIndex)
        val span = back[i] - back[j]
        if (span <= 0f) return value[i]
        if (span > GAP_MINUTES) return null
        return value[i] + (value[j] - value[i]) * ((back[i] - minutes) / span).coerceIn(0f, 1f)
    }

    /** Water went in during the hour before: the soil only gets wetter by itself when it is watered or rained on. */
    fun watered(minutes: Float): Boolean {
        val now = at(minutes) ?: return false
        val before = at((minutes + 60f).coerceAtMost(back.firstOrNull() ?: 0f)) ?: return false
        return now - before >= 8f
    }
}

/** One plain sentence about the soil at an earlier hour. */
internal fun pastSentence(value: Float?, ref: Reference?, watered: Boolean): String = when {
    value == null -> "Tidak ada bacaan saat itu."
    watered -> "Air baru masuk ke tanah."
    ref == null -> "Pot ini masih dikenali."
    value < ref.low -> "Tanah kering saat itu."
    value < ref.low + 10 -> "Tanah mulai kering saat itu."
    value >= ref.wet -> "Tanah masih basah saat itu."
    else -> "Tanah cukup lembap saat itu."
}

/** What happened between that hour and the last reading. */
internal fun sinceThen(then: Float?, now: Float?): String {
    if (then == null || now == null) return "Geser ke jam lain."
    val delta = now.roundToInt() - then.roundToInt()
    return if (abs(delta) < 3) "Sampai sekarang hampir sama." else "Sampai sekarang ${if (delta < 0) "turun" else "naik"} ${abs(delta)}%."
}

/** "Kemarin 14.30" or "09.15", as seen from [end]. */
internal fun hourLabel(at: Instant, end: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    val day: LocalDate = at.atZone(zone).toLocalDate()
    return (if (day == end.atZone(zone).toLocalDate()) "" else "Kemarin ") + hhmm(at)
}

@Stable internal class SoilTime(level: Float) {
    /** Minutes before the last reading; 0 is now. Read it in draw or through [minutes], never per frame in composition. */
    var back by mutableFloatStateOf(0f)
    var held by mutableStateOf(false)
    /** The water in the soil, 0..1: it follows the hour like water does, a little behind the finger. */
    val level = Animatable(level)
    /** The hour in steps of five minutes, for words. */
    val minutes by derivedStateOf { (back / 5f).roundToInt() * 5 }
    val past by derivedStateOf { minutes > 0 }
    private var gliding: Job? = null
    /** Travelling by itself after a tap: numbers change in place instead of rolling, as they do under the finger. */
    var travelling by mutableStateOf(false)
        private set
    val moving get() = held || travelling

    fun hold() { gliding?.cancel(); travelling = false; held = true }
    fun glide(scope: CoroutineScope, to: Float, still: Boolean) {
        gliding?.cancel()
        travelling = !still
        if (still) back = to
        else gliding = scope.launch {
            // Longer trips take longer, so a night passed on the way is a dusk and a dawn, never a flicker.
            val ms = (350 + abs(to - back) / 60f * 45f).toInt().coerceAtMost(1300)
            animate(back, to, animationSpec = tween(ms, easing = FastOutSlowInEasing)) { v, _ -> back = v }
            travelling = false
        }
    }
}

@Composable internal fun rememberSoilTime(unitId: String, day: SoilDay, moisture: Double?): SoilTime {
    val still = LocalReducedMotion.current
    val time = remember(unitId) { SoilTime(((moisture ?: 0.0) / 100).toFloat().coerceIn(0f, 1f)) }
    val now by rememberUpdatedState(moisture?.toFloat())
    LaunchedEffect(time, day, still) {
        // Over a stretch without readings the water stays where it was; the words say that nothing was measured.
        snapshotFlow { if (time.past) day.at(time.back) else now }.collectLatest { value ->
            val target = ((value ?: return@collectLatest) / 100f).coerceIn(0f, 1f)
            if (still) time.level.snapTo(target) else time.level.animateTo(target, Motion.element())
        }
    }
    return time
}

/**
 * The last 24 hours under one marker. The day's moisture is the track itself (nights a shade darker, the line ochre below
 * the pot's dry limit), so the finger can aim for the hour it wants. The marker is a plain white pill at rest and turns to clear
 * glass while it is held. A tap travels there; "Sekarang" travels back.
 */
@Composable internal fun SoilTrack(day: SoilDay, time: SoilTime, ref: Reference?, spoken: String, modifier: Modifier = Modifier) {
    val end = day.end ?: return
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = animateFloatAsState(if (time.held) 1f else 0f, if (still) Motion.fade(Motion.REDUCED_FADE) else Motion.liquid(), label = "Penanda jam")
    val track = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val shape = RoundedCornerShape(16.dp)
    val pill = RoundedCornerShape(50)
    val startMinute = remember(end) { end.atZone(ZoneId.systemDefault()).toLocalTime().toSecondOfDay() / 60 }
    val label = if (time.past) hourLabel(end.minusSeconds(time.minutes * 60L), end) else "Sekarang"
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(72.dp).semantics {
            contentDescription = "Geser jam untuk melihat tanah sebelumnya"
            stateDescription = "$label, $spoken"
            progressBarRangeInfo = ProgressBarRangeInfo(DAY_MINUTES - time.minutes, 0f..DAY_MINUTES, 47)
            setProgress { target ->
                if (!target.isFinite()) false else {
                    time.glide(scope, (DAY_MINUTES - target).coerceIn(0f, DAY_MINUTES), true)
                    true
                }
            }
        }.nagiScrub().pointerInput(time, day, still) {
            val inset = 16.dp.toPx()
            val oldest = day.back.firstOrNull() ?: 0f
            fun minutesAt(x: Float) = ((1f - (x - inset) / (size.width - 2 * inset)) * DAY_MINUTES).coerceIn(0f, oldest)
                .let { if (it < 12f) 0f else it }
            var grip = 0f
            var hour = 0
            horizontalTouch(start = { at ->
                time.hold()
                // Grabbed near the marker it moves from where it is; elsewhere it comes to the finger.
                val x = inset + (1f - time.back / DAY_MINUTES) * (size.width - 2 * inset)
                grip = if (abs(at.x - x) < 32.dp.toPx()) x - at.x else 0f
                hour = (time.back / 60f).toInt()
            }, tap = { at -> haptics.tick(); time.glide(scope, minutesAt(at.x), still) }, end = { time.held = false }) { at, _ ->
                time.back = minutesAt(at.x + grip)
                val next = (time.back / 60f).toInt()
                if (next != hour) {
                    hour = next
                    haptics.tick()
                    UiSounds.play(context, UiSounds.Cue.Step)
                }
            }
        }) {
            Canvas(Modifier.fillMaxWidth().height(64.dp).align(Alignment.Center).clip(shape).background(p.fill).backdropSource(track)
                .drawWithCache {
                    val inset = 16.dp.toPx()
                    val w = size.width - 2 * inset
                    val pad = 8.dp.toPx()
                    fun x(minutes: Float) = inset + (1f - minutes / DAY_MINUTES) * w
                    fun y(value: Float) = size.height - pad - (size.height - 2 * pad) * (value / 100f).coerceIn(0f, 1f)
                    val line = Path()
                    val area = Path()
                    var from = -1
                    fun close(to: Int) { area.lineTo(x(day.back[to]), size.height); area.lineTo(x(day.back[from]), size.height); area.close() }
                    for (i in day.back.indices) {
                        val px = x(day.back[i])
                        val py = y(day.value[i])
                        if (from < 0 || day.back[i - 1] - day.back[i] > GAP_MINUTES) {
                            if (from >= 0) close(i - 1)
                            from = i
                            line.moveTo(px, py); area.moveTo(px, py)
                        } else { line.lineTo(px, py); area.lineTo(px, py) }
                    }
                    if (from >= 0) close(day.back.lastIndex)
                    val stroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    onDrawBehind {
                        // Night by the clock, so the hours read without a row of numbers.
                        for (h in 0..24) {
                            val clock = Math.floorMod(startMinute / 60 - h, 24)
                            if (clock < 6 || clock >= 18) {
                                val right = x((h * 60f - (60 - startMinute % 60)).coerceAtLeast(0f))
                                val left = x((h * 60f + startMinute % 60).coerceAtMost(DAY_MINUTES))
                                if (right > left) drawRect(p.ink, Offset(left, 0f), Size(right - left, size.height), alpha = .06f)
                            }
                        }
                        val limit = ref?.let { y(it.low.toFloat()) } ?: size.height
                        clipRect(bottom = limit) { drawPath(area, p.water, alpha = .16f); drawPath(line, p.water, style = stroke) }
                        clipRect(top = limit) { drawPath(area, p.water, alpha = .16f); drawPath(line, p.dryInk, style = stroke) }
                    }
                }) {}
            Box(Modifier.layout { measurable, constraints ->
                val g = glass.value
                val inset = 16.dp.toPx()
                val w = ((12f + 32f * g).dp.toPx()).roundToInt()
                val h = ((60f + 12f * g).dp.toPx()).roundToInt()
                val x = inset + (1f - time.back / DAY_MINUTES) * (constraints.maxWidth - 2 * inset)
                val placeable = measurable.measure(Constraints.fixed(w.coerceAtLeast(1), h.coerceAtLeast(1)))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place((x - w / 2f).roundToInt(), ((constraints.maxHeight - h) / 2f).roundToInt())
                }
            }.then(if (track != null) Modifier.knobGlass(track, p) { glass.value.coerceIn(0f, 1f) }
                else Modifier.shadow(2.dp, pill).background(Color.White, pill)))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(hourLabel(end.minusSeconds(DAY_MINUTES.toLong() * 60), end), Modifier.weight(1f), style = T.footnote, color = p.secondary)
            Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                .clickable(time.past, role = Role.Button, onClickLabel = "Kembali ke sekarang") {
                    haptics.tick(); time.glide(scope, 0f, still)
                }.padding(horizontal = 8.dp), contentAlignment = Alignment.CenterEnd) {
                Text("Sekarang", style = T.footnote, color = if (time.past) p.tint else p.secondary)
            }
        }
    }
}
