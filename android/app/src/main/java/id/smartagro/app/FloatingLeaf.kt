package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onVisibilityChanged
import kotlin.math.sqrt

@Composable internal fun Modifier.floatingLeaf(percent: Double?, watering: Boolean): Modifier {
    val base = poolLevel(percent, 0f) ?: return this
    val p = palette
    val still = LocalReducedMotion.current
    var visible by remember { mutableStateOf(false) }
    val drift = rememberTilt(visible, damped = true)
    val level = remember { Animatable(base) }
    var previous by remember { mutableStateOf(watering) }
    var riseBy by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(base, still) {
        if (still) level.snapTo(base) else level.animateTo(base, Motion.screen())
    }
    LaunchedEffect(watering, still) {
        val rise = watering && !previous && !still
        previous = watering
        riseBy = 0f
        if (rise) {
            // Match the pool's 1160 ms drop clock, which hits the water at 32%.
            val start = withFrameNanos { it }
            do {
                val t = (withFrameNanos { it } - start) / 1_160_000_000f
                riseBy = requireNotNull(poolLevel(0.0, ((t - .32f) / .68f).coerceIn(0f, 1f)))
            } while (t < 1f)
        }
    }
    return onVisibilityChanged(minFractionVisible = 0f) { visible = it }.drawWithCache {
        val r = 7.dp.toPx()
        val leaf = Path().apply {
            moveTo(-r, 0f)
            cubicTo(-r * .42f, -r * .72f, r * .48f, -r * .55f, r, 0f)
            cubicTo(r * .28f, r * .56f, -r * .34f, r * .62f, -r, 0f)
            close()
        }
        onDrawBehind {
            val height = (level.value + riseBy).coerceAtMost(1f)
            val y = (size.height * (1f - height)).coerceIn(r * .5f, size.height - r * .5f)
            val dy = 2f * y / size.height - 1f
            // It rests beside the pot, on the open water; behind the stem nobody would see it.
            val shore = center.x * sqrt(1f - dy * dy)
            val room = (shore * .3f - r).coerceIn(0f, 18.dp.toPx())
            val lean = drift.floatValue.coerceIn(-1f, 1f)
            translate(center.x - shore * .7f + lean * room, y) {
                rotate(lean * 10f - 5f, Offset.Zero) {
                    drawPath(leaf, p.tint)
                    drawLine(p.soft, Offset(-r * .8f, 0f), Offset(r * .74f, 0f), .75.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}
