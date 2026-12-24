package id.smartagro.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.RoundedRectangle
import kotlin.math.roundToInt

/* The practice marker and what it opens. The capsule itself grows into the panel: it is drawn over the whole app instead of
 * in a window of its own, because only there can its glass bend the page behind it, as the tab bar's does. */

/** Which practice marker is open, and where it stands on the screen. */
@Stable internal class PracticePanel {
    var open by mutableStateOf(false)
    /** The marker that opened it; hidden while the panel stands in its place. */
    var from by mutableStateOf<Any?>(null)
    var anchor by mutableStateOf(Rect.Zero)
    var onEnd: () -> Unit = {}
}

internal val LocalPracticePanel = staticCompositionLocalOf { PracticePanel() }

@Composable private fun PracticeLabel(modifier: Modifier = Modifier) {
    val p = palette
    Row(modifier.heightIn(min = 32.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon(PhosphorPaths.Info), null, Modifier.size(16.dp), tint = p.onSoft)
        Text("Latihan", style = T.footnote.copy(fontWeight = FontWeight.SemiBold), color = p.onSoft, maxLines = 1)
    }
}

/** The one practice marker: a capsule by the title instead of a banner on every screen. */
@Composable internal fun PracticeCapsule(onEnd: () -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val panel = LocalPracticePanel.current
    val me = remember { Any() }
    val bounds = remember { mutableStateOf(Rect.Zero) }
    DisposableEffect(me) { onDispose { if (panel.from === me) { panel.open = false; panel.from = null } } }
    PracticeLabel(modifier.onGloballyPositioned { bounds.value = it.boundsInRoot() }
        .graphicsLayer { alpha = if (panel.from === me) 0f else 1f }
        .clip(RoundedCornerShape(50)).background(p.soft)
        .clickable(role = Role.Button, onClickLabel = "Tentang mode latihan") {
            panel.anchor = bounds.value; panel.onEnd = onEnd; panel.from = me; panel.open = true
        })
}

/** Clear glass that bends the page along its rim, around a solid plate that carries the words. */
@Composable internal fun PracticeOverlay(panel: PracticePanel, backdrop: Backdrop?) {
    if (panel.from == null) return
    val p = palette
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val grown = remember { Animatable(0f) }
    LaunchedEffect(panel.open) {
        UiSounds.play(context, if (panel.open) UiSounds.Cue.Open else UiSounds.Cue.Close)
        grown.animateTo(if (panel.open) 1f else 0f, tween(if (still) Motion.REDUCED_FADE else if (panel.open) 520 else 340, easing = AppleEase))
        if (!panel.open) panel.from = null
    }
    BackHandler(panel.open) { panel.open = false }
    val close = { panel.open = false }
    // The words come in once the glass has nearly its full size, and are gone before it shrinks.
    val words = { if (still) grown.value else ((grown.value - .6f) / .4f).coerceIn(0f, 1f) }
    val plate = { if (still) grown.value else ((grown.value - .1f) / .45f).coerceIn(0f, 1f) }
    var host by remember { mutableStateOf(Rect.Zero) }
    var pane by remember { mutableStateOf(Rect.Zero) }   // where the glass stands this frame; the words are cut at its edge
    Layout(modifier = Modifier.fillMaxSize().onGloballyPositioned { host = it.boundsInRoot() }
        .then(if (panel.open) Modifier.pointerInput(Unit) { detectTapGestures { close() } } else Modifier),
        content = {
            Box(Modifier.graphicsLayer { alpha = if (still) grown.value else 1f }.practiceGlass(backdrop, p) { grown.value }.padding(FRAME)
                .graphicsLayer { alpha = plate() }.clip(RoundedCornerShape(CORNER - FRAME)).background(p.raised))
            PracticeLabel(Modifier.clearAndSetSemantics { }.graphicsLayer { alpha = 1f - (grown.value / .3f).coerceAtMost(1f) })
            Column(Modifier.pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = "Mode latihan"; dismiss { close(); true } }
                .graphicsLayer { alpha = words() }
                .drawWithContent { clipRect(right = pane.width - 2 * FRAME.toPx(), bottom = pane.height - 2 * FRAME.toPx()) { this@drawWithContent.drawContent() } }
                .verticalScroll(rememberScrollState()).padding(start = 6.dp, end = 6.dp, top = 18.dp, bottom = 8.dp)) {
                Text("Mode latihan", Modifier.padding(horizontal = 12.dp).semantics { heading() }, style = T.title3, color = p.ink)
                Text("Pot, bacaan, dan saran di sini hanya contoh. Catatan Anda tersimpan selama latihan saja.", Modifier.padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp), style = T.body, color = p.secondary)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    PlainButton("Akhiri latihan", { panel.open = false; panel.onEnd() })
                    PlainButton("Tutup", close)
                }
            }
        }) { parts, room ->
        val edge = 12.dp.roundToPx()
        val frame = FRAME.roundToPx()
        val from = panel.anchor.translate(-host.left, -host.top)
        val wide = (room.maxWidth - 2 * edge).coerceAtMost(332.dp.roundToPx())
        // It comes to rest under its row, so the page's title stays whole.
        val top = (from.bottom.roundToInt() + edge).coerceIn(edge, (room.maxHeight - edge).coerceAtLeast(edge))
        val text = parts[2].measure(Constraints(minWidth = wide - 2 * frame, maxWidth = wide - 2 * frame, maxHeight = (room.maxHeight - top - edge - 2 * frame).coerceAtLeast(0)))
        val label = parts[1].measure(Constraints())
        val left = from.left.roundToInt().coerceIn(edge, (room.maxWidth - wide - edge).coerceAtLeast(edge))
        val to = Rect(left.toFloat(), top.toFloat(), (left + wide).toFloat(), (top + text.height + 2 * frame).toFloat())
        val now = lerp(from, to, if (still) 1f else grown.value)
        pane = now
        val glass = parts[0].measure(Constraints.fixed(now.width.roundToInt().coerceAtLeast(0), now.height.roundToInt().coerceAtLeast(0)))
        layout(room.maxWidth, room.maxHeight) {
            glass.place(now.left.roundToInt(), now.top.roundToInt())
            label.place(now.left.roundToInt(), now.top.roundToInt())
            text.place(now.left.roundToInt() + frame, now.top.roundToInt() + frame)
        }
    }
}

private val FRAME = 9.dp
private val CORNER = 30.dp

@Composable private fun Modifier.practiceGlass(backdrop: Backdrop?, p: Palette, grown: () -> Float): Modifier {
    // At rest it is the solid capsule it came from; the glass clears as it grows.
    val solid = { 1f - (grown() / .35f).coerceIn(0f, 1f) }
    if (backdrop == null) return clip(RoundedCornerShape(CORNER)).background(p.raised)
    val shape = remember { RoundedRectangle(CORNER) }
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            blur(1.5.dp.toPx())
            lens(18.dp.toPx(), 40.dp.toPx(), depthEffect = true)
        },
        highlight = { Highlight.Default.copy(width = 1.dp, alpha = (if (p.dark) .8f else 1f) * (1f - solid())) },
        shadow = { Shadow(radius = 26.dp, color = p.shadow.copy(alpha = p.shadow.alpha * (1f - solid()))) },
        onDrawSurface = {
            drawRect(p.bar.copy(alpha = if (p.dark) .26f else .2f))
            val k = if (p.dark) .35f else 1f
            drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = .3f * k), .4f to Color.Transparent, 1f to Color.White.copy(alpha = .12f * k)))
            val s = solid()
            if (s > 0f) { drawRect(p.canvas, alpha = s); drawRect(p.soft, alpha = s) }
        },
    )
}
