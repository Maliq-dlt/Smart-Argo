package id.smartagro.app

import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule

/*
 * Liquid Glass (HIG, iOS 26) on Android, drawn by Kyant Backdrop (Apache-2.0): what lies behind a floating control is
 * blurred and kept colourful (Android 12+) and bent toward the rim like a lens (Android 13+), under a tint that keeps
 * labels readable. Haze stays the base: Android 8-11, tests and previews keep the frosted glass of glassOver (Kit.kt).
 * Glass sits only on controls that float above the shell's content (tab bar, island), never on the content itself.
 */

/** The shell's content as a backdrop for glass drawn above it. Null where the frosted Haze glass is used instead. */
val LocalShellBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/** What a screen's floating bar buttons stand over (Detail: sky, plant and list); null keeps them on frosted Haze. */
val LocalFloatingBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Blur and vibrancy need RenderEffect (Android 12); the lens shader draws from Android 13 and is skipped before. */
// ponytail: Robolectric's software Skia cannot compile the lens shader (valid on devices, API 33+), so unit tests draw the
// Haze glass instead; the refraction itself is checked on an emulator or phone.
val liquidGlassSupported: Boolean get() = Build.VERSION.SDK_INT >= 31 && Build.FINGERPRINT != "robolectric"

/** The lens bends only Kyant's rounded rectangles; one capsule serves every bar and button. */
internal val GlassCapsule = Capsule()

/** The shell backdrop records the canvas under the content, so glass over an empty area shows the canvas, not black. */
@Composable fun rememberShellBackdrop(canvas: Color): LayerBackdrop? {
    if (!liquidGlassSupported) return null
    return rememberLayerBackdrop(onDraw = remember<ContentDrawScope.() -> Unit>(canvas) { { drawRect(canvas); drawContent() } })
}

/**
 * The words of a page grow faint before they pass under the clear bar, so its labels never lie on other words. Drawn into
 * the page itself: the glass bends what is left of them.
 */
fun Modifier.dissolveUnderBar(ground: Color, height: Dp, amount: () -> Float): Modifier = drawWithContent {
    drawContent()
    val k = amount()
    if (k == 0f) return@drawWithContent
    val top = size.height - height.toPx() - 26.dp.toPx()
    drawRect(Brush.verticalGradient(0f to ground.copy(alpha = 0f), .24f to ground.copy(alpha = .86f), .42f to ground, 1f to ground, startY = top, endY = size.height), Offset(0f, top), alpha = k)
}

fun Modifier.backdropSource(backdrop: LayerBackdrop?): Modifier = if (backdrop == null) this else layerBackdrop(backdrop)

/**
 * A floating capsule of clear glass (Maliq 24 Dec: glass, not ice): what passes under it stays recognisable, bends hard at
 * the rim and catches the light there. The blur only takes the edge off words, so the labels on the glass stay readable;
 * whatever must be read or pressed first is solid and lies on top. [layer] moves and swells it; the glass keeps bending what is really behind.
 */
fun Modifier.liquidCapsule(backdrop: Backdrop, p: Palette, shadow: Dp = 22.dp, layer: GraphicsLayerScope.() -> Unit = {}): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { GlassCapsule },
    effects = {
        blur(1.5.dp.toPx())
        lens(20.dp.toPx(), 44.dp.toPx(), depthEffect = true)
    },
    highlight = { Highlight.Default.copy(width = 1.dp, alpha = if (p.dark) .8f else 1f) },
    shadow = { Shadow(radius = shadow, color = p.shadow) },
    layerBlock = layer,
    onDrawSurface = {
        drawRect(p.bar.copy(alpha = if (p.dark) .26f else .2f))
        // What the glass mirrors: a soft window of light along its upper half and a little coming back up from below.
        val k = if (p.dark) .35f else 1f
        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = .34f * k), .42f to Color.White.copy(alpha = .05f * k), .7f to Color.Transparent, 1f to Color.White.copy(alpha = .16f * k)))
    },
)

/** Cuts what [lens] covers out of the content, so the lens above shows it once, bent, over whatever lies further back. */
internal fun Modifier.openUnder(lens: (Size) -> Rect?): Modifier = drawWithCache {
    val hole = Path()
    onDrawWithContent {
        val at = lens(size)
        if (at == null || at.width < 1f || at.height < 1f) drawContent() else {
            hole.rewind()
            hole.addRoundRect(RoundRect(at, CornerRadius(minOf(at.width, at.height) / 2)))
            clipPath(hole, ClipOp.Difference) { this@onDrawWithContent.drawContent() }
        }
    }
}

/** Lays a piece of glass out at [at] in its parent, without asking the parent for room. Read in layout, never in composition. */
internal fun Modifier.lensAt(at: (Size) -> Rect): Modifier = layout { measurable, room ->
    val box = at(Size(room.maxWidth.toFloat(), room.maxHeight.toFloat()))
    val piece = measurable.measure(Constraints.fixed(box.width.roundToInt().coerceAtLeast(0), box.height.roundToInt().coerceAtLeast(0)))
    layout(room.maxWidth, room.maxHeight) { piece.placeWithLayer(0, 0) { translationX = box.left; translationY = box.top } }
}

internal fun between(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * The clear lens of a sliding selection, from `pressedLens` and glass-lens.tsx of Liquid Glass UI (MIT, Bilal Abdullah
 * Gürşen): bevel, bend, dispersion and shadow in its own units, an 80-unit pill. [clear] 0..1; at 0 nothing is drawn.
 * [words] colours the labels under the glass as the selected one; [rest] is how much taller the lens is than its pill.
 */
internal fun Modifier.liquidLens(track: LayerBackdrop, p: Palette, clear: () -> Float, zoom: () -> Float, words: Color? = null,
                                 rest: Float = .35f, frost: (() -> Color)? = null): Modifier = drawBackdrop(
    backdrop = track,
    shape = { GlassCapsule },
    effects = {
        val k = clear()
        if (k > .01f) {
            val unit = size.height / (80 * (1 + rest * k))
            lens(minOf(between(33.6f, 55.8f, k) * unit, size.minDimension / 2), between(6f, 37f, k) * .9f * between(.06f, 1f, k) * unit, true, true)
        }
    },
    highlight = { Highlight.Default.copy(alpha = clear()) },
    shadow = { Shadow(radius = 18.dp, color = p.shadow.copy(alpha = p.shadow.alpha * clear())) },
    layerBlock = { alpha = if (frost != null || clear() > .01f) 1f else 0f },
    onDrawBackdrop = { draw ->
        val m = zoom()
        if (words == null) scale(m, m) { draw() } else {
            drawContext.canvas.saveLayer(size.toRect(), Paint().apply { colorFilter = ColorFilter.tint(words) })
            scale(m, m) { draw() }
            drawContext.canvas.restore()
        }
    },
    onDrawSurface = { frost?.let { drawRect(it()) } },
)

/** The switch's knob: a frosted white pill at rest, the clear lens (refraction 26, bevel 40.8 of its 60 units) while it moves. */
internal fun Modifier.switchKnob(track: LayerBackdrop, clear: () -> Float): Modifier = drawBackdrop(
    backdrop = track,
    shape = { GlassCapsule },
    effects = {
        val k = clear()
        if (k > .01f) {
            val unit = size.height / (51 * (1 + .55f * k))
            lens(minOf(between(21.4f, 40.8f, k) * unit, size.minDimension / 2), between(4f, 26f, k) * between(.06f, 1f, k) * unit, true, true)
        }
    },
    highlight = { Highlight.Default.copy(alpha = clear()) },
    shadow = { Shadow(radius = 8.dp, color = Color.Black.copy(alpha = .12f * clear())) },
    onDrawSurface = { drawRect(Brush.radialGradient(listOf(Color.White, FrostEdge), radius = size.maxDimension / 2), alpha = 1 - clear()) },
)

/** The original's frostEdge: a frosted knob is a hair darker at its rim. */
private val FrostEdge = Color(0xFFE9EBEF)

/** The bead over a page's titles (GlassTitles): a clear rim at rest, the full lens while it is held or travels over the letters. */
internal fun Modifier.beadGlass(words: LayerBackdrop, p: Palette, ground: Color, clear: () -> Float): Modifier = drawBackdrop(
    backdrop = words,
    shape = { GlassCapsule },
    effects = { val k = clear(); lens(minOf(between(9f, 30f, k).dp.toPx(), size.minDimension / 2), between(14f, 21.6f, k).dp.toPx(), true, true) },
    highlight = { Highlight.Default.copy(width = 1.dp, alpha = if (p.dark) .8f else 1f) },
    shadow = { Shadow(radius = 12.dp, color = p.shadow.copy(alpha = p.shadow.alpha * .7f)) },
    onDrawBackdrop = { draw -> drawRect(ground); val m = 1 + .12f * clear(); scale(m, m) { draw() } },
)

/**
 * The marker of the hour ruler (SoilTime.kt): milky at rest, clear glass while it is held or crossing, so
 * the track's colour bends through it. [glass] 0..1; the knob's white fades out as the lens fades in.
 */
fun Modifier.knobGlass(track: LayerBackdrop, p: Palette, glass: () -> Float): Modifier = drawBackdrop(
    backdrop = track,
    shape = { GlassCapsule },
    effects = { val k = glass(); lens(7.dp.toPx() * k, 12.dp.toPx() * k, true, false) },
    highlight = { Highlight(alpha = .22f + .78f * glass()) },
    shadow = { Shadow(radius = 4.dp, color = p.shadow.copy(alpha = .35f)) },
    onDrawSurface = { drawRect(Color.White.copy(alpha = .88f - .76f * glass())) },
)
