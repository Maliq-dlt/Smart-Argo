package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** An illustration behind the pot, never a predicted reading. An impact displaces water only briefly. */
internal fun poolLevel(percent: Double?, impact: Float): Float? {
    if (percent == null || !percent.isFinite() || percent !in 0.0..100.0) return null
    val rise = displacement(impact)
    return (percent.toFloat() / 100f + rise).coerceIn(0f, 1f)
}

private fun displacement(impact: Float) = if (impact <= 0f || impact >= 1f) 0f else sin(PI * impact).toFloat() * .09f

@Composable internal fun Modifier.moisturePool(percent: Double?, watering: Boolean): Modifier {
    val still = LocalReducedMotion.current
    val water = palette.water
    val base = poolLevel(percent, 0f) ?: return this
    val level = remember { Animatable(base) }
    val drop = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(watering) }
    LaunchedEffect(base, still) {
        if (still) level.snapTo(base) else level.animateTo(base, Motion.screen())
    }
    LaunchedEffect(watering, still) {
        val play = watering && !previous && !still
        previous = watering
        if (play) {
            drop.snapTo(0f)
            drop.animateTo(1f, tween(1160, easing = LinearEasing))
        } else drop.snapTo(1f)
    }
    return drawWithCache {
        val rim = Path().apply { addOval(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height)) }
        val wave = Path()
        val fill = Brush.verticalGradient(listOf(water.copy(alpha = .09f), water.copy(alpha = .27f)))
        val stroke = Stroke(1.dp.toPx())
        val w = size.width
        val h = size.height
        onDrawBehind {
            val t = drop.value
            val hit = ((t - .32f) / .68f).coerceIn(0f, 1f)
            val y = h * (1f - (level.value + displacement(hit)).coerceAtMost(1f))
            val a = minOf(3.dp.toPx(), y, h - y) * (1f + sin(hit * PI).toFloat())
            wave.reset()
            wave.moveTo(0f, y)
            wave.cubicTo(w * .3f, y + a * 2, w * .7f, y - a * 2, w, y)
            clipPath(rim) {
                drawPath(wave, water.copy(alpha = .6f), style = stroke)
                wave.lineTo(w, h)
                wave.lineTo(0f, h)
                wave.close()
                drawPath(wave, fill)
                if (t < .32f) {
                    val f = t / .32f
                    drawCircle(water, 4.dp.toPx(), Offset(w * .25f, y * f * f), alpha = (f * 4).coerceAtMost(1f))
                } else if (hit < 1f) {
                    val r = w * (.04f + .32f * hit)
                    drawOval(water, Offset(w * .25f - r, y - r * .24f), Size(r * 2f, r * .48f),
                        alpha = 1f - hit, style = stroke)
                }
            }
        }
    }
}
