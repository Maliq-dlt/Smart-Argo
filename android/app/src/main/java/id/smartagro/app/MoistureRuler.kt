package id.smartagro.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal fun rulerFraction(value: Double) = tapeFraction(value, MoistureScale)

internal fun rulerZones(ref: Reference?): List<ClosedFloatingPointRange<Float>> {
    if (ref == null) return emptyList()
    val low = rulerFraction(ref.low)
    val wet = rulerFraction(ref.wet).coerceAtLeast(low)
    return listOf(0f..low, low..wet, wet..1f)
}

@Composable
internal fun MoistureRuler(value: Double?, ref: Reference?, modifier: Modifier = Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val reading = value?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0)
    val zones = remember(ref) { rulerZones(ref) }
    val center = zones.getOrNull(1)?.let { (it.start + it.endInclusive) / 2 } ?: .5f
    val description = when {
        reading == null -> "Menunggu bacaan"
        ref == null -> "Kelembapan ${reading.roundToInt()} persen, sedang dipelajari"
        else -> "Kelembapan ${reading.roundToInt()} persen, rentang baik ${ref.low.roundToInt()} sampai ${ref.wet.roundToInt()} persen"
    }
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        Box(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 4.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                zones.forEachIndexed { i, zone ->
                    val color = when (i) {
                        0 -> p.dryInk.copy(alpha = .14f)
                        1 -> p.soft
                        else -> p.tint.copy(alpha = .10f)
                    }
                    drawRect(color, Offset(size.width * zone.start, 10.dp.toPx()),
                        Size(size.width * (zone.endInclusive - zone.start), 28.dp.toPx()))
                }
                for (i in 0..100 step 2) {
                    val x = size.width * i / 100f
                    val major = i % 10 == 0
                    drawLine(p.separator, Offset(x, (if (major) 14 else 24).dp.toPx()),
                        Offset(x, 38.dp.toPx()), (if (major) 1.5.dp else 1.dp).toPx())
                }
            }
            val target = reading?.let(::rulerFraction)
            Crossfade(if (still) target else target?.let { center },
                animationSpec = Motion.fade(Motion.REDUCED_FADE), label = "Penanda kelembapan") { marker ->
                if (marker != null) {
                    var destination by remember { mutableFloatStateOf(center) }
                    LaunchedEffect(target) { if (target != null) destination = target }
                    val position by animateFloatAsState(destination, Motion.screen(),
                        visibilityThreshold = .001f, label = "Kelembapan")
                    Canvas(Modifier.fillMaxSize()) {
                        val x = size.width * if (still) marker else position
                        val head = Offset(x, 5.dp.toPx())
                        drawLine(p.ink, head, Offset(x, 40.dp.toPx()), 2.5.dp.toPx(), StrokeCap.Round)
                        drawCircle(p.ink, 4.dp.toPx(), head)
                    }
                }
            }
        }
        if (reading == null) Text(description, Modifier.fillMaxWidth(), style = T.caption, color = p.secondary, textAlign = TextAlign.Center)
        else Layout({
            Text("Kering", style = T.caption, color = p.secondary)
            Text(if (ref == null) "Sedang dipelajari" else "Pas", style = T.caption, color = p.secondary, textAlign = TextAlign.Center)
            Text("Basah", style = T.caption, color = p.secondary, textAlign = TextAlign.End)
        }, Modifier.fillMaxWidth()) { children, constraints ->
            val w = constraints.maxWidth
            val side = constraints.copy(minWidth = 0, maxWidth = w / 3)
            val left = children.first().measure(side)
            val right = children.last().measure(side)
            val middle = children[1].measure(side.copy(maxWidth = w - left.width - right.width))
            val x = (center * w - middle.width / 2f).roundToInt().coerceIn(left.width, w - right.width - middle.width)
            layout(w, maxOf(left.height, middle.height, right.height)) {
                left.place(0, 0)
                middle.place(x, 0)
                right.place(w - right.width, 0)
            }
        }
    }
}
