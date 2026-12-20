package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

internal fun firstLinkKey(id: String, demo: Boolean, ready: Set<Sensor>, seen: (String) -> Boolean): String? =
    "first-link-$id".takeIf { !demo && ready.containsAll(Sensor.entries) && !seen(it) }

internal class FirstLink {
    val swell = Animatable(1f)
    val ring = Animatable(1f)
    val ringAlpha = Animatable(1f)
    val fade = Animatable(1f)
    var center by mutableStateOf(Offset.Zero)
    var visible by mutableStateOf<String?>(null)
    var device by mutableStateOf<String?>(null)
    private var shown = 0
    var request by mutableIntStateOf(0)
    var anchor: LayoutCoordinates? = null
    var refresh = false

    fun play(id: String) {
        device = id
        visible = null
        request++
    }

    fun group(active: Boolean) = if (!active) Modifier else Modifier.graphicsLayer {
        scaleX = swell.value
        scaleY = scaleX
    }

    @Composable fun row(id: String) {
        if (visible != id) return
        val p = palette
        val animate = remember(request) { request != shown }
        SideEffect { shown = request }
        Row(Modifier.graphicsLayer { alpha = fade.value }.fillMaxWidth().padding(16.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DrawnCheck(p.tint, play = animate)
            Text(lettersIn("Alat tersambung", p.ink, play = animate && !LocalReducedMotion.current), style = T.headline)
        }
    }

    @Composable fun overlay(): Modifier {
        val p = palette
        val still = LocalReducedMotion.current
        val context = LocalContext.current
        val haptics = rememberHaptics()
        val reduced by rememberUpdatedState(still)
        LaunchedEffect(request) {
            val id = device ?: return@LaunchedEffect
            ring.snapTo(1f)
            swell.snapTo(1f)
            if (!reduced) {
                launch {
                    swell.animateTo(1.02f, tween(260, easing = Swell))
                    swell.animateTo(1f, tween(340, easing = Swell))
                }
                delay(260)
            }
            fade.snapTo(if (reduced) 0f else 1f)
            visible = id
            UiSounds.play(context, UiSounds.Cue.Linked)
            haptics.success()
            if (reduced) fade.animateTo(1f, Motion.fade(Motion.REDUCED_FADE))
            else {
                delay(410)
                val cell = anchor?.takeIf { it.isAttached } ?: return@LaunchedEffect
                center = cell.positionInRoot() + Offset(cell.size.width / 2f, cell.size.height / 2f)
                ringAlpha.snapTo(1f)
                launch { delay(960); ringAlpha.animateTo(0f, Motion.fade(640)) }
                ring.snapTo(0f)
                ring.animateTo(1f, tween(1600, easing = CubicBezierEasing(.22f, 1f, .36f, 1f)))
            }
        }
        return Modifier.drawWithCache {
            val edge = Stroke(1.5.dp.toPx())
            val band = Array(7) { Stroke((14 - it * 2).dp.toPx()) }
            val radius = hypot(maxOf(center.x, size.width - center.x), maxOf(center.y, size.height - center.y)) + 14.dp.toPx()
            onDrawWithContent {
                drawContent()
                val t = ring.value
                if (!still && t > 0 && t < 1) {
                    val alpha = ringAlpha.value
                    for (stroke in band) drawCircle(p.tint, radius * t, center, alpha * .021f, style = stroke)
                    drawCircle(p.tint, radius * t, center, alpha, style = edge)
                }
            }
        }
    }
}
