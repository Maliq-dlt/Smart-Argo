package id.smartagro.app

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke

internal data class AdviceStep(val text: String, val done: Boolean, val delayMs: Long)

internal fun adviceSteps(reading: Boolean, weather: Boolean) = buildList {
    add(AdviceStep("Membaca bacaan terbaru", reading, 0))
    if (weather) add(AdviceStep("Melihat cuaca", true, 240))
    add(AdviceStep("Menyusun saran", false, if (weather) 480 else 240))
}

@Composable internal fun AdviceProgress(busy: Boolean, asking: Boolean, reading: Boolean, weather: Boolean,
    result: String?, content: @Composable () -> Unit) {
    val p = palette
    val still = LocalReducedMotion.current
    var steps by remember { mutableStateOf(asking) }
    val progress = remember { Animatable(if (busy) 1f else 0f) }
    var showing by remember { mutableStateOf(busy) }
    LaunchedEffect(busy, asking, still) {
        if (busy) {
            steps = asking
            showing = true
            progress.snapTo(1f)
        } else if (showing) {
            progress.animateTo(0f, Motion.fade(if (still) Motion.REDUCED_FADE else 150))
            showing = false
        }
    }
    val writing = if (busy) asking else steps
    Box(if (still) Modifier else Modifier.animateContentSize(Motion.element())) {
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = if (busy) 0f else 1f - progress.value }
            .then(if (busy) Modifier.height(0.dp).clearAndSetSemantics { } else Modifier)) { content() }
        if (busy || showing) Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).graphicsLayer {
            alpha = if (busy) 1f else progress.value
            if (!still && !busy) scaleY = .85f + .15f * progress.value
        }.clearAndSetSemantics { }) {
            if (writing) ThinkingSteps(reading, weather)
            else Text("Memuat saran tersimpan…", style = T.body, color = p.secondary)
        }
        Box(Modifier.matchParentSize().semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = if (busy) {
                if (asking) "Menyusun saran" else "Memuat saran tersimpan…"
            } else result.orEmpty()
        })
    }
}

@Composable private fun ThinkingSteps(reading: Boolean, weather: Boolean) {
    val still = LocalReducedMotion.current
    val p = palette
    var look by remember { mutableFloatStateOf(0f) }
    val breath = remember { Animatable(1f) }
    LaunchedEffect(still) {
        if (still) { look = 0f; breath.snapTo(1f) }
        else {
            launch { breath.animateTo(.4f, infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse)) }
            // Ritsu already eases each gaze target over 220 ms.
            while (true) for (i in 0 until 20) {
                look = .4f * kotlin.math.sin(i * Math.PI / 10).toFloat()
                delay(200)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Ritsu(Modifier.size(32.dp), face = Face.Focus, look = look)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (step in remember(reading, weather) { adviceSteps(reading, weather) }) key(step.text) {
                var visible by remember { mutableStateOf(step.delayMs == 0L) }
                LaunchedEffect(step.delayMs, still) { if (!still) delay(step.delayMs); visible = true }
                Row(Modifier.graphicsLayer { alpha = if (visible || still) 1f else 0f },
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                        if (step.done && (visible || still)) DrawnCheck(p.tint)
                        else if (step.text == "Menyusun saran") Spacer(Modifier.size(6.dp).graphicsLayer {
                            alpha = breath.value
                        }.background(p.tint, CircleShape))
                    }
                    Text(step.text, style = T.subhead, color = p.ink)
                }
            }
        }
    }
}

internal val Swell = CubicBezierEasing(.45f, 0f, .2f, 1f)

/**
 * A label that comes in letter by letter, 250 ms each and 10 ms apart, as Liquid Glass UI's sweep writes "Deployed" (its
 * 10 px blur is left out: no blur on words being read). Whole when [play] is false.
 */
@Composable internal fun lettersIn(text: String, color: Color, play: Boolean): AnnotatedString {
    val span = 250f + 10f * text.length
    val shown = remember(text) { Animatable(if (play) 0f else span) }
    LaunchedEffect(text) { if (shown.value < span) shown.animateTo(span, tween(span.toInt(), easing = LinearEasing)) }
    return buildAnnotatedString {
        text.forEachIndexed { i, letter ->
            val a = ((shown.value - 10f * i) / 250f).coerceIn(0f, 1f)
            withStyle(SpanStyle(color = color.copy(alpha = color.alpha * a * a * (3 - 2 * a)))) { append(letter) }
        }
    }
}

/** The check draws itself once (320 ms) to show the note was taken; it does not repeat. */
@Composable internal fun DrawnCheck(color: Color, play: Boolean = true) {
    val still = LocalReducedMotion.current || !play
    val draw = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(still) { if (still) draw.snapTo(1f) else draw.animateTo(1f, tween(320, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))) }
    Spacer(Modifier.size(22.dp).drawWithCache {
        val s = size.width / 24f
        val full = Path().apply { moveTo(5f * s, 12.5f * s); lineTo(9.5f * s, 17f * s); lineTo(19f * s, 7.5f * s) }
        val measure = PathMeasure().apply { setPath(full, false) }
        val part = Path()
        val stroke = Stroke(2.6f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        onDrawBehind {
            part.reset()
            measure.getSegment(0f, measure.length * draw.value, part, true)
            drawPath(part, color, style = stroke)
        }
    })
}
