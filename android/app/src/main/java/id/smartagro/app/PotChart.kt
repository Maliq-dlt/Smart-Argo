package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val dayHour = DateTimeFormatter.ofPattern("EEE HH.mm", Locale.forLanguageTag("id-ID"))

/**
 * Detail's chart (Apple Health pattern): the moisture as thin bars over 24 hours or 7 days, on the pot's band, under the
 * latest value. A finger on the bars reads any one of them in that place (with a tick per bar); lifting it goes back to
 * the latest. The bars grow once from the left on first show (600 ms), then follow the data. The title opens the full
 * line chart with the other sensors' range control.
 */
@Composable internal fun MoistureCard(state: AppState, model: AgroViewModel, ref: Reference?, onOpen: () -> Unit,
                                      modifier: Modifier = Modifier) {
    val p = palette
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val window = chartWindow(state)
    val week = state.historyRange == HistoryRange.Week
    val bars = remember(state.history, window, week) { window?.let { barsOver(state.history, Sensor.Moisture, it, if (week) 28 else 24) }.orEmpty() }
    val latest = bars.indexOfLast { it != null }
    var picked by remember(bars) { mutableIntStateOf(latest) }
    var dragging by remember(bars) { mutableStateOf(false) }
    val grow = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(bars.isNotEmpty()) { if (bars.isNotEmpty()) grow.animateTo(1f, tween(600, easing = Motion.Emphasized)) }
    fun label(bar: Bar) = if (week) dayHour.format(bar.at.atZone(ZoneId.systemDefault())) else hhmm(bar.at)
    fun pick(x: Float, width: Float) {
        if (bars.isEmpty()) return
        val index = (x / width * bars.size).toInt().coerceIn(bars.indices)
        // An empty slice reads as the nearest bar before it, so the readout never goes blank under the finger.
        val found = (index downTo 0).firstOrNull { bars[it] != null } ?: (index..bars.lastIndex).first { bars[it] != null }
        if (found != picked) { haptics.tick(); picked = found }
    }
    val rest = { picked = latest }

    Column(modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.cell)
        .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = "Buka grafik", onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            Text("Kelembapan", Modifier.weight(1f), style = T.headline, color = p.ink)
            Icon(icon(PhosphorPaths.CaretRightBold), null, Modifier.size(14.dp), tint = p.tertiary)
        }
        Segmented(HistoryRange.entries.map { it.label }, state.historyRange.ordinal, { model.selectHistoryRange(HistoryRange.entries[it]) })
        val bar = bars.getOrNull(picked)
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.Bottom) {
            Text(bar?.let { "${it.value.roundToInt()}%" } ?: "—", style = T.title1, color = p.ink)
            Spacer(Modifier.weight(1f))
            bar?.let { Text(if (picked == latest && !dragging) "Terakhir ${label(it)}" else label(it), style = T.subhead, color = p.secondary,
                modifier = Modifier.padding(bottom = 4.dp)) }
        }
        if (bars.isEmpty()) Text(chartEmptyText(state, Sensor.Moisture), Modifier.padding(top = 8.dp), style = T.subhead, color = p.secondary)
        else {
            val band = bandOf(Sensor.Moisture, ref)
            Canvas(Modifier.padding(top = 10.dp).fillMaxWidth().height(96.dp)
                .pointerInput(bars) {
                    detectTapGestures(onPress = {
                        pick(it.x, size.width.toFloat())
                        val released = tryAwaitRelease()
                        if (released || !dragging) rest()
                    })
                }
                .pointerInput(bars) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true; pick(it.x, size.width.toFloat()) },
                        onDragEnd = { dragging = false; rest() },
                        onDragCancel = { dragging = false; rest() },
                    ) { change, _ -> change.consume(); pick(change.position.x, size.width.toFloat()) }
                }
                .semantics {
                    contentDescription = "Telusuri kelembapan"
                    stateDescription = bar?.let { "${it.value.roundToInt()}%, ${label(it)}" }.orEmpty()
                    progressBarRangeInfo = ProgressBarRangeInfo(picked.toFloat(), 0f..bars.lastIndex.toFloat(), (bars.size - 2).coerceAtLeast(0))
                    setProgress { target -> picked = target.roundToInt().coerceIn(bars.indices); true }
                }) {
                fun y(v: Double) = size.height * (1f - (v / 100.0).toFloat().coerceIn(0f, 1f))
                band?.let { drawRect(p.band, Offset(0f, y(it.endInclusive)), Size(size.width, y(it.start) - y(it.endInclusive))) }
                val slot = size.width / bars.size
                val w = (slot * .5f).coerceIn(2.dp.toPx(), 8.dp.toPx())
                bars.forEachIndexed { i, b ->
                    val x = i * slot + (slot - w) / 2
                    if (b == null) drawCircle(p.separator, 1.5.dp.toPx(), Offset(x + w / 2, size.height - 1.5.dp.toPx()))
                    else {
                        val f = ((grow.value * (bars.size + 6) - i) / 6f).coerceIn(0f, 1f)
                        val h = (size.height - y(b.value)).coerceAtLeast(w) * f
                        drawRoundRect(if (i == picked) p.tint else p.tint.copy(alpha = .42f), Offset(x, size.height - h), Size(w, h), CornerRadius(w / 2))
                    }
                }
            }
            val first = bars.firstNotNullOf { it }
            val last = bars.last { it != null }!!
            AxisLabels(listOf(0f to label(first), 1f to if (!state.demo && !week) "Sekarang" else label(last)), Modifier.padding(top = 6.dp))
        }
    }
}
