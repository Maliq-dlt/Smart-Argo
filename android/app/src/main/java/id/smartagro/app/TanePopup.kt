package id.smartagro.app

import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.exp
import kotlin.math.roundToInt

internal enum class Opening { Stretch, Grow, Unfold, Throw }

private val reachSpring = FloatSpringSpec(dampingRatio = .8f, stiffness = 300f)
private val sizeSpring = FloatSpringSpec(dampingRatio = .9f, stiffness = 220f)

internal data class ThrowFrame(val reach: Float, val extent: Float, val focus: Float)

// First return to rest after the leading edge passes the menu.
private const val THROW_MS = 543
private val landed = ThrowFrame(1f, 1f, 1f)

internal fun throwAt(millis: Long): ThrowFrame {
    if (millis >= THROW_MS) return landed
    val nanos = millis.coerceAtLeast(0) * 1_000_000L
    return ThrowFrame(
        reachSpring.getValueFromNanos(nanos, 0f, 1f, 0f).coerceIn(0f, 1.03f),
        sizeSpring.getValueFromNanos(nanos, 0f, 1f, 0f).coerceIn(0f, 1f),
        // The leading edge crosses 35% at 66 ms.
        Motion.EaseOut.transform(((millis - 66) / 260f).coerceIn(0f, 1f)),
    )
}

private class MenuOutline(val rect: RoundRect) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rounded(rect)
}

internal data class MenuSpace(val above: Boolean, val height: Int)

internal fun menuSpace(anchor: IntRect, window: IntSize, top: Int, bottom: Int, preferred: Int): MenuSpace {
    val down = window.height - bottom - anchor.bottom
    val up = anchor.top - top
    // Keep a short list on the button's original side, even if more room exists across the screen.
    val above = down < preferred && up > down
    return MenuSpace(above, (if (above) up else down).coerceAtLeast(1))
}

internal class MenuPosition(private val above: Boolean, private val end: Boolean, private val margin: Int, private val overlap: Int = 0) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                                   popupContentSize: IntSize): IntOffset {
        val right = end == (layoutDirection == LayoutDirection.Ltr)
        val x = if (right) anchorBounds.right - popupContentSize.width else anchorBounds.left
        val y = if (above) anchorBounds.top + overlap - popupContentSize.height else anchorBounds.bottom - overlap
        return IntOffset(x.coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)),
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

// Liquid Glass UI's GOOEY (MIT): a critically damped opening, played back faster on close.
// Normalize at the end of the visible motion. The surface never overshoots its anchor.
internal fun stretchAt(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f) * 5.5f
    return ((1f - (1f + t) * exp(-t)) / (1f - 6.5f * exp(-5.5f))).coerceIn(0f, 1f)
}

// Keep the first frame at the trigger even if measuring a long menu takes longer than one frame.
internal fun menuStep(time: Float, millis: Long, opening: Boolean, scale: Float): Float {
    if (scale <= 0f) return if (opening) 1f else 0f
    val step = millis.coerceIn(0, 34) / (if (opening) 500f else -210f) / scale
    return (time + step).coerceIn(0f, 1f)
}

/** Only the floating surface moves. The window, the plant and the list underneath stay still. */
@Composable internal fun TanePopup(
    label: String,
    expanded: Boolean,
    close: () -> Unit,
    opening: Opening = Opening.Stretch,
    end: Boolean = false,
    trigger: @Composable () -> Unit,
    content: @Composable (progress: () -> Float) -> Unit,
) {
    val p = palette
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val safe = WindowInsets.safeDrawing
    val edge = with(density) { 12.dp.roundToPx() }
    val top = safe.getTop(density) + edge
    val bottom = safe.getBottom(density) + edge
    var anchor by remember { mutableStateOf(IntRect.Zero) }
    val space = menuSpace(anchor, window, top, bottom, with(density) { 224.dp.roundToPx() })
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    var time by remember { mutableFloatStateOf(0f) }
    var mounted by remember { mutableStateOf(false) }

    Box(Modifier.onGloballyPositioned {
        val rect = it.boundsInWindow()
        anchor = IntRect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(), rect.bottom.roundToInt())
    }) {
        val thrown = opening == Opening.Throw
        if (thrown) Box(Modifier.graphicsLayer { alpha = if (mounted && !still) 0f else 1f }) { trigger() }
        else trigger()
        if ((!expanded && !mounted) || anchor.width <= 0) return@Box
        val overlap = if (thrown) anchor.height else 0
        val position = remember(space.above, end, edge, overlap) { MenuPosition(space.above, end, edge, overlap) }
        val menuShape = RoundedCornerShape(23.dp)
        val height = with(density) { space.height.toDp() }.coerceAtMost(366.dp)
        val width = with(density) { (window.width - 2 * edge).coerceAtLeast(1).toDp() }
            .coerceAtMost(if (opening == Opening.Unfold || largeText()) 332.dp else 284.dp)
        val fraction = remember { derivedStateOf { stretchAt(time) } }
        val progress = remember(still, expanded) { { if (still && expanded) 1f else fraction.value } }
        Popup(popupPositionProvider = position, onDismissRequest = close, properties = PopupProperties(focusable = true)) {
            if (thrown) {
                var frame by remember { mutableStateOf(throwAt(0)) }
                var opacity by remember { mutableFloatStateOf(if (still) 0f else 1f) }
                LaunchedEffect(expanded, still) {
                    UiSounds.play(context, if (expanded) UiSounds.Cue.Open else UiSounds.Cue.Close)
                    mounted = true
                    if (still) {
                        animate(opacity, if (expanded) 1f else 0f, animationSpec = Motion.fade(150)) { value, _ -> opacity = value }
                    } else if (expanded) {
                        opacity = 1f
                        val start = frame
                        animate(0f, THROW_MS.toFloat(), animationSpec = tween(THROW_MS, easing = LinearEasing)) { ms, _ ->
                            val f = throwAt(ms.roundToInt().toLong())
                            frame = ThrowFrame(start.reach + (1f - start.reach) * f.reach,
                                start.extent + (1f - start.extent) * f.extent, start.focus + (1f - start.focus) * f.focus)
                        }
                    } else {
                        val start = frame
                        animate(0f, 180f, animationSpec = tween(180, easing = LinearEasing)) { ms, _ ->
                            val k = 1f - Motion.EaseOut.transform(ms / 180f)
                            val fade = 1f - Motion.EaseOut.transform((ms / 150f).coerceAtMost(1f))
                            frame = ThrowFrame(start.reach * k, start.extent * k, start.focus * fade)
                        }
                    }
                    mounted = expanded
                }
                val above = space.above
                val right = end == (androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Ltr)
                val near = with(density) { overlap.toDp() } + 8.dp
                val far = 12.dp
                val surface = p.raised   // solid: words behind it must not show through
                Box(Modifier.width(width).heightIn(max = height + with(density) { overlap.toDp() })
                    .semantics { paneTitle = label }
                    .pointerInput(close) { detectTapGestures { close() } }
                    .graphicsLayer {
                        val f = if (still) landed else frame
                        val travel = size.height - far.toPx() - anchor.height
                        val h = travel - 8.dp.toPx()
                        val w = anchor.width + (size.width - anchor.width) * f.extent
                        val body = anchor.height + (h - anchor.height) * f.extent
                        val front = anchor.height + travel * f.reach
                        val y = if (above) size.height - front else front - body
                        val origin = if (right) anchor.right - size.width else anchor.left.toFloat()
                        val popupX = origin.coerceIn(edge.toFloat(), (window.width - size.width - edge).coerceAtLeast(edge.toFloat()))
                        val x = (anchor.left - popupX) * (1f - f.extent)
                        val r = 23.dp.toPx() + (anchor.height / 2f - 23.dp.toPx()) * (1f - f.extent)
                        shape = MenuOutline(RoundRect(x, y, x + w, y + body, CornerRadius(r)))
                        clip = true
                        shadowElevation = 12.dp.toPx() * f.extent
                        alpha = opacity
                    }.background(surface)
                    .padding(top = if (above) far else near, bottom = if (above) near else far)
                    .padding(6.dp)) {
                    content { if (still) 1f else frame.focus }
                }
                return@Popup
            }
            // Start the clock in the popup, after its first composition. If dismissed early,
            // reverse from the visible fraction instead of replaying an entire close.
            LaunchedEffect(expanded, still) {
                if (expanded && !mounted) UiSounds.play(context, UiSounds.Cue.Open)
                if (expanded) mounted = true
                val goal = if (expanded) 1f else 0f
                if (still) time = goal
                if (time != goal) {
                    var last = withFrameMillis { it }
                    while (time != goal) {
                        val now = withFrameMillis { it }
                        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
                        time = menuStep(time, now - last, expanded, scale)
                        last = now
                    }
                }
                mounted = expanded
            }
            val above = space.above
            val right = end == (androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Ltr)
            val surface = p.raised   // solid: words behind it must not show through
            val rim = remember(p) { Brush.verticalGradient(listOf(Color.White.copy(alpha = if (p.dark) .32f else .94f), p.barEdge)) }
            Box(Modifier.width(width).heightIn(max = height)
                .semantics { paneTitle = label }
                .drawWithCache {
                    val neck = Path()
                    val middle = (anchor.width / 2f).coerceAtMost(size.width / 2f)
                    val x = if (right) size.width - middle else middle
                    val y = if (above) size.height else 0f
                    val gap = 10.dp.toPx() * if (above) -1f else 1f
                    onDrawBehind {
                        val k = progress()
                        if (opening == Opening.Stretch && k > 0f && k < .85f) {
                            val w = minOf(middle, 42.dp.toPx()) * (1f - k / .85f)
                            neck.reset()
                            neck.moveTo(x - w, y)
                            neck.quadraticTo(x, y + gap * .5f, x - w, y + gap)
                            neck.lineTo(x + w, y + gap)
                            neck.quadraticTo(x, y + gap * .5f, x + w, y)
                            neck.close()
                            drawPath(neck, surface, alpha = (k * 8).coerceAtMost(1f))
                        }
                    }
                }
                .padding(top = if (above) 4.dp else 8.dp, bottom = if (above) 8.dp else 4.dp)) {
                Box(Modifier.fillMaxWidth().graphicsLayer {
                    val k = progress()
                    val start = (anchor.width / size.width.coerceAtLeast(1f)).coerceIn(.16f, 1f)
                    transformOrigin = TransformOrigin(if (right) 1f else 0f, if (above) 1f else 0f)
                    // Grow starts at the + button's footprint. Unfold opens sideways first.
                    val widthProgress = if (opening == Opening.Unfold) k * (2f - k) else k
                    val startHeight = if (opening == Opening.Grow)
                        (anchor.height / size.height.coerceAtLeast(1f)).coerceIn(.055f, 1f) else .055f
                    scaleX = start + (1f - start) * widthProgress
                    scaleY = startHeight + (1f - startHeight) * k
                    translationY = (if (above) 1 else -1) * 8.dp.toPx() * (1f - k)
                    alpha = (k * 5).coerceAtMost(1f)
                    shape = menuShape
                    shadowElevation = 12.dp.toPx() * k
                    clip = true
                }.background(surface).border(1.dp, rim, menuShape).padding(6.dp)) {
                    content(progress)
                }
            }
        }
    }
}

/** The selected pot is always in view, even in a long garden. Only the first visible rows are staggered. */
@Composable internal fun <E> TaneChoices(
    options: List<E>, selected: Int, title: (E) -> String, onPick: (E) -> Unit,
    subtitle: (E) -> String? = { null }, progress: () -> Float,
) {
    val p = palette
    val haptics = rememberHaptics()
    val start = (selected - 1).coerceAtLeast(0)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = start)
    LazyColumn(Modifier.fillMaxWidth().selectableGroup(), state = list) {
        items(options.size) { i ->
            val option = options[i]
            val active = selected == i
            val shape = RoundedCornerShape(17.dp)
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)
                .graphicsLayer {
                    val k = ((progress() - .25f - (i - start).coerceIn(0, 5) * .07f) / .4f).coerceIn(0f, 1f)
                    alpha = k
                    translationY = 5.dp.toPx() * (1f - k)
                }
                .clip(shape).background(if (active) p.soft else Color.Transparent)
                .selectable(active, role = Role.RadioButton) { if (!active) haptics.tick(); onPick(option) }
                .padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(title(option), style = if (active) T.headline else T.body, color = if (active) p.tint else p.ink)
                    subtitle(option)?.takeIf { it.isNotBlank() }?.let { Text(it, style = T.footnote, color = p.secondary) }
                }
                if (active) Icon(icon(PhosphorPaths.CheckBold), null, Modifier.size(18.dp), tint = p.tint)
            }
        }
    }
}
