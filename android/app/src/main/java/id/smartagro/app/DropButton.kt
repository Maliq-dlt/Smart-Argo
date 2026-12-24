package id.smartagro.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.Backdrop
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** What the drop beside the label carries. */
internal enum class DropMark { Water, Pouring, Done, Undo }

/**
 * A button whose mark floats beside it as a drop of its own ([apart] 1). Pressed, the drop is drawn back over a bridge of
 * liquid and melts into the body ([apart] 0), where the mark then sits beside the label. Mechanism after the Action Button of
 * Liquid Glass UI. [solid] 0..1 is paint over the clear glass, [lit] 0..1 the light that opens from its middle.
 */
@Composable internal fun DropButton(label: String, mark: DropMark, style: TextStyle, color: Color, apart: () -> Float, solid: () -> Float, lit: () -> Float,
                                    fill: () -> Float, backdrop: Backdrop?, height: Dp, still: Boolean, modifier: Modifier = Modifier) {
    val p = palette
    val gap = height * .19f
    val pad = height * .38f
    val glass = backdrop != null && solid() < 1f
    val path = remember { Path() }
    Layout(modifier = modifier, content = {
        Box(if (glass) Modifier.liquidCapsule(backdrop!!, p, shadow = 10.dp) else Modifier)
        Box(if (glass && apart() > .02f) Modifier.liquidCapsule(backdrop!!, p, shadow = 10.dp) else Modifier)
        Canvas(Modifier) {
            val a = apart()
            meltedPath(path, size, a * (gap.toPx() + size.height))
            drawPath(path, if (backdrop != null) p.tint.copy(alpha = solid()) else lerp(p.cell.copy(alpha = .62f), p.tint, solid()))
            val k = lit()
            if (k > 0f) {
                // Full light in the middle at once, reaching the rim a moment later.
                val core = (k * 2.6f).coerceAtMost(1f)
                val rim = ((k - .3f) / .7f).coerceIn(0f, 1f)
                drawPath(path, Brush.radialGradient(0f to lerp(WaterLight, Color.White, .6f).copy(alpha = core), .55f to WaterLight.copy(alpha = core), 1f to WaterLight.copy(alpha = rim),
                    center = center, radius = size.width * (.3f + .5f * k)))
            }
        }
        LetterText(label, style, color, still)
        Crossfade(mark, animationSpec = tween(if (still) 0 else 150), label = "Tanda tombol") { m ->
            Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                when (m) {
                    DropMark.Water -> Icon(icon(PhosphorPaths.DropFill), null, Modifier.size(20.dp), tint = color)
                    DropMark.Pouring -> Canvas(Modifier.size(18.dp)) {
                        val line = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(color.copy(alpha = .25f), 0f, 360f, false, style = line)
                        drawArc(color, -90f, 360f * fill().coerceIn(.04f, 1f), false, style = line)
                    }
                    DropMark.Done -> DrawnCheck(color)
                    DropMark.Undo -> Icon(icon(PhosphorPaths.ArrowCounterClockwise), null, Modifier.size(20.dp), tint = color)
                }
            }
        }
    }) { parts, _ ->
        val h = height.roundToPx()
        val a = apart()
        val words = parts[3].measure(Constraints())
        val sign = parts[4].measure(Constraints())
        val side = pad.roundToPx()
        val merged = side + words.width + side / 3 + sign.width + (side * .8f).roundToInt()
        val split = side + words.width + side + gap.roundToPx() + h
        val width = lerp(merged, split, a)
        val body = parts[0].measure(Constraints.fixed((width - a * (gap.toPx() + h)).roundToInt().coerceAtLeast(h), h))
        val drop = parts[1].measure(Constraints.fixed(h, h))
        val paint = parts[2].measure(Constraints.fixed(width, h))
        layout(width, h) {
            body.place(0, 0)
            drop.placeWithLayer(width - h, 0) { alpha = (a * 2f).coerceAtMost(1f) }
            paint.place(0, 0)
            words.place(side, (h - words.height) / 2)
            sign.place((lerp(width - side * .8f - sign.width / 2f, width - h / 2f, a) - sign.width / 2f).roundToInt(), (h - sign.height) / 2)
        }
    }
}

/**
 * The outline of the body with the drop [away] from it (centre of the body's round end to centre of the drop): one capsule at
 * 0, then two shapes held by a neck that thins until it lets go.
 */
internal fun meltedPath(path: Path, size: Size, away: Float) {
    val r = size.height / 2f
    val end = size.width - away
    path.rewind()
    path.addRoundRect(RoundRect(0f, 0f, end, size.height, CornerRadius(r)))
    if (away < .5f) return
    val a = end - r
    val b = size.width - r
    path.op(path, Path().apply { addOval(Rect(Offset(b, r), r)) }, PathOperation.Union)
    val k = away / (r * LET_GO)
    if (k >= 1f) return
    val neck = r * (1f - k * k).pow(.7f)
    val sin = .95f * k
    val cos = sqrt(1f - sin * sin)
    val bend = 2f * neck - r * cos
    path.op(path, Path().apply {
        moveTo(a + r * sin, r - r * cos)
        quadraticTo((a + b) / 2f, r - bend, b - r * sin, r - r * cos)
        lineTo(b - r * sin, r + r * cos)
        quadraticTo((a + b) / 2f, r + bend, a + r * sin, r + r * cos)
        close()
    }, PathOperation.Union)
}

/** How many radii the drop travels before the neck breaks; at rest it stands a little farther. */
private const val LET_GO = 2.28f

/** The label changes letter by letter, each a hundredth of a second after the one before; its width follows without a bounce. */
@Composable private fun LetterText(label: String, style: TextStyle, color: Color, still: Boolean) {
    val seen = remember { arrayOf(label) }
    val shown = remember(label) { Animatable(if (still || seen[0] == label || label.first().isDigit()) 1f else 0f).also { seen[0] = label } }
    val whole = 250 + 10 * label.length
    LaunchedEffect(shown) { shown.animateTo(1f, tween(whole, easing = LinearEasing)) }
    val ms = shown.value * whole
    val text = if (shown.value >= 1f) buildAnnotatedString { append(label) } else buildAnnotatedString {
        label.forEachIndexed { i, c ->
            val on = FastOutSlowInEasing.transform(((ms - i * 10f) / 250f).coerceIn(0f, 1f))
            withStyle(SpanStyle(color = color.copy(alpha = color.alpha * on))) { append(c) }
        }
    }
    Text(text, if (still) Modifier else Modifier.animateContentSize(spring(dampingRatio = 1f, stiffness = 320f)), style = style, color = color, maxLines = 1, softWrap = false)
}
