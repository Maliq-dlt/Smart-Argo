package id.smartagro.app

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
import com.kyant.backdrop.effects.vibrancy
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

fun Modifier.backdropSource(backdrop: LayerBackdrop?): Modifier = if (backdrop == null) this else layerBackdrop(backdrop)

/**
 * A floating glass capsule. [swell] (0..1, a finger on it) grows the glass 3.5 % and is the only motion the material
 * makes; it rides the caller's critically damped spring, so it settles without passing its size.
 */
fun Modifier.liquidCapsule(backdrop: Backdrop, p: Palette, shadow: Dp = 22.dp, swell: () -> Float = { 0f }): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { GlassCapsule },
    effects = {
        vibrancy()
        blur(6.dp.toPx())
        lens(14.dp.toPx(), 22.dp.toPx())
    },
    highlight = { Highlight.Default },
    shadow = { Shadow(radius = shadow, color = p.shadow) },
    layerBlock = { val s = 1f + .035f * swell(); scaleX = s; scaleY = s },
    onDrawSurface = { drawRect(p.bar.copy(alpha = if (p.dark) .6f else .5f)) },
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
