package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Shape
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
import kotlin.math.roundToInt

/**
 * The outline a control grows through into its menu, from glass-popup.tsx (`opening: 'grow'`): the leading edge is thrown
 * ahead on one spring while the size follows on another. All in the popup's own pixels.
 */
internal fun menuOutline(from: Rect, to: Rect, m: MenuMotion, panel: Float): RoundRect {
    fun axis(c0: Float, h0: Float, c1: Float, h1: Float, e: Float, s: Float): Pair<Float, Float> {
        val dh = h1 - h0
        val way = clamp(kotlin.math.abs(c1 - c0) / kotlin.math.abs(dh).coerceAtLeast(1f))
        val q = between(e, s, way)
        return c0 + (c1 - c0) * e + way * kotlin.math.sign(c1 - c0) * dh * (e - q) to (h0 + dh * q).coerceAtLeast(1f)
    }
    val (cx, hx) = axis(from.center.x, from.width / 2, to.center.x, to.width / 2, m.reachAcross, m.extentAcross)
    val (cy, hy) = axis(from.center.y, from.height / 2, to.center.y, to.height / 2, m.reach, m.extent)
    val r = m.corner(minOf(hx, hy), minOf(from.width, from.height) / 2, panel)
    return RoundRect(cx - hx, cy - hy, cx + hx, cy + hy, CornerRadius(r))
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

internal class MenuPosition(private val above: Boolean, private val end: Boolean, private val margin: Int, private val overlap: Int = 0,
                            private val room: Int = 0) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
                                   popupContentSize: IntSize): IntOffset {
        val right = end == (layoutDirection == LayoutDirection.Ltr)
        // [room] is empty space at both sides, where a thrown menu may swing past its place.
        val width = popupContentSize.width - 2 * room
        val x = if (right) anchorBounds.right - width else anchorBounds.left
        val y = if (above) anchorBounds.top + overlap - popupContentSize.height else anchorBounds.bottom - overlap
        return IntOffset(x.coerceIn(margin, (windowSize.width - width - margin).coerceAtLeast(margin)) - room,
            y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

/** Only the floating surface moves. The window, the plant and the list underneath stay still. */
@Composable internal fun TanePopup(
    label: String,
    expanded: Boolean,
    close: () -> Unit,
    end: Boolean = false,
    width: Dp = 284.dp,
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
    var mounted by remember { mutableStateOf(false) }

    val throwing = remember { MenuMotion() }
    val goal by rememberUpdatedState(if (expanded) 1f else 0f)
    val clock = rememberLiquidClock { dt -> throwing.step(goal, dt).also { moving -> if (!moving && goal == 0f) mounted = false } }

    Box(Modifier.onGloballyPositioned {
        val rect = it.boundsInWindow()
        anchor = IntRect(rect.left.roundToInt(), rect.top.roundToInt(), rect.right.roundToInt(), rect.bottom.roundToInt())
    }) {
        // Its label goes first; from then on the control is the menu.
        Box(Modifier.graphicsLayer { clock.frame; alpha = if (still) 1f else throwing.label }) { trigger() }
        if ((!expanded && !mounted) || anchor.width <= 0) return@Box
        val overlap = anchor.height
        val swing = with(density) { 10.dp.roundToPx() }
        val position = remember(space.above, end, edge, overlap, swing) { MenuPosition(space.above, end, edge, overlap, swing) }
        val height = with(density) { space.height.toDp() }.coerceAtMost(366.dp)
        val wide = with(density) { (window.width - 2 * edge).coerceAtLeast(1).toDp() }
            .coerceAtMost(if (largeText()) maxOf(width, 332.dp) else width)
        Popup(popupPositionProvider = position, onDismissRequest = close, properties = PopupProperties(focusable = true)) {
            val fade = remember { Animatable(0f) }
            val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
            LaunchedEffect(expanded, still) {
                UiSounds.play(context, if (expanded) UiSounds.Cue.Open else UiSounds.Cue.Close)
                mounted = true
                if (still) {
                    fade.animateTo(goal, Motion.fade(150))
                    throwing.snap(goal)
                    mounted = expanded
                } else clock.wake()
            }
            val above = space.above
            val near = with(density) { overlap.toDp() } + 8.dp
            val far = 28.dp   // the leading edge is thrown past its place and comes back
            val surface = p.raised   // solid: words behind it must not show through
            Box(Modifier.width(wide + 20.dp).heightIn(max = height + with(density) { overlap.toDp() })
                .semantics { paneTitle = label }
                .pointerInput(close) { detectTapGestures { close() } }
                .graphicsLayer {
                    clock.frame
                    val left = swing.toFloat()
                    val popupX = position.calculatePosition(anchor, window, direction, IntSize(size.width.roundToInt(), size.height.roundToInt())).x
                    val from = Rect(Offset(anchor.left - popupX.toFloat(), if (above) size.height - anchor.height else 0f), Size(anchor.width.toFloat(), anchor.height.toFloat()))
                    val to = Rect(left, if (above) far.toPx() else near.toPx(), size.width - left, size.height - (if (above) near else far).toPx())
                    val round = 23.dp.toPx()
                    shape = MenuOutline(if (still) RoundRect(to, CornerRadius(round)) else menuOutline(from, to, throwing, round))
                    clip = true
                    shadowElevation = 12.dp.toPx() * if (still) 1f else clamp(throwing.extent)
                    alpha = if (still) fade.value else 1 - throwing.label
                }.background(surface)
                .padding(horizontal = 10.dp).padding(top = if (above) far else near, bottom = if (above) near else far)) {
                // A little larger until the glass has landed, from the edge by the control, and soft only while it fades.
                Box(Modifier.graphicsLayer {
                    clock.frame
                    if (still) return@graphicsLayer
                    transformOrigin = TransformOrigin(.5f, if (above) 1f else 0f)
                    scaleX = throwing.zoom; scaleY = throwing.zoom
                    alpha = throwing.words
                    val soft = 8.dp.toPx() * (1 - throwing.words)
                    renderEffect = if (liquidGlassSupported && soft > .5f && throwing.words > 0f) BlurEffect(soft, soft, TileMode.Decal) else null
                }.padding(6.dp)) { content { if (still) 1f else throwing.words } }
            }
        }
    }
}
