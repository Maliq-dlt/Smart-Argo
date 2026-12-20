package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.PI
import kotlin.math.sin

/** An illustration behind the pot, never a predicted reading. An impact displaces water only briefly. */
internal fun poolLevel(percent: Double?, impact: Float): Float? {
    if (percent == null || !percent.isFinite() || percent !in 0.0..100.0) return null
    val rise = displacement(impact)
    return (percent.toFloat() / 100f + rise).coerceIn(0f, 1f)
}

private fun displacement(impact: Float) = if (impact <= 0f || impact >= 1f) 0f else sin(PI * impact).toFloat() * .09f

/**
 * Living moisture pool behind the focus pot (Gentler Streak soft diffused breathing × BurnBar smooth liquid rise).
 * Zero bounce (Motion.screen ζ = 1), draw-phase only, pauses idle breathing automatically off-screen and in reduced motion.
 */
@Composable internal fun Modifier.moisturePool(percent: Double?, watering: Boolean): Modifier {
    val still = LocalReducedMotion.current
    val water = palette.water
    val base = poolLevel(percent, 0f) ?: return this
    val level = remember { Animatable(base) }
    val drop = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(watering) }
    var resumed by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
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
    // Slow, calm 5.2 s liquid breath — read only in draw phase, stopped when paused or reduced motion.
    val breath = if (!still && resumed) {
        rememberInfiniteTransition(label = "Napas air").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing), RepeatMode.Reverse),
            label = "Fase air",
        )
    } else null

    return drawWithCache {
        val rim = Path().apply { addOval(Rect(0f, 0f, size.width, size.height)) }
        val backWave = Path()
        val frontWave = Path()
        val backFill = Brush.verticalGradient(listOf(water.copy(alpha = .06f), water.copy(alpha = .16f)))
        val frontFill = Brush.verticalGradient(listOf(water.copy(alpha = .12f), water.copy(alpha = .28f)))
        val sheen = Brush.verticalGradient(listOf(Color.White.copy(alpha = .24f), Color.Transparent))
        val stroke = Stroke(1.1.dp.toPx())
        val w = size.width
        val h = size.height
        val glowCenter = Offset(w * .5f, h * .64f)
        val glowRadius = w * .56f
        val baseGlow = Brush.radialGradient(
            listOf(water.copy(alpha = .16f), water.copy(alpha = .05f), Color.Transparent),
            center = glowCenter,
            radius = glowRadius,
        )
        onDrawBehind {
            val t = drop.value
            val hit = ((t - .32f) / .68f).coerceIn(0f, 1f)
            val b = breath?.value ?: .5f
            val gentleBreath = (b - .5f) * 1.4.dp.toPx()
            val y = (h * (1f - (level.value + displacement(hit)).coerceAtMost(1f)) + gentleBreath).coerceIn(0f, h)
            val amp = minOf(3.dp.toPx(), y, h - y) * (1f + sin(hit * PI).toFloat())
            val drift = (b - .5f) * 2.2.dp.toPx()

            clipPath(rim) {
                // Soft diffused underwater luminance (Gentler Streak breathing cue).
                drawCircle(baseGlow, radius = glowRadius * (.94f + .08f * b), center = glowCenter, alpha = .72f + .28f * b)

                // Back depth wave (phase-shifted for calm 2-layer water volume).
                val backY = (y - 1.5.dp.toPx()).coerceAtLeast(0f)
                backWave.reset()
                backWave.moveTo(0f, backY)
                backWave.cubicTo(w * .34f, backY - amp * 1.4f - drift, w * .68f, backY + amp * 1.4f + drift, w, backY)
                backWave.lineTo(w, h)
                backWave.lineTo(0f, h)
                backWave.close()
                drawPath(backWave, backFill)

                // Front wave + crisp meniscus rim (BurnBar liquid fill).
                frontWave.reset()
                frontWave.moveTo(0f, y)
                frontWave.cubicTo(w * .3f, y + amp * 2f + drift, w * .7f, y - amp * 2f - drift, w, y)
                drawPath(frontWave, water.copy(alpha = .58f), style = stroke)
                frontWave.lineTo(w, h)
                frontWave.lineTo(0f, h)
                frontWave.close()
                drawPath(frontWave, frontFill)
                drawPath(frontWave, sheen, alpha = .32f + .16f * b)

                if (t < .32f) {
                    val f = t / .32f
                    drawCircle(water, 4.dp.toPx(), Offset(w * .25f, y * f * f), alpha = (f * 4).coerceAtMost(1f))
                } else if (hit < 1f) {
                    val r = w * (.04f + .32f * hit)
                    drawOval(
                        water,
                        Offset(w * .25f - r, y - r * .24f),
                        Size(r * 2f, r * .48f),
                        alpha = 1f - hit,
                        style = stroke,
                    )
                }
            }
        }
    }
}
