package id.smartagro.app

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import android.content.Context
import android.graphics.RuntimeShader
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.sin

/* The moments that make the app feel alive, each with a job: the zoom shows where a screen came from, the sky shows the
 * weather the pot is under, rolling digits show that a reading changed, and the context menu offers shortcuts in place. */

// ---------------------------------------------------------------- Zoom transition (iOS 18 navigation zoom)

val LocalSharedScope = staticCompositionLocalOf<SharedTransitionScope?> { null }
val LocalNavScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * The tile and the screen it opens share bounds, so the screen grows out of the tile and shrinks back into it. The
 * leaving content stays opaque until the arriving one has fully faded in over it, so the morph never shows a gap.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable fun Modifier.zoom(key: String): Modifier {
    val shared = LocalSharedScope.current ?: return this
    val nav = LocalNavScope.current ?: return this
    if (LocalReducedMotion.current) return this
    return with(shared) {
        this@zoom.sharedBounds(rememberSharedContentState("zoom-$key"), nav,
            enter = fadeIn(Motion.fade(220)), exit = fadeOut(tween(120, delayMillis = 240)),
            boundsTransform = { _, _ -> spring(dampingRatio = 1f, stiffness = 260f, visibilityThreshold = Rect.VisibilityThreshold) },
            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(26.dp)))
    }
}

// ---------------------------------------------------------------- Rolling digits

/** Text whose changed characters roll up or down inside a clipped slot with tabular spacing (Runmo × Animate Digits). */
@Composable fun RollingText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val tabular = remember(style) { style.copy(fontFeatureSettings = "tnum") }
    if (LocalReducedMotion.current) {
        Text(text, modifier, style = tabular, color = color, maxLines = 1, softWrap = false)
        return
    }
    Row(modifier.semantics(mergeDescendants = true) { }) {
        text.forEachIndexed { index, char ->
            // Keep units in the same slot when a reading crosses a power of ten.
            key(text.lastIndex - index) {
                AnimatedContent(
                    targetState = char,
                    modifier = Modifier.clipToBounds(),
                    transitionSpec = {
                        val up = targetState > initialState
                        val enter = slideInVertically(Motion.element()) { if (up) (it * .65f).toInt() else -(it * .65f).toInt() } +
                            fadeIn(tween(220, easing = Motion.Emphasized)) +
                            scaleIn(Motion.element(), initialScale = .94f)
                        val exit = slideOutVertically(Motion.element()) { if (up) -(it * .65f).toInt() else (it * .65f).toInt() } +
                            fadeOut(tween(140, easing = Motion.Emphasized)) +
                            scaleOut(Motion.element(), targetScale = .94f)
                        (enter togetherWith exit).using(SizeTransform(clip = true))
                    },
                    label = "Digit",
                ) { Text(it.toString(), style = tabular, color = color, maxLines = 1, softWrap = false) }
            }
        }
    }
}

/**
 * A page builds itself when it is opened (Maliq 24 Dec): 0 to 1 once per visit to the page, quick at first and soft at the end. Only what
 * is on the page grows; the page itself never slides or zooms, so it is easy on the eyes.
 */
@Composable internal fun rememberBuildUp(part: String, seconds: Float = 1f, version: Any = Unit): State<Float> {
    val still = !rememberFirst(part, version)
    val built = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(still) { if (still) built.snapTo(1f) else built.animateTo(1f, tween((seconds * 1000).toInt(), easing = Motion.Emphasized)) }
    return built.asState()
}

/** A number that counts up from zero when its page opens, or [along] with something else that fills (0..1); after that its digits roll from one reading to the next. */
@Composable internal fun CountingText(part: String, value: Double, style: TextStyle, color: Color, modifier: Modifier = Modifier, along: State<Float>? = null, format: (Double) -> String) {
    val built = along ?: rememberBuildUp(part)
    val counting by remember { derivedStateOf { built.value < 1f } }
    if (!counting) RollingText(format(value), style, color, modifier)
    else Text(format(value * built.value), modifier.clearAndSetSemantics { text = AnnotatedString(format(value)) }, style = style.copy(fontFeatureSettings = "tnum"), color = color, maxLines = 1, softWrap = false)
}

// ---------------------------------------------------------------- The sky over the pot

/**
 * Where the plant lives decides its backdrop: the forecast sky outdoors, the brand's moss indoors or without a site.
 * [light] is the light the plant stands in under that sky (multiplied over the render): a touch warm in sun, cooler and a
 * little dimmer under cloud and rain, amber at dawn and dusk, blue and dim at night.
 */
internal enum class Sky(val top: Color, val bottom: Color, val light: Color) {
    Day(Color(0xFF2F6FA8), Color(0xFF4F86BA), Color(0xFFFFFBF0)), Cloud(Color(0xFF55697C), Color(0xFF74889A), Color(0xFFE2E7EC)),
    Rain(Color(0xFF3F5163), Color(0xFF5E7083), Color(0xFFCDD6DF)), Dawn(Color(0xFFB5694B), Color(0xFF6F7FA6), Color(0xFFFFE6D3)),
    Dusk(Color(0xFF6E4A6E), Color(0xFFB0603F), Color(0xFFF4D9C6)), Night(Color(0xFF0F1B2D), Color(0xFF26405F), Color(0xFFA3B3CB)),
    Moss(Color(0xFF24472F), Color(0xFF3F6B3C), Color.White);
}
/** White text on every sky stays at or above 3.6:1 (large text needs 3:1); small text is kept off the sky. */
internal fun skyFor(hour: Int, condition: String?, outdoor: Boolean): Sky = when {
    !outdoor || condition == null -> Sky.Moss
    hour < 5 || hour >= 20 -> Sky.Night
    condition in listOf("hujan", "badai") -> Sky.Rain
    condition in listOf("berawan", "mendung") -> Sky.Cloud
    hour < 7 -> Sky.Dawn
    hour >= 17 -> Sky.Dusk
    else -> Sky.Day
}

internal val daySun = Color(0xFFFFF4C2)
internal val lowSun = Color(0xFFFFD2A6)
internal val nightMoon = Color(0xFFF3EFD9)

internal data class PlotSky(val top: Color, val bottom: Color, val daylight: Float)

internal fun plotSky(minute: Int): PlotSky {
    val m = Math.floorMod(minute, 1440)
    fun mix(a: Sky, b: Sky, start: Int, end: Int, daylight: Float): PlotSky {
        // Short eased shoulders keep even the steepest dawn channel within three steps per minute.
        val x = (m - start).toFloat() / (end - start)
        val t = when {
            x < .15f -> x * x / .3f
            x > .85f -> .85f - (1f - x) * (1f - x) / .3f
            else -> x - .075f
        } / .85f
        fun shade(a: Color, b: Color) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t,
            a.blue + (b.blue - a.blue) * t)
        return PlotSky(shade(a.top, b.top), shade(a.bottom, b.bottom), daylight)
    }
    val sun = ((minOf(m - 345, 1095 - m) + 45) / 90f).coerceIn(0f, 1f)
    return when (m) {
        in 270..344 -> mix(Sky.Night, Sky.Dawn, 270, 345, sun)
        in 345..419 -> mix(Sky.Dawn, Sky.Day, 345, 420, sun)
        in 420..989 -> PlotSky(Sky.Day.top, Sky.Day.bottom, 1f)
        in 990..1094 -> mix(Sky.Day, Sky.Dusk, 990, 1095, sun)
        in 1095..1169 -> mix(Sky.Dusk, Sky.Night, 1095, 1170, sun)
        else -> PlotSky(Sky.Night.top, Sky.Night.bottom, 0f)
    }
}

/**
 * A quiet, living backdrop. The only motion is clouds drifting across in about two minutes; nothing blinks, pulses or
 * falls (the owner's rule against motion sickness, and HIG motion: purposeful, never distracting). With animations
 * turned off in the system the clouds hold still, since Compose follows the animator duration scale.
 */
@Composable internal fun SkyBackdrop(sky: Sky, condition: String?, modifier: Modifier = Modifier) {
    val cloudy = sky == Sky.Cloud || sky == Sky.Rain || condition == "berawan"
    // Read in the draw phase only: the clouds redraw each frame without recomposing the stage.
    val drift = if (cloudy) rememberInfiniteTransition(label = "Langit")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(120_000, easing = LinearEasing)), label = "Awan") else null
    Canvas(modifier) {
        drawRect(Brush.verticalGradient(listOf(sky.top, sky.bottom)))
        when (sky) {
            Sky.Night -> { stars(); moon() }
            Sky.Day, Sky.Dawn, Sky.Dusk -> sun(if (sky == Sky.Day) daySun else lowSun)
            Sky.Moss -> glow()
            else -> Unit
        }
        if (drift != null) clouds(drift.value, if (sky == Sky.Rain) .3f else .45f)
        if (sky == Sky.Rain) rain()
    }
}
/**
 * The clear sky at [minute] of the day, for hours whose weather is not known: colour, stars and the sun or moon on one
 * arc all follow the hour. Drawn from state, so moving through the day never recomposes.
 */
@Composable internal fun HourSky(minute: () -> Int, modifier: Modifier = Modifier) = Canvas(modifier) {
    val m = Math.floorMod(minute(), 1440)
    val sky = plotSky(m)
    drawRect(Brush.verticalGradient(listOf(sky.top, sky.bottom)))
    val night = 1f - sky.daylight
    fun arc(from: Int, span: Int): Offset {
        val t = Math.floorMod(m - from, 1440) / span.toFloat()
        return Offset(size.width * (.1f + .8f * t), size.height * (.46f - .28f * kotlin.math.sin(t * Math.PI).toFloat()))
    }
    if (night > 0f) { stars(night); if (m !in 345..1094) moon(arc(1095, 690)) }
    if (m in 345..1095) sun(androidx.compose.ui.graphics.lerp(lowSun, daySun, sky.daylight), arc(345, 750), sky.daylight)
}

/**
 * The weather in words over the stage: a small dark-glass capsule, so its white text keeps its contrast on every sky
 * (small text never sits on the bare sky). It names what the sky and the plant's light already show.
 */
@Composable internal fun WeatherPill(condition: String, tempC: Double?, night: Boolean, modifier: Modifier = Modifier) {
    val text = listOfNotNull(conditionLabel(condition), tempC?.let { "${kotlin.math.round(it).toInt()}°" }).joinToString(" · ")
    Row(modifier.clip(CircleShape).background(Color.Black.copy(alpha = .3f)).padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
        .semantics { contentDescription = "Cuaca: $text" }, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon(if (night && condition == "cerah") PhosphorPaths.Moon else conditionIcon(condition)), null, Modifier.size(18.dp), tint = Color.White)
        // At very large text the words would cover the pot; the glyph stays and the words are in the sheet it opens.
        if (!largeText()) Text(text, style = T.subhead.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = Color.White, maxLines = 1)
    }
}

private fun DrawScope.sun(color: Color, c: Offset = Offset(size.width * .82f, size.height * .2f), alpha: Float = 1f) {
    drawCircle(Brush.radialGradient(listOf(color.copy(alpha = .5f), Color.Transparent), c, size.minDimension * .44f), size.minDimension, c, alpha)
    drawCircle(color, size.minDimension * .075f, c, alpha)
}
private fun DrawScope.moon(c: Offset = Offset(size.width * .8f, size.height * .22f)) {
    val r = size.minDimension * .07f
    drawCircle(Brush.radialGradient(listOf(nightMoon.copy(alpha = .34f), Color.Transparent), c, r * 3.4f), r * 3.4f, c)
    drawCircle(nightMoon, r, c)
}
private fun DrawScope.stars(strength: Float = 1f) {
    for (i in 0 until 26) {
        val x = ((i * 73 + 17) % 100) / 100f * size.width
        val y = ((i * 41 + 9) % 60) / 100f * size.height
        val a = (if (i % 3 == 0) .7f else .45f) * strength
        drawCircle(Color.White.copy(alpha = a), if (i % 5 == 0) 1.8f * density else 1.1f * density, Offset(x, y))
    }
}
private fun DrawScope.glow() {
    val c = Offset(size.width * .72f, size.height * .28f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFC3DF95).copy(alpha = .22f), Color.Transparent), c, size.minDimension * .7f), size.minDimension, c)
}
private val cloudShape = androidx.compose.ui.graphics.Path()
private fun DrawScope.clouds(drift: Float, alpha: Float) {
    listOf(Triple(.15f, .2f, 1f), Triple(.62f, .1f, .8f), Triple(.9f, .34f, .65f)).forEachIndexed { i, (x0, y, scale) ->
        val w = size.width * .42f * scale
        val x = ((x0 + drift * (1f + i * .35f)) % 1.4f - .2f) * size.width
        val cy = size.height * y + w * .2f
        // One outline: overlapping translucent circles would show every seam.
        cloudShape.rewind()
        fun puff(cx: Float, at: Float, r: Float) = cloudShape.addOval(androidx.compose.ui.geometry.Rect(Offset(cx, at), r))
        puff(x + w * .08f, cy + w * .04f, w * .13f)
        puff(x + w * .26f, cy - w * .05f, w * .2f)
        puff(x + w * .46f, cy + w * .02f, w * .14f)
        cloudShape.addRoundRect(androidx.compose.ui.geometry.RoundRect(x - w * .1f, cy + w * .01f, x + w * .66f, cy + w * .17f,
            androidx.compose.ui.geometry.CornerRadius(w * .08f)))
        drawPath(cloudShape, Color.White, alpha = alpha * .8f)
    }
}
private fun DrawScope.rain() {
    for (i in 0 until 28) {
        val x = ((i * 37 + 11) % 100) / 100f * size.width
        val y = ((i * 53) % 100) / 100f * size.height
        drawLine(Color.White.copy(alpha = .22f), Offset(x, y), Offset(x - 3f * density, y + 12f * density), 1.2f * density, StrokeCap.Round)
    }
}

// ---------------------------------------------------------------- Context menu

private object WindowOrigin : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize,
                                   layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize) = IntOffset.Zero
}
data class MenuAction(val label: String, val path: String, val destructive: Boolean = false, val run: () -> Unit)

/**
 * The iOS context menu: on long press the item lifts above a blurred, dimmed screen and a short list of actions appears
 * next to it. Tap outside or press back to close (HIG context menus: a preview that clarifies the target).
 */
@Composable fun ContextMenu(anchor: Rect, onDismiss: () -> Unit, actions: List<MenuAction>, preview: @Composable () -> Unit) {
    val p = palette
    val density = LocalDensity.current
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, Springs.smooth()) }
    // Positioned at the window origin so the anchor's window bounds place the lifted preview over the real item.
    Popup(popupPositionProvider = WindowOrigin, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss)) {
            val haze = LocalShellHaze.current
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value.coerceIn(0f, 1f) }
                .then(if (haze != null) Modifier.hazeEffect(haze, HazeStyle(Color.Black.copy(alpha = .25f), listOf(HazeTint(Color.Black.copy(alpha = .18f))), 18.dp, 0f)) { inputScale = HazeInputScale.Fixed(.5f) }
                    else Modifier.background(Color.Black.copy(alpha = .4f))))
            val (x, y) = with(density) { anchor.left.toDp() to anchor.top.toDp() }
            val (w, h) = with(density) { anchor.width.toDp() to anchor.height.toDp() }
            Box(Modifier.offset { IntOffset(anchor.left.toInt(), anchor.top.toInt()) }.size(w, h)
                .graphicsLayer { val s = 1f + .04f * shown.value; scaleX = s; scaleY = s }) { preview() }
            Column(Modifier.offset(x = x.coerceAtMost(with(density) { anchor.right.toDp() } - 250.dp).coerceAtLeast(16.dp), y = y + h + 12.dp)
                .width(250.dp).graphicsLayer { alpha = shown.value.coerceIn(0f, 1f); val s = .85f + .15f * shown.value; scaleX = s; scaleY = s; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
                .shadow(24.dp, RoundedCornerShape(18.dp)).clip(RoundedCornerShape(18.dp)).background(if (p.dark) p.raised else p.cell.copy(alpha = .97f))) {
                actions.forEachIndexed { i, action ->
                    if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.separator))
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onDismiss(); action.run() }.padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(action.label, Modifier.weight(1f), style = T.body, color = if (action.destructive) p.warn else p.ink)
                        Icon(icon(action.path), null, Modifier.size(20.dp), tint = if (action.destructive) p.warn else p.ink)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Reduced motion

internal fun reducedMotionEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)
