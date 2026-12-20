package id.smartagro.app

import androidx.compose.animation.core.animate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.*

internal class PotView(state: AppState, unit: PlantUnit) {
    val cycle = state.garden?.plants?.firstOrNull { it.unitId == unit.id && it.endedOn == null }
    val species = cycle?.let { SpeciesCatalog.byCode(it.species) } ?: SpeciesCatalog.ofCrop(unit.crop)
    val ref = liveReferenceFor(species, state.carePlants.firstOrNull { it.unitId == unit.id }, state.demo)
    val today = (cycle?.let { ChronoUnit.DAYS.between(it.plantedOn, LocalDate.now()).toInt().coerceAtLeast(0) }
        ?: practiceDay(unit.id).takeIf { state.demo })?.coerceAtMost(species.maxDay)
    val weather = state.weather.takeIf { state.weatherSiteId == state.weatherSite?.id }
    val condition = weather?.condition ?: practiceWeather(unit.id).takeIf { state.demo }
    val outdoor = state.demo || state.weatherSite?.placement?.let { it != "indoor" } == true
    val sky = skyFor(weather?.at?.substring(11, 13)?.toIntOrNull() ?: java.time.LocalTime.now().hour, condition, outdoor)
    fun render(day: Int? = today) = renderFor(species.speciesId, day.takeIf { today != null })
}

internal fun potTarget(index: Int, count: Int, f: Float, speed: Float): Int {
    val direction = when {
        abs(f) > .35f || f * speed > 0 && abs(speed) > 600f -> f.sign.toInt()
        else -> 0
    }
    return (index - direction).coerceIn(0, count - 1)
}

internal fun potResistance(dp: Float) = 36f * (dp / (36f + abs(dp)))
internal fun dotWidth(index: Int, position: Float) = 6f + 10f * (1f - abs(index - position)).coerceIn(0f, 1f)

// Track cumulative travel even when a clickable ancestor is waiting for a tap.
internal suspend fun PointerInputScope.horizontalTouch(
    start: (Offset) -> Unit = {}, tap: ((Offset) -> Unit)? = null,
    end: (Float) -> Unit, move: (Offset, Offset) -> Unit
) {
    val tracker = VelocityTracker()
    awaitEachGesture {
        val down = awaitFirstDown(false)
        tracker.resetTracking()
        tracker.addPosition(down.uptimeMillis, down.position)
        var claimed = false
        var speed = 0f
        try {
            while (true) {
                val change = awaitPointerEvent().changes.singleOrNull() ?: break
                if (change.isConsumed || change.id != down.id) break
                val delta = change.position - down.position
                tracker.addPosition(change.uptimeMillis, change.position)
                if (!change.pressed) {
                    if (claimed) speed = tracker.calculateVelocity().x else tap?.invoke(change.position)
                    if (claimed || tap != null) change.consume()
                    break
                }
                if (!claimed) {
                    if (delta.getDistance() <= viewConfiguration.touchSlop) continue
                    if (abs(delta.x) <= abs(delta.y)) break
                    start(down.position)
                    claimed = true
                }
                change.consume()
                move(change.position, delta)
            }
        } finally {
            if (claimed) end(speed)
        }
    }
}

internal class PotPager(val index: Int, val count: Int, val still: Boolean, private val scope: CoroutineScope,
    private val tick: () -> Unit, private val select: suspend (Int) -> Unit) {
    var f by mutableFloatStateOf(0f)
    private var settling: Job? = null
    private var ticked = false
    fun cancel() { settling?.cancel() }
    private fun tickOnce() {
        if (!ticked) tick()
        ticked = true
    }
    private fun settle(target: Int, velocity: Float): Boolean {
        settling?.cancel()
        if (target != index) tickOnce()
        val to = (index - target).toFloat()
        settling = scope.launch {
            val limit = (to - f) * 16f
            val speed = if (to == 0f) velocity.coerceIn(minOf(limit, 0f), maxOf(limit, 0f)) else velocity
            animate(f, to, speed, if (still) Motion.fade(Motion.REDUCED_FADE) else Motion.screen()) { value, _ ->
                f = value.coerceIn(-1f, 1f)
            }
            if (target != index) select(target)
            ticked = false
        }
        return true
    }

    fun input(sway: Sway) = Modifier.semantics {
        stateDescription = "Pot ${index + 1} dari $count"
        customActions = buildList {
            if (index < count - 1) add(CustomAccessibilityAction("Pot berikutnya") { settle(index + 1, 0f) })
            if (index > 0) add(CustomAccessibilityAction("Pot sebelumnya") { settle(index - 1, 0f) })
        }
    }.pointerInput(this, sway) {
        var origin = 0f
        horizontalTouch(start = {
            settling?.cancel()
            val edge = index == 0 && f > 0 || index == count - 1 && f < 0
            origin = if (edge) f * 36f / (36f - abs(f) * size.width / density).coerceAtLeast(.01f) else f
            ticked = false
        }, tap = { if (!still) sway.nudge((it.x / size.width - .5f) * .1f) }, end = { speed ->
            settle(potTarget(index, count, f, speed / density), speed / size.width)
        }) { _, delta ->
            val raw = origin + delta.x / size.width
            val edge = index == 0 && raw > 0 || index == count - 1 && raw < 0
            f = if (edge) potResistance(raw * size.width / density) * density / size.width else raw.coerceIn(-1f, 1f)
            if (!edge && abs(f) > .35f) tickOnce()
            if (!still) sway.nudge(-f * (1f - abs(f)))
        }
    }
}

@Composable internal fun PotPosition(pager: PotPager) {
    if (pager.count > 7) {
        val current by remember(pager) { derivedStateOf { (pager.index - pager.f).roundToInt() + 1 } }
        Text("$current dari ${pager.count}", Modifier.background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .3f), androidx.compose.foundation.shape.CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp), style = T.subhead, color = Sky.Moss.light)
    } else Canvas(Modifier.size((pager.count * 12 + 4).dp, 6.dp)) {
        var x = 0f
        val at = (pager.index - if (pager.still) pager.f.roundToInt().toFloat() else pager.f).coerceIn(0f, pager.count - 1f)
        for (i in 0 until pager.count) {
            val w = dotWidth(i, at)
            drawRoundRect(Sky.Moss.light, Offset(x, 0f), Size(w * density, size.height), CornerRadius(size.height / 2),
                alpha = .4f + .05f * (w - 6f))
            x += (w + 6f) * density
        }
    }
}
