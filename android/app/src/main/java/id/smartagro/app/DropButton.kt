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
import androidx.compose.runtime.getValue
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
import kotlin.math.sin
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot

/** What the drop beside the label carries. */
internal enum class DropMark { Water, Pouring, Done, Undo }

/**
 * One button with its mark beside the label ([apart] 0). Pressed, the mark is pushed out as a drop of its own ([apart] 1),
 * tears off a bridge of liquid and flies to the pot, and the body closes again. The droplet is the one of Liquid Glass UI's
 * Action Button ([DropMotion]); there it rests apart, here it only leaves when the pot is watered. [soft] is its bridge. [solid] 0..1 is paint over the clear glass, [lit] 0..1 the light that opens from its middle.
 */
@Composable internal fun DropButton(label: String, mark: DropMark, style: TextStyle, color: Color, apart: () -> Float, soft: (Float) -> Float, solid: () -> Float, lit: () -> Float,
                                    fill: () -> Float, backdrop: Backdrop?, height: Dp, still: Boolean, modifier: Modifier = Modifier) {
    val p = palette
    val body by eased(p.tint)
    val gap = height * DROPLET_GAP
    val pad = height * .38f
    val glass = backdrop != null && solid() < 1f
    val path = remember { Path() }
    Layout(modifier = modifier, content = {
        Box(if (glass) Modifier.liquidCapsule(backdrop!!, p, shadow = 10.dp) else Modifier)
        Box(if (glass && apart() > .02f) Modifier.liquidCapsule(backdrop!!, p, shadow = 10.dp) else Modifier)
        Canvas(Modifier) {
            val a = apart()
            meltedPath(path, size, a * (gap.toPx() + size.height), soft(size.height))
            drawPath(path, if (backdrop != null) body.copy(alpha = solid()) else lerp(p.cell.copy(alpha = .62f), body, solid()))
            val k = lit()
            if (k > 0f) {
                // The kit's GLOW: the light paints nothing, it brightens the blue that is there, and spreads as it fades.
                val reach = size.height * (1.65f + 3f * (1 - k))
                val far = hypot(size.width, size.height) / 2
                val stops = Array(6) { i -> val r = i / 5f; val g = r * far / reach; r to brighten(Lapis, 3.2f * k * exp(-g * g)) }
                drawPath(path, Brush.radialGradient(*stops, center = center, radius = far), alpha = (k * 2.4f).coerceAtMost(1f).let { it * it * (3 - 2 * it) })
                // Light caught by the upper rim, gone before the lower one.
                drawPath(path, Brush.verticalGradient(0f to Color.White.copy(alpha = .75f * k), .5f to Color.White.copy(alpha = .10f * k), 1f to Color.White.copy(alpha = .28f * k)), style = Stroke(1.5.dp.toPx()))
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

/** [c] with [amount] of light in it, after the kit's GLOW: luminance L becomes L^(1 / (1 + amount)) and the colour stays its own. */
internal fun brighten(c: Color, amount: Float): Color {
    val l = (.2126f * c.red + .7152f * c.green + .0722f * c.blue).coerceAtLeast(.02f)
    val by = l.pow(1 / (1 + amount)) / l
    return Color((c.red * by).coerceAtMost(1f), (c.green * by).coerceAtMost(1f), (c.blue * by).coerceAtMost(1f))
}

/**
 * The outline of the body with its droplet [away] from it (centre of the body's round end to centre of the drop), joined by a
 * bridge of softness [k]: where the kit's distance (`bodyShape`) is zero. The shape is the same above and below its middle, and
 * at any x the distance only grows away from the middle, so one height per column says it all.
 */
internal fun meltedPath(path: Path, size: Size, away: Float, k: Float) {
    val r = size.height / 2f
    val end = size.width - away
    path.rewind()
    path.addRoundRect(RoundRect(0f, 0f, end, size.height, CornerRadius(r)))
    if (away < .5f) return
    val a = end - r
    val b = size.width - r
    if (k < .5f) { path.op(path, Path().apply { addOval(Rect(Offset(b, r), r)) }, PathOperation.Union); return }
    fun distance(x: Float, y: Float) = melt(hypot(x - b, y) - r, hypot((x - a).coerceAtLeast(0f), y) - r, k)
    fun edge(from: Float, to: Float, at: (Float) -> Float): Float {
        var low = from
        var high = to
        repeat(12) { val m = (low + high) / 2; if (at(m) < 0f) low = m else high = m }
        return (low + high) / 2
    }
    val tip = edge(b, b + 1.5f * r) { distance(it, 0f) } - b
    val from = minOf(a, b - 1.5f * r).coerceAtLeast(r)
    // Closer together where the outline is steep: at the body's end, at the drop's near side and at its tip.
    val columns = ArrayList<Float>(ARC * 4 + 1)
    for (i in 0..ARC) {
        val s = sin(i * PI.toFloat() / 2 / ARC)
        columns += from + (b - from) * i / ARC
        columns += a + r * s
        columns += b - r * s
        columns += b + tip * s
    }
    columns.retainAll { it >= from }
    columns.sort()
    // The straight part of the body, then each piece of the rest; the neck breaks where a column is empty.
    path.rewind()
    path.moveTo(from, 2 * r); path.lineTo(r, 2 * r)
    path.arcTo(Rect(0f, 0f, 2 * r, 2 * r), 90f, 180f, false)
    val back = ArrayList<Offset>(columns.size)
    var open = true
    for (x in columns) {
        val y = if (distance(x, 0f) >= 0f) 0f else edge(0f, 2 * r) { distance(x, it) }
        if (y > 0f) {
            if (open) path.lineTo(x, r - y) else { path.moveTo(x, r - y); open = true }
            back += Offset(x, r + y)
        } else if (open) {
            path.lineTo(x, r)
            for (i in back.indices.reversed()) path.lineTo(back[i].x, back[i].y)
            path.close(); back.clear(); open = false
        }
    }
    if (open) { for (i in back.indices.reversed()) path.lineTo(back[i].x, back[i].y); path.close() }
}

/** Columns per quarter turn: at a button's size the corners between them are under a tenth of a pixel. */
private const val ARC = 16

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
