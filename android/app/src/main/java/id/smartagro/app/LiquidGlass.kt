package id.smartagro.app

import androidx.compose.ui.graphics.Brush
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
 * whatever must be read or pressed first is solid and lies on top. [swell] (0..1, a finger on it) grows the glass 3.5 % and is the only motion the material
 * makes; it rides the caller's critically damped spring, so it settles without passing its size.
 */
fun Modifier.liquidCapsule(backdrop: Backdrop, p: Palette, shadow: Dp = 22.dp, swell: () -> Float = { 0f }): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { GlassCapsule },
    effects = {
        blur(1.5.dp.toPx())
        lens(20.dp.toPx(), 44.dp.toPx(), depthEffect = true)
    },
    highlight = { Highlight.Default.copy(width = 1.dp, alpha = if (p.dark) .8f else 1f) },
    shadow = { Shadow(radius = shadow, color = p.shadow) },
    layerBlock = { val s = 1f + .035f * swell(); scaleX = s; scaleY = s },
    onDrawSurface = {
        drawRect(p.bar.copy(alpha = if (p.dark) .26f else .2f))
        // What the glass mirrors: a soft window of light along its upper half and a little coming back up from below.
        val k = if (p.dark) .35f else 1f
        drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = .34f * k), .42f to Color.White.copy(alpha = .05f * k), .7f to Color.Transparent, 1f to Color.White.copy(alpha = .16f * k)))
    },
)

/**
 * The tab bar's selection while a finger is down: clear glass over the tabs that bends the icon under it, as on iOS 26.
 * [press] 0..1 fades it in and swells it 5 %; at rest a quiet rim remains over the soft pill.
 */
fun Modifier.tabLens(tabs: LayerBackdrop, p: Palette, press: () -> Float): Modifier = controlLens(tabs, p, swell = .05f, press)

/**
 * The glass of a control in motion, after Liquid Glass UI (MIT, Bilal Abdullah Gürşen; GlassTabs, Switch, button
 * group): a clear lens over the control's own track that refracts it toward the rim and magnifies the middle up to
 * 12 %, so a label or icon swells as the lens passes. [glass] 0..1 (pressed or travelling) brings it in; at 0 the
 * lens retains a faint highlight over the selection. GPU only: shape, lens and scale are read in the draw phase.
 */
fun Modifier.controlLens(track: LayerBackdrop, p: Palette, swell: Float, glass: () -> Float,
                         shape: androidx.compose.ui.graphics.Shape = GlassCapsule): Modifier = drawBackdrop(
    backdrop = track,
    shape = { shape },
    effects = { val k = glass(); lens(10.dp.toPx() * k, 16.dp.toPx() * k, true, false) },
    highlight = { Highlight(alpha = .22f + .78f * glass()) },
    shadow = null,
    layerBlock = { val k = glass(); alpha = .22f + .78f * k; val s = 1f + swell * k; scaleX = s; scaleY = s },
    onDrawBackdrop = { draw -> val m = 1f + .12f * glass(); scale(m, m) { draw() } },
    onDrawSurface = { drawRect(p.tint.copy(alpha = .06f * glass())) },
)

/** The bead over a page's titles (GlassTitles): a clear rim at rest, a stronger lens while it travels over the letters. */
fun Modifier.beadGlass(words: LayerBackdrop, p: Palette, travel: () -> Float): Modifier = drawBackdrop(
    backdrop = words,
    shape = { GlassCapsule },
    effects = { val k = travel(); lens((9f + 9f * k).dp.toPx(), (14f + 26f * k).dp.toPx(), depthEffect = true) },
    highlight = { Highlight.Default.copy(width = 1.dp, alpha = if (p.dark) .8f else 1f) },
    shadow = { Shadow(radius = 12.dp, color = p.shadow.copy(alpha = p.shadow.alpha * .7f)) },
    layerBlock = { scaleY = 1f + .05f * travel() },
)

/**
 * The switch knob (Liquid Glass UI "Switch"; iOS 26): milky at rest, clear glass while it is held or crossing, so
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
