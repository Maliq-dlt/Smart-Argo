package id.smartagro.app

import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.min
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.abs
import kotlin.math.PI
import androidx.compose.ui.draw.drawWithContent

/* Smart Agro's Apple-style kit. Navigation and controls keep iOS sizes, placement and behavior; identity lives in the
 * Sage palette, Fraunces titles and the plant content (HIG branding: restyled components keep familiar behavior). */

/** Room the floating tab bar takes at the bottom, so lists can scroll their last row above it. */
val LocalBottomClearance = staticCompositionLocalOf { 0.dp }
/** At large type the list has a shorter viewport instead of scrolling through the mascot. */
internal val LocalReadingInset = staticCompositionLocalOf { 0.dp }
internal val LocalIslandVisible = staticCompositionLocalOf { false }
/** Set by a screen whose top is an image (the plant stage) so the shell draws light status bar icons over it. */
val LocalStatusOverMedia = staticCompositionLocalOf<MutableState<Boolean>> { mutableStateOf(false) }
/** The shell's blur source; bars sample the content behind them. Null in tests and previews: bars fall back to a tint. */
val LocalShellHaze = staticCompositionLocalOf<HazeState?> { null }

/** The page is lighter at the top than [Palette.canvas]; glass up there must start from the colour that is really behind it. */
private val Palette.barGround: Color get() = if (sheet) canvas else lerp(if (dark) page.darkTop else page.top, pageBottom, .055f)
private fun glass(p: Palette, ground: Color = p.canvas) = HazeStyle(backgroundColor = ground, tints = listOf(HazeTint(p.bar)), blurRadius = 24.dp, noiseFactor = 0f)
private fun Modifier.glassOver(state: HazeState?, p: Palette): Modifier =
    // Half-resolution input: a 24 dp frost looks the same, and the GPU blurs a quarter of the pixels each frame.
    if (state == null) background(p.bar.copy(alpha = .96f)) else hazeEffect(state, glass(p)) { inputScale = HazeInputScale.Fixed(.5f) }
/**
 * The soft scroll edge: the page's colour fades out toward the bottom, reaching [below] past the bar, so the inline title
 * stands on a calm ground and no line cuts the content.
 */
private fun Modifier.edgeFade(p: Palette, below: Dp): Modifier = layout { measurable, constraints ->
    val extra = below.roundToPx()
    val placeable = measurable.measure(constraints.copy(minHeight = constraints.maxHeight + extra, maxHeight = constraints.maxHeight + extra))
    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
}.then(
    // No frost: the words dissolve into the page's own colour, and only the buttons up there are glass.
    Modifier.background(Brush.verticalGradient(0f to p.barGround, .5f to p.barGround, .74f to p.barGround.copy(alpha = .9f), 1f to p.barGround.copy(alpha = 0f)))
)

/** True inside a navigation bar that floats its buttons as glass (TitledScreen, Detail over the stage). */
val LocalBarGlass = staticCompositionLocalOf { false }

/** A control floating over media: the bar tint is drawn under the blur too, because the plant stage is not a blur source
 *  of the shell and the effect alone would leave the green label on the dark green sky. */
internal fun Modifier.floatingGlass(state: HazeState?, p: Palette, shape: androidx.compose.ui.graphics.Shape): Modifier =
    background(p.bar, shape).glassOver(state, p).border(.75.dp, p.barEdge, shape)

/**
 * The surface of a bar button floating over content. Where the screen offers what lies under it (LocalFloatingBackdrop:
 * Detail's sky, plant and list) it is lensed Liquid Glass that bends that scene and swells softly under a finger
 * (Liquid Glass UI's GlassButton, MIT); everywhere else, and before Android 12, the frosted Haze capsule.
 */
@Composable private fun Modifier.floatingSurface(shape: androidx.compose.ui.graphics.Shape, pressed: Boolean, haze: HazeState?): Modifier {
    val p = palette
    val backdrop = LocalFloatingBackdrop.current ?: return clip(shape).floatingGlass(haze, p, shape)
    val still = LocalReducedMotion.current
    val swell = animateFloatAsState(if (pressed && !still) 1f else 0f, Motion.liquid(), label = "Kaca tombol")
    return liquidCapsule(backdrop, p, shadow = 10.dp) { swell.value }
}

/** Text that grows with the system size up to [cap]; for bar labels that cannot reflow, like iOS (HIG large content). */
@Composable internal fun capped(size: Int, cap: Float = 1.35f) = with(LocalDensity.current) { (size * min(fontScale, cap) / fontScale).sp }

/** The system text is at 150 % or more: rows stack their detail under the title (as iOS does at accessibility sizes). */
@Composable internal fun largeText() = LocalDensity.current.fontScale >= 1.5f

// ---------------------------------------------------------------- Navigation

/**
 * The iOS navigation stack: a pushed screen slides in from the trailing edge on the screen spring while the old one
 * drifts 30 % the other way. Both stay fully opaque, so no frame shows the canvas through a half-faded screen; a pop
 * reverses it with the leaving screen on top. Reduced motion turns it into a short cross-fade.
 */
fun <S> AnimatedContentTransitionScope<S>.stack(forward: Boolean, reduced: Boolean = false): ContentTransform {
    if (reduced) return calm()
    val push = spring(dampingRatio = 1f, stiffness = 260f, visibilityThreshold = IntOffset.VisibilityThreshold)
    return if (forward) slideInHorizontally(push) { it } togetherWith slideOutHorizontally(push) { -it * 3 / 10 }
    else (slideInHorizontally(push) { -it * 3 / 10 } togetherWith slideOutHorizontally(push) { it }).apply { targetContentZIndex = -1f }
}

/** A cross-fade without a gap: the old layer stays fully drawn until the new one is opaque on top of it. */
fun <S> AnimatedContentTransitionScope<S>.calm(ms: Int = Motion.REDUCED_FADE): ContentTransform =
    fadeIn(tween(ms, easing = Motion.Emphasized)) togetherWith ExitTransition.KeepUntilTransitionsFinished

/**
 * A navigation bar: back button with the previous screen's name, an inline title that appears once the large title
 * has scrolled away, and trailing actions. Glass only when content is under it (HIG materials: navigation layer only).
 */
@Composable fun NavBar(title: String, glass: Float, modifier: Modifier = Modifier, titleAlpha: Float = glass, back: String? = null,
                       onBack: (() -> Unit)? = null, haze: HazeState? = null, floating: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) {
    val p = palette
    val progress = titleAlpha
    Box(modifier.fillMaxWidth()) {
        // No glass while nothing is under the bar: a transparent layer would still blur every frame.
        if (glass > .01f) Box(Modifier.matchParentSize().graphicsLayer { alpha = glass }.edgeFade(p, 24.dp))
        Box(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 52.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
            if (progress > .01f) {
                val titleSpace = Modifier.padding(start = if (back != null) 128.dp else 64.dp, end = 64.dp)
                Text(title, titleSpace.graphicsLayer { alpha = progress },
                    style = T.headline.copy(fontSize = capped(17)),
                    color = p.ink, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box { if (back != null && onBack != null) BackButton(back, onBack, floating) }
                Spacer(Modifier.weight(1f))
                CompositionLocalProvider(LocalBarGlass provides floating) {
                    Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = actions)
                }
            }
        }
    }
}

/**
 * Back with the previous screen's name. [floating] puts it on a glass capsule so it stays readable over the plant stage
 * (HIG Liquid Glass: controls float above content); at large text sizes the label gives way to the chevron alone.
 */
@Composable fun BackButton(label: String, onClick: () -> Unit, floating: Boolean = false, spoken: String = label) {
    val p = palette
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haze = LocalShellHaze.current
    val context = LocalContext.current
    val roomy = LocalDensity.current.fontScale <= 1.6f
    val lensed = floating && LocalFloatingBackdrop.current != null
    Row(Modifier.heightIn(min = 48.dp).clickable(source, null, role = Role.Button) { UiSounds.play(context, UiSounds.Cue.Close); onClick() }
        .graphicsLayer { alpha = if (pressed && !lensed) .45f else 1f }.semantics(mergeDescendants = true) { contentDescription = "Kembali ke $spoken" },
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.padding(start = 4.dp).heightIn(min = 36.dp)
            .then(if (floating) Modifier.floatingSurface(RoundedCornerShape(50), pressed, haze) else Modifier.clip(RoundedCornerShape(50)))
            .padding(start = 4.dp, end = if (roomy) 12.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon(PhosphorPaths.CaretLeftBold), null, Modifier.padding(start = 2.dp).size(22.dp), tint = p.tint)
            if (roomy) Text(label, style = T.body.copy(fontSize = capped(17)), color = p.tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A round toolbar button (icon only) with a spoken label and a 48 dp target. */
@Composable fun BarButton(path: String, label: String, onClick: () -> Unit, enabled: Boolean = true, floating: Boolean = LocalBarGlass.current) {
    val p = palette
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val haze = LocalShellHaze.current
    val lensed = floating && LocalFloatingBackdrop.current != null
    Box(Modifier.size(48.dp).clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (floating) 38.dp else 34.dp).then(if (floating) Modifier.floatingSurface(CircleShape, pressed, haze) else Modifier.clip(CircleShape))
            .background(if (pressed && !lensed) p.separator else if (floating) Color.Transparent else p.fill, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon(path), null, Modifier.size(19.dp), tint = if (enabled) p.tint else p.tertiary)
        }
    }
}

/**
 * The standard screen: a large Fraunces title that scrolls with the content and hands over to the inline title in a
 * glass bar (HIG: large titles on top-level screens; the bar becomes opaque-glass once content scrolls under it).
 * Set [large] false for detail screens that show the title only in the bar.
 */
@Composable fun TitledScreen(title: String, modifier: Modifier = Modifier, subtitle: String? = null, large: Boolean = true,
                             back: String? = null, onBack: (() -> Unit)? = null, state: LazyListState = rememberLazyListState(),
                             accessory: (@Composable () -> Unit)? = null, leading: (@Composable () -> Unit)? = null, heading: (@Composable () -> Unit)? = null,
                             actions: @Composable RowScope.() -> Unit = {}, listModifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    val p = palette
    val haze = remember { HazeState() }
    var titleHeight by remember { mutableIntStateOf(1) }
    val scroll by remember(state, large) { derivedStateOf {
        if (!large || state.firstVisibleItemIndex > 0) 1f
        else (state.firstVisibleItemScrollOffset.toFloat() / titleHeight.coerceAtLeast(1)).coerceIn(0f, 1f)
    } }
    val titleIn = ((scroll - .48f) / .52f).coerceIn(0f, 1f)
    val glassIn = (scroll * 2f).coerceAtMost(1f)
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // The list is also what the bar's glass buttons bend (Android 13+), as on iOS 26 where bar buttons are glass.
    val under = rememberShellBackdrop(p.canvas)
    Box(modifier.fillMaxSize().page(p)) {
        LazyColumn(listModifier.fillMaxSize().padding(bottom = LocalReadingInset.current).backdropSource(under).hazeSource(haze), state = state,
            contentPadding = PaddingValues(top = top + 52.dp, bottom = LocalBottomClearance.current + 24.dp)) {
            if (large) item(key = "large-title") {
                Column(Modifier.fillMaxWidth().onSizeChanged { titleHeight = it.height }.padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 14.dp)) {
                    // A flow, not a row: at large text sizes the accessory moves under the title instead of squeezing it
                    // until a word breaks in the middle ("Tanama / n saya").
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        leading?.let { Box(Modifier.align(Alignment.CenterVertically)) { it() } }
                        if (heading != null) heading() else Text(title, style = T.largeTitle, color = p.ink, modifier = Modifier.align(Alignment.CenterVertically).semantics { heading() })
                        accessory?.let { Box(Modifier.align(Alignment.CenterVertically)) { it() } }
                    }
                    subtitle?.let { Text(it, style = T.subhead, color = p.secondary, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            content()
        }
        // The glass follows any scroll; the inline title waits until the large title has gone.
        CompositionLocalProvider(LocalFloatingBackdrop provides under) {
            NavBar(title, glassIn, Modifier.align(Alignment.TopCenter), titleIn, back, onBack, haze, floating = true, actions = actions)
        }
    }
}

data class TabItem(val label: String, val path: String, val selectedPath: String)

/**
 * Floating Liquid Glass tab bar: a frosted capsule over Haze (the base) with glass accents: a bright rim that is
 * brightest along the top, and a lens that glides to the chosen tab. The lens's leading edge moves first and its
 * trailing edge follows, so it stretches a little on the way and settles exactly on one tab: both edges ride critically
 * damped springs, so neither passes its place. Filled active icons, tick haptics; with reduced motion the lens jumps.
 */
@Composable fun GlassTabBar(items: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
                            onAdd: ((site: Boolean) -> Unit)? = null) {
    val p = palette
    val haptics = rememberHaptics()
    val shape = RoundedCornerShape(50)
    val still = LocalReducedMotion.current
    val start = remember { Animatable(selected.toFloat()) }
    val end = remember { Animatable(selected + 1f) }
    LaunchedEffect(selected) {
        val right = selected > start.value
        if (still) { start.snapTo(selected.toFloat()); end.snapTo(selected + 1f); return@LaunchedEffect }
        launch { start.animateTo(selected.toFloat(), spring(1f, if (right) 240f else 620f)) }
        launch { end.animateTo(selected + 1f, spring(1f, if (right) 620f else 240f)) }
    }
    val barSheen = if (p.dark) listOf(Color.White.copy(alpha = .11f), Color.Transparent) else listOf(Color.White.copy(alpha = .58f), Color.Transparent)
    val rim = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (p.dark) .30f else .95f), p.barEdge, p.barEdge))
    // On clear glass the chosen tab is a solid piece: the one thing on the bar that must be read at a glance.
    val solid = LocalShellBackdrop.current != null
    val lensTop = if (solid) (if (p.dark) p.tint.copy(alpha = .26f).compositeOver(p.canvas) else Color.White) else if (p.dark) p.tint.copy(alpha = .24f) else Color.White.copy(alpha = .82f)
    val lensBottom = if (solid) (if (p.dark) p.tint.copy(alpha = .18f).compositeOver(p.canvas) else lerp(Color.White, p.soft, .35f)) else if (p.dark) p.tint.copy(alpha = .11f) else p.soft.copy(alpha = .62f)
    val lensRim = if (p.dark) Color.White.copy(alpha = .18f) else Color.White.copy(alpha = .92f)
    // Liquid Glass (LiquidGlass.kt) where the shell offers a backdrop; the frosted Haze capsule everywhere else.
    val backdrop = LocalShellBackdrop.current
    val tabsBackdrop = if (backdrop != null) rememberLayerBackdrop() else null
    // A finger on the bar: the glass swells a little and the selection turns into a lens over the icons.
    val press = remember { Animatable(0f) }
    var down by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(down, still) {
        if (down && backdrop != null) UiSounds.play(context, UiSounds.Cue.Press) // the lens appearing has its own small sound
        if (still) press.snapTo(0f) else press.animateTo(if (down) 1f else 0f, spring(1f, if (down) 700f else 420f))
    }
    val haze = LocalShellHaze.current
    fun Modifier.glassChrome(): Modifier =
        if (backdrop != null) liquidCapsule(backdrop, p) { press.value }.clip(shape)
        else shadow(22.dp, shape, ambientColor = p.shadow, spotColor = p.shadow).clip(shape).glassOver(haze, p)
            .background(Brush.verticalGradient(barSheen)).border(.75.dp, rim, shape)
    val last = items.size.toFloat()
    // The capsule, and with [onAdd] a round glass + beside it: the one action that belongs to no tab sits apart.
    Row(modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp).widthIn(max = 440.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    val now by rememberUpdatedState(selected)
    val choose by rememberUpdatedState(onSelect)
    val hands = rememberCoroutineScope()
    var finger by remember { mutableFloatStateOf(0f) }
    Box(Modifier.weight(1f).glassChrome()
        // The light under the finger.
        .drawBehind {
            val k = press.value
            if (k > 0f) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = (if (p.dark) .28f else .75f) * k), Color.Transparent), Offset(finger, size.height / 2), size.height * 1.15f), size.height * 1.15f, Offset(finger, size.height / 2))
        }
        // Watches the finger without taking it, so the tabs below still get the tap; once it slides, the pill goes with it.
        .pointerInput(items.size) { awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            finger = first.position.x; down = true
            var sliding = false
            var at = 0f
            fun to(x: Float) { hands.launch { start.animateTo(x, spring(1f, 900f)) }; hands.launch { end.animateTo(x + 1f, spring(1f, 900f)) } }
            try {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                    finger = c.position.x
                    if (!sliding && abs(c.position.x - first.position.x) > viewConfiguration.touchSlop * 1.5f) sliding = true
                    if (sliding) {
                        at = (c.position.x / size.width * items.size - .5f).coerceIn(0f, items.size - 1f)
                        c.consume()
                        if (c.pressed) to(at)
                    }
                    if (!c.pressed) {
                        if (sliding) { val chosen = at.roundToInt(); if (chosen == now) to(chosen.toFloat()) else { haptics.tick(); choose(chosen) } }
                        break
                    }
                }
            } finally { down = false }
        } }
        .padding(4.dp)) {
    Row(Modifier.fillMaxWidth().backdropSource(tabsBackdrop)
        .drawWithCache {
            val w = size.width / items.size
            val cr = CornerRadius(size.height / 2)
            val lens = Brush.verticalGradient(listOf(lensTop, lensBottom))
            val rimStroke = Stroke(1.dp.toPx())
            val edgeStroke = Stroke(.65.dp.toPx())
            val inset = 2.dp.toPx()
            onDrawBehind {
                val left = w * start.value.coerceIn(0f, last - 1f)
                val width = w * end.value.coerceIn(1f, last) - left
                drawRoundRect(lens, Offset(left, 0f), Size(width, size.height), cr)
                drawRoundRect(lensRim, Offset(left + .6f, .6f), Size(width - 1.2f, size.height - 1.2f), cr, style = rimStroke)
                drawRoundRect(p.tint.copy(alpha = if (p.dark) .28f else .14f), Offset(left + inset, inset),
                    Size(width - 2 * inset, size.height - 2 * inset), CornerRadius(cr.x - inset), style = edgeStroke)
            }
        }.selectableGroup()) {
        items.forEachIndexed { index, item ->
            val on = index == selected
            val tint by animateColorAsState(if (on) p.tint else if (solid) p.ink else p.secondary, Springs.smooth(), label = "Warna tab")
            Column(Modifier.weight(1f).heightIn(min = 54.dp).clip(shape)
                .selectable(on, interactionSource = null, indication = null, role = Role.Tab) { if (!on) haptics.tick(); onSelect(index) }
                .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(icon(if (on) item.selectedPath else item.path), null, Modifier.size(24.dp), tint = tint)
                Text(item.label, style = T.caption.copy(fontSize = capped(11, 1.3f), lineHeight = capped(13, 1.3f)), color = tint, maxLines = 1, softWrap = false)
            }
        }
    }
    // The lens rides the same two edges as the pill, drawn above the tabs so it can bend them; it takes no touches.
    if (tabsBackdrop != null) Box(Modifier.matchParentSize()) {
        Box(Modifier.layout { measurable, constraints ->
            val w = constraints.maxWidth / last
            val left = w * start.value.coerceIn(0f, last - 1f)
            val width = (w * end.value.coerceIn(1f, last) - left).roundToInt().coerceAtLeast(1)
            val placeable = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
            layout(width, constraints.maxHeight) { placeable.place(left.roundToInt(), 0) }
        }.tabLens(tabsBackdrop, p) {
            // Also while gliding to a new tab (Liquid Glass UI's GlassTabs): the lens magnifies each icon it passes.
            val travel = (abs(start.value - selected) + abs(end.value - (selected + 1))) * 1.5f
            max(press.value, travel).coerceIn(0f, 1f)
        })
    }
    }
    if (onAdd != null) {
        var expanded by remember { mutableStateOf(false) }
        TanePopup("Tambah", expanded, { expanded = false }, Opening.Throw, end = true, trigger = {
            Box(Modifier.size(62.dp).glassChrome().clickable(role = Role.Button) {
                expanded = true
            }, contentAlignment = Alignment.Center) {
                if (!expanded || still) Icon(icon(PhosphorPaths.PlusBold), "Tambah", Modifier.size(22.dp), tint = p.tint)
            }
        }) { progress ->
            Column(Modifier.verticalScroll(rememberScrollState()).graphicsLayer {
                alpha = progress()
                scaleX = 1.2f - .2f * alpha
                scaleY = scaleX
            }) {
                Cell("Siapkan pot", subtitle = "Lokasi atau zona baru untuk tanaman", glyph = PhosphorPaths.Plant,
                    onClick = { if (expanded) { expanded = false; onAdd(true) } })
                Cell("Pasang perangkat", subtitle = "Hubungkan pot Tane dengan kode QR", glyph = PhosphorPaths.QrCode,
                    onClick = { if (expanded) { expanded = false; onAdd(false) } })
            }
        }
    }
    }
}

// ---------------------------------------------------------------- Lists

/** A section title in Title 3; HIG section headers without the small all-caps eyebrow this product avoids. */
@Composable fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.arrive().fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 22.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f).semantics { heading() }, style = T.title3, color = palette.ink)
        trailing()
    }
}

/** An inset grouped list: rows on one rounded cell with hairlines between them, indented to the text (HIG lists). */
@Composable fun Group(modifier: Modifier = Modifier, footer: String? = null, inset: Dp = 16.dp, content: @Composable () -> Unit) {
    val p = palette
    // Filled during placement and read while drawing, which always follows layout; not state, so layout never recomposes.
    val edges = remember { arrayListOf<Int>() }
    // On a page the rows lie straight on the ground, in line with the titles; on a sheet they keep their own piece of paper.
    Column(modifier.arrive().fillMaxWidth().padding(horizontal = if (p.sheet) 16.dp else 4.dp)) {
        Layout(content, Modifier.fillMaxWidth().then(if (p.sheet) Modifier.clip(RoundedCornerShape(22.dp)).background(p.cell) else Modifier).drawBehind {
            val x = if (p.sheet) inset.toPx() else 16.dp.toPx()
            for (edge in edges) drawLine(p.separator, Offset(x, edge.toFloat()), Offset(size.width - if (p.sheet) 0f else x, edge.toFloat()), 1f)
        }) { measurables, constraints ->
            val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
            val height = placeables.sumOf { it.height }
            layout(constraints.maxWidth, height) {
                edges.clear()
                var y = 0
                placeables.forEachIndexed { i, placeable ->
                    if (i > 0) edges.add(y)
                    placeable.placeRelative(0, y); y += placeable.height
                }
            }
        }
        footer?.let { Text(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), style = T.footnote, color = p.secondary) }
    }
}

/** The leading symbol of a row: plain ink, no coloured square. Only a warning or a deletion has its own colour. */
@Composable fun Glyph(path: String, color: Color = palette.ink, modifier: Modifier = Modifier) {
    Box(modifier.size(30.dp), contentAlignment = Alignment.Center) { Icon(icon(path), null, Modifier.size(24.dp), tint = color) }
}

/** A list row. With [onClick] it highlights on press and shows a chevron (HIG: feedback on selection, disclosure). */
@Composable fun Cell(title: String, modifier: Modifier = Modifier, subtitle: String? = null, value: String? = null,
                     glyph: String? = null, glyphColor: Color = palette.ink, destructive: Boolean = false, chevron: Boolean = true,
                     enabled: Boolean = true, onClick: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null,
                     leading: (@Composable () -> Unit)? = null) {
    val p = palette
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val stacked = largeText()
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).background(if (pressed) p.pressed else Color.Transparent)
        .then(if (onClick != null) Modifier.clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick) else Modifier)
        .padding(horizontal = 16.dp, vertical = 11.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        glyph?.let { Glyph(it, if (destructive) p.warn else glyphColor) }
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = T.body, color = when { destructive -> p.warn; enabled -> p.ink; else -> p.tertiary })
            subtitle?.let { Text(it, style = T.subhead, color = p.secondary, modifier = Modifier.padding(top = 2.dp)) }
            if (stacked) value?.let { Text(it, style = T.subhead, color = p.secondary, modifier = Modifier.padding(top = 2.dp)) }
        }
        if (!stacked) value?.let { Text(it, style = T.body, color = p.secondary, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 180.dp)) }
        trailing?.invoke()
        if (onClick != null && chevron && !destructive) Icon(icon(PhosphorPaths.CaretRightBold), null, Modifier.size(14.dp), tint = p.tertiary)
    }
}

/** A row whose whole width toggles the switch, with the switch role for TalkBack. */
@Composable fun ToggleCell(title: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier,
                           subtitle: String? = null, glyph: String? = null, glyphColor: Color = palette.ink, enabled: Boolean = true) {
    val p = palette
    val haptics = rememberHaptics()
    val context = androidx.compose.ui.platform.LocalContext.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, source, androidx.compose.foundation.LocalIndication.current, enabled = enabled, role = Role.Switch) { haptics.tick(); UiSounds.play(context, UiSounds.Cue.Press); onChange(it) }
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        glyph?.let { Glyph(it, glyphColor) }
        Column(Modifier.weight(1f)) {
            Text(title, style = T.body, color = if (enabled) p.ink else p.tertiary)
            subtitle?.let { Text(it, style = T.subhead, color = p.secondary, modifier = Modifier.padding(top = 2.dp)) }
        }
        AgroSwitch(checked, pressed = pressed && enabled)
    }
}

/**
 * The iOS 26 switch (51 x 31), after Liquid Glass UI's Switch (MIT): the track fills with the tint; while the row is
 * held or the knob is crossing, the knob swells into a wide capsule of clear glass that bends the track's colour,
 * then settles white. Before Android 13 and in tests the knob makes the same swell in white. Every moving value is
 * read in layout or draw, so a toggle never recomposes. Visual only; the row toggles.
 */
@Composable fun AgroSwitch(checked: Boolean, modifier: Modifier = Modifier, pressed: Boolean = false) {
    val p = palette
    val still = LocalReducedMotion.current
    val at = animateFloatAsState(if (checked) 1f else 0f, if (still) snap() else Motion.liquid(), label = "Sakelar")
    val hold = animateFloatAsState(if (pressed && !still) 1f else 0f, Motion.liquid(), label = "Sakelar ditahan")
    // Glass while held or between the ends: sin(pi x) is 0 at either end and 1 halfway.
    val glass = { max(hold.value, sin(PI.toFloat() * at.value.coerceIn(0f, 1f))).coerceIn(0f, 1f) }
    val track = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val knob = RoundedCornerShape(50)
    Box(modifier.size(51.dp, 31.dp)) {
        Canvas(Modifier.matchParentSize().backdropSource(track)) {
            drawRoundRect(lerp(p.separator, if (p.dark) LightPalette.pot else p.tint, at.value.coerceIn(0f, 1f)), cornerRadius = CornerRadius(size.height / 2))
        }
        Box(Modifier.layout { measurable, constraints ->
            val r = 13.5.dp.toPx()
            val g = glass()
            val w = (2 * r * (1f + .55f * g)).roundToInt()
            val h = (2 * r * (1f + .1f * g)).roundToInt()
            val x = 2.dp.toPx() + r + (constraints.maxWidth - 4.dp.toPx() - 2 * r) * at.value
            val placeable = measurable.measure(Constraints.fixed(w, h))
            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place((x - w / 2f).roundToInt(), ((constraints.maxHeight - h) / 2f).roundToInt()) }
        }.then(if (track != null) Modifier.knobGlass(track, p, glass) else Modifier.shadow(2.dp, knob).background(Color.White, knob)))
    }
}

// ---------------------------------------------------------------- Controls

/**
 * The segmented control, after Liquid Glass UI's GlassTabs and button group (MIT): one body of glass whose raised
 * thumb glides to the chosen segment; while it travels, or a finger rests on the control, a clear lens rides the thumb
 * and magnifies the labels it passes. Moving values are read in layout and draw only. Each segment is a radio button.
 */
@Composable fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val at = animateFloatAsState(selected.toFloat(), if (still || selected < 0) snap() else Motion.liquid(), label = "Segmen")
    var down by remember { mutableStateOf(false) }
    val hold = animateFloatAsState(if (down && !still) 1f else 0f, Motion.liquid(), label = "Segmen ditahan")
    val glass = { max(hold.value, abs(at.value - selected) * 2f).coerceIn(0f, 1f) }
    val labels = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val last = (options.size - 1).toFloat()
    val context = androidx.compose.ui.platform.LocalContext.current
    Box(modifier.fillMaxWidth().clip(CircleShape).background(p.ink.copy(alpha = if (p.dark) .10f else .06f))
        // Watches the finger without taking it: the segment below still gets the tap.
        .pointerInput(Unit) { awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial); down = true
            waitForUpOrCancellation(PointerEventPass.Initial); down = false
        } }
        .padding(3.dp)) {
    Row(Modifier.fillMaxWidth().backdropSource(labels).drawBehind {
        if (selected < 0) return@drawBehind
        val w = size.width / options.size
        val x = w * at.value.coerceIn(0f, last)
        drawRoundRect(p.shadow.copy(alpha = .18f), Offset(x, 1.5f), Size(w, size.height), CornerRadius(size.height / 2))
        drawRoundRect(if (p.dark) lerp(p.raised, Color.White, .16f) else p.raised, Offset(x, 0f), Size(w, size.height), CornerRadius(size.height / 2))
    }.selectableGroup()) {
        options.forEachIndexed { index, label ->
            val on = index == selected
            Box(Modifier.weight(1f).heightIn(min = 48.dp).selectable(on, interactionSource = null, indication = null, role = Role.RadioButton) {
                if (!on) { haptics.tick(); UiSounds.play(context, UiSounds.Cue.Press); onSelect(index) }
            }.padding(horizontal = 6.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                Text(label, style = T.subhead.copy(fontSize = capped(15, 1.3f), lineHeight = capped(18, 1.3f), fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium),
                    color = p.ink, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    // The lens rides the thumb above the labels so it can bend them; it takes no touches.
    if (labels != null && selected >= 0) Box(Modifier.matchParentSize()) {
        Box(Modifier.layout { measurable, constraints ->
            val w = constraints.maxWidth / options.size.toFloat()
            val placeable = measurable.measure(Constraints.fixed(w.roundToInt(), constraints.maxHeight))
            layout(placeable.width, constraints.maxHeight) { placeable.place((w * at.value.coerceIn(0f, last)).roundToInt(), 0) }
        }.controlLens(labels, p, swell = .06f, glass = glass, shape = GlassCapsule))
    }
    }
}

/**
 * A page with two faces has two titles instead of a title and a switch: solid words on the page, and one bead of clear
 * glass lying over the chosen one. It glides to the other word on a critically damped spring and bends the letters it
 * passes; its front edge leaves first, so it stretches on the way as a drop does. Each word is a radio button.
 */
@Composable fun GlassTitles(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val edges = remember(options) { mutableStateListOf(*Array(options.size) { 0f to 0f }) }
    val left = remember { Animatable(selected.toFloat()) }
    val right = remember { Animatable(selected.toFloat()) }
    LaunchedEffect(selected) {
        val to = selected.toFloat()
        if (still) { left.snapTo(to); right.snapTo(to); return@LaunchedEffect }
        val forward = to > left.value
        launch { left.animateTo(to, spring(1f, if (forward) 190f else 420f)) }
        launch { right.animateTo(to, spring(1f, if (forward) 420f else 190f)) }
    }
    // The bead carries its own light ground, so the words under it are seen once, through the glass.
    val ground = lerp(p.barGround, Color.White, if (p.dark) .10f else .62f)
    val words = if (liquidGlassSupported) rememberLayerBackdrop(onDraw = remember<androidx.compose.ui.graphics.drawscope.ContentDrawScope.() -> Unit>(ground) { { drawRect(ground); drawContent() } }) else null
    fun edge(at: Float, end: Boolean): Float {
        val i = at.toInt().coerceIn(0, options.lastIndex)
        val j = (i + 1).coerceAtMost(options.lastIndex)
        val a = if (end) edges[i].second else edges[i].first
        return a + ((if (end) edges[j].second else edges[j].first) - a) * (at - i)
    }
    val travel = { (abs(left.value - right.value) * 1.6f + abs(right.value - selected) + abs(left.value - selected)).coerceIn(0f, 1f) }
    Box(modifier) {
        fun Modifier.bead() = layout { measurable, constraints ->
            val x = edge(left.value, false)
            val placeable = measurable.measure(Constraints.fixed((edge(right.value, true) - x).roundToInt().coerceAtLeast(0), constraints.maxHeight))
            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(x.roundToInt(), 0) }
        }
        if (words == null) Box(Modifier.matchParentSize()) { Box(Modifier.bead().background(ground, CircleShape)) }
        Row(Modifier.backdropSource(words).selectableGroup()) {
            options.forEachIndexed { index, label ->
                val on = index == selected
                val ink by animateColorAsState(if (on) p.ink else p.secondary, Motion.fade(220), label = "Judul")
                Box(Modifier.onPlaced { val x = it.positionInParent().x; edges[index] = x to x + it.size.width }
                    .heightIn(min = 52.dp).selectable(on, interactionSource = null, indication = null, role = Role.RadioButton) {
                        if (!on) { haptics.tick(); UiSounds.play(context, UiSounds.Cue.Press); onSelect(index) }
                    }.padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                    Text(label, style = T.largeTitle.copy(fontSize = capped(28, 1.3f), lineHeight = capped(34, 1.3f)), color = ink, maxLines = 1)
                }
            }
        }
        if (words != null) Box(Modifier.matchParentSize()) { Box(Modifier.bead().beadGlass(words, p, travel)) }
    }
}

private enum class Kind { Filled, Tinted, Raised, Plain }
@Composable private fun AgroButton(kind: Kind, text: String, onClick: () -> Unit, modifier: Modifier, enabled: Boolean, busy: Boolean,
                                   path: String?, destructive: Boolean, @DrawableRes logo: Int? = null, indicator: Boolean = true, fill: State<Color>? = null) {
    val p = palette
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    // Liquid Glass UI's GlassButton (MIT): a pressed button swells and catches light instead of shrinking and dimming.
    val still = LocalReducedMotion.current
    val swell = animateFloatAsState(if (pressed && enabled && !busy && !still) 1f else 0f, Motion.liquid(), label = "Tekan tombol")
    val sheen = Color.White.copy(alpha = if (p.dark) .10f else .16f)
    val shine = remember(sheen) { Brush.verticalGradient(listOf(sheen, Color.Transparent)) }
    val accent = if (destructive) p.warn else p.tint
    val (bg, fg) = when {
        !enabled -> (if (kind == Kind.Plain) Color.Transparent else p.fill) to p.tertiary
        kind == Kind.Filled -> accent to (if (destructive) Color.White else p.onTint)
        kind == Kind.Tinted -> (if (destructive) p.warn.copy(alpha = .14f) else p.soft) to (if (destructive) p.warn else p.onSoft)
        kind == Kind.Raised -> p.raised to p.ink
        else -> Color.Transparent to accent
    }
    Row(modifier.heightIn(min = if (kind == Kind.Plain) 44.dp else 52.dp)
        .graphicsLayer { val s = 1f + .03f * swell.value; scaleX = s; scaleY = s; alpha = if (still && pressed) .82f else 1f }
        .clip(RoundedCornerShape(50))
        .drawWithContent {
            drawRect(if (enabled && !destructive && fill != null) fill.value else bg)
            drawContent()
            val k = swell.value
            if (k > 0f) drawRect(shine, alpha = k)
        }
        .then(if (kind == Kind.Raised) Modifier.border(1.dp, p.separator, RoundedCornerShape(50)) else Modifier)
        .clickable(source, null, enabled = enabled && !busy, role = Role.Button) { onClick() }
        .padding(horizontal = if (kind == Kind.Plain) 12.dp else 22.dp, vertical = 12.dp)
        .semantics { if (busy) stateDescription = "Sedang diproses" },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        when {
            busy && indicator -> ActivityIndicator(Modifier.size(20.dp), fg)
            logo != null -> Image(painterResource(logo), null, Modifier.size(20.dp).graphicsLayer { alpha = if (enabled) 1f else .45f })
            path != null -> Icon(icon(path), null, Modifier.size(20.dp), tint = fg)
        }
        Text(text, style = if (kind == Kind.Plain) T.body else T.headline, color = fg, textAlign = TextAlign.Center)
    }
}
@Composable internal fun SlideToConfirm(label: String, busyLabel: String, onConfirm: () -> Unit, enabled: Boolean, busy: Boolean,
                                       modifier: Modifier = Modifier) {
    val p = palette
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(0f) }
    var locked by remember(busy) { mutableStateOf(busy) }
    val active = enabled && !busy && !locked
    val action by rememberUpdatedState(onConfirm)
    var returning by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun confirm(): Boolean {
        if (!active || locked) return false
        returning?.cancel()
        locked = true
        progress = 1f
        haptics.tick()
        UiSounds.play(context, UiSounds.Cue.Confirm)
        action()
        return true
    }
    LaunchedEffect(busy, enabled) {
        returning?.cancel()
        progress = if (busy) 1f else 0f
    }
    BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = 56.dp).clip(CircleShape).background(p.fill)
        .semantics(mergeDescendants = true) {
            if (active) customActions = listOf(CustomAccessibilityAction("Hapus akun", ::confirm)) else disabled()
            stateDescription = when { busy -> busyLabel; locked -> "Dikonfirmasi"; !enabled -> "Belum tersedia"
                else -> "${(progress * 100).roundToInt()} persen" }
        }.padding(4.dp), contentAlignment = Alignment.CenterStart) {
        val travel = constraints.maxWidth - with(LocalDensity.current) { 48.dp.roundToPx() }
        Text(if (busy) busyLabel else label,
            Modifier.fillMaxWidth().graphicsLayer { alpha = if (busy) 1f else 1f - progress }
                .padding(start = if (busy) 12.dp else 56.dp, end = if (busy) 56.dp else 12.dp, top = 4.dp, bottom = 4.dp),
            style = T.subhead, color = p.warn, textAlign = TextAlign.Center)
        Box(Modifier.size(48.dp).graphicsLayer { translationX = progress * travel.coerceAtLeast(0) }
            .floatingSurface(CircleShape, false, null)
            .pointerInput(active, still, travel) {
                if (!active || travel <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val start = progress
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                    returning?.cancel()
                    fun move(position: Float) {
                        if (locked) return
                        progress = position.coerceIn(0f, 1f)
                        if (progress >= .85f) confirm()
                    }
                    move(start + (drag.position.x - down.position.x) / travel)
                    horizontalDrag(drag.id) { change ->
                        move(progress + (change.position.x - change.previousPosition.x) / travel)
                        change.consume()
                    }
                    if (!locked) {
                        if (still) progress = 0f
                        else returning = scope.launch {
                            animate(progress, 0f, animationSpec = Motion.element()) { value, _ -> progress = value }
                        }
                    }
                }
            }, contentAlignment = Alignment.Center) {
            Icon(icon(PhosphorPaths.ArrowUpRight), null, Modifier.size(22.dp).graphicsLayer { rotationZ = 45f }, tint = p.warn)
        }
    }
}

/** The prominent action of a screen (HIG buttons: one prominent style per view). */
/** With [indicator] false a busy button keeps its size and says it is working in its own words ("Masuk…"), without a spinner. */
@Composable fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false,
                              path: String? = null, destructive: Boolean = false, indicator: Boolean = true, accent: State<Color>? = null) =
    AgroButton(Kind.Filled, text, onClick, modifier, enabled, busy, path, destructive, indicator = indicator, fill = accent)
@Composable fun TintedButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, busy: Boolean = false,
                             path: String? = null, destructive: Boolean = false) = AgroButton(Kind.Tinted, text, onClick, modifier, enabled, busy, path, destructive)
/**
 * Signing in with another company's account: a neutral raised button whose logo keeps its own colors, as that
 * company's button guidelines ask (Google's "G" is never recolored), so it reads as theirs in both appearances. While
 * [busy] the logo stays and the caller's words say what is happening; no spinner replaces the logo.
 */
@Composable fun BrandButton(text: String, @DrawableRes logo: Int, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                            busy: Boolean = false) = AgroButton(Kind.Raised, text, onClick, modifier, enabled, busy, null, false, logo, indicator = false)
@Composable fun PlainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                            path: String? = null, destructive: Boolean = false) = AgroButton(Kind.Plain, text, onClick, modifier, enabled, false, path, destructive)

/** The activity indicator: eight spokes with a trailing fade, turning continuously (no stepping, so it never flickers). */
@Composable fun ActivityIndicator(modifier: Modifier = Modifier.size(20.dp), color: Color = palette.secondary) {
    val spin = rememberInfiniteTransition(label = "Memuat")
    val turn by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(1_000, easing = LinearEasing)), label = "Putar")
    Canvas(modifier.semantics { contentDescription = "Memuat" }) {
        rotate(turn) {
            for (i in 0 until 8) rotate(i * 45f) {
                drawLine(color.copy(alpha = .25f + .75f * i / 7f), Offset(center.x, size.height * .1f), Offset(center.x, size.height * .32f), size.width * .09f, StrokeCap.Round)
            }
        }
    }
}

/** Status in the interface, not in an alert (HIG feedback). Announced politely. */
@Composable fun Banner(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    val p = palette
    val accent = if (error) p.warn else p.tint
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(accent.copy(alpha = if (p.dark) .16f else .1f))
        .padding(horizontal = 14.dp, vertical = 12.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon(if (error) PhosphorPaths.WarningFill else PhosphorPaths.Info), null, Modifier.size(20.dp), tint = accent)
        Text(text, style = T.subhead, color = p.ink)
    }
}

@Composable internal fun Placeholder(modifier: Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val phase = remember { Animatable(0f) }
    LaunchedEffect(still) {
        if (!still) {
            phase.snapTo(0f)
            phase.animateTo(1f, infiniteRepeatable(tween(1800, easing = LinearEasing)))
        }
    }
    Spacer(modifier.clip(RoundedCornerShape(12.dp)).background(p.separator.copy(alpha = .55f)).drawWithCache {
        val light = (if (p.dark) p.ink else p.cell).copy(alpha = .08f)
        val clear = light.copy(alpha = 0f)
        val width = size.width * .65f
        val band = Brush.horizontalGradient(listOf(clear, light, clear), 0f, width)
        val strip = Size(width, size.height)
        onDrawBehind {
            if (!still) {
                val left = phase.value * (size.width + width) - width
                drawContext.transform.translate(left, 0f)
                drawRect(band, size = strip)
                drawContext.transform.translate(-left, 0f)
            }
        }
    })
}

@Composable internal fun LoadingContent(loading: Boolean, description: String, shapes: @Composable () -> Unit,
    content: @Composable () -> Unit) {
    val still = LocalReducedMotion.current
    var keep by remember { mutableStateOf(loading) }
    val arrival = remember { Animatable(if (loading) 0f else 1f) }
    LaunchedEffect(loading, still) {
        if (loading) {
            keep = true
            arrival.snapTo(0f)
        } else if (keep) {
            arrival.animateTo(1f, Motion.fade(if (still) Motion.REDUCED_FADE else 220))
            keep = false
        }
    }
    Box(Modifier.fillMaxWidth().then(if (still) Modifier else Modifier.animateContentSize(Motion.element()))) {
        if (loading || keep) Box((if (loading) Modifier else Modifier.matchParentSize())
            .graphicsLayer { alpha = if (loading) 1f else (2f - 2f * arrival.value).coerceAtMost(1f); clip = true }
            .clearAndSetSemantics { if (loading) contentDescription = description }) { shapes() }
        if (!loading) Column(Modifier.fillMaxWidth().graphicsLayer { alpha = arrival.value }) { content() }
    }
}

/** A content card on the canvas. */
@Composable fun Panel(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.arrive().fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(22.dp)).background(palette.cell).padding(padding), content = content)
}

private enum class Detent { Hidden, Half, Full }
private val sheetTravel = tween<Float>(300, easing = Motion.EaseOut)

/** A native modal window with foundation drag anchors. Both the opening and the release use the same bounded tween. */
@Composable fun AgroSheet(title: String, onDismiss: () -> Unit, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null,
                          actionEnabled: Boolean = true, expanded: Boolean = false, surface: Modifier = Modifier,
                          closeRequested: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val outer = palette
    CompositionLocalProvider(LocalPalette provides remember(outer) { outer.paper }) {
        PaperSheet(title, onDismiss, modifier, action, onAction, actionEnabled, expanded, surface, closeRequested, content)
    }
}

@Composable private fun PaperSheet(title: String, onDismiss: () -> Unit, modifier: Modifier, action: String?, onAction: (() -> Unit)?,
                                   actionEnabled: Boolean, expanded: Boolean, surface: Modifier, closeRequested: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val p = palette
    val drag = remember { AnchoredDraggableState(Detent.Hidden) }
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(onDismiss)
    var closing by remember { mutableStateOf(false) }
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val back = remember { Animatable(0f) }
    val opacity = remember { Animatable(if (still) 0f else 1f) }
    fun dismiss() {
        if (closing) return
        closing = true
        UiSounds.play(context, UiSounds.Cue.Close)
        scope.launch {
            if (still) opacity.animateTo(0f, Motion.fade(Motion.REDUCED_FADE))
            else drag.animateTo(Detent.Hidden, tween(150, easing = Motion.EaseOut))
            close()
        }
    }
    LaunchedEffect(closeRequested) { if (closeRequested) dismiss() }
    Dialog(onDismissRequest = ::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Register in the dialog dispatcher before the content, so its own handler wins.
        PredictiveBackHandler(!closing) { events ->
            try {
                events.collect { back.snapTo(it.progress) }
                dismiss()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                scope.launch { back.animateTo(0f, if (still) Motion.fade(Motion.REDUCED_FADE) else Motion.screen()) }
                throw cancelled
            }
        }
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            val room = constraints.maxHeight.toFloat()
            var height by remember { mutableIntStateOf(0) }
            val partial = height > room / 2f + 1f
            // A sheet whose input sits at the bottom (a chat) opens full, so the field is never under the fold.
            val start = if (partial && !expanded) Detent.Half else Detent.Full
            val anchors = remember(room, height) { DraggableAnchors {
                Detent.Hidden at height.toFloat()
                if (partial) Detent.Half at (height - room / 2f)
                Detent.Full at 0f
            } }
            var entered by remember { mutableStateOf(false) }
            SideEffect {
                if (height > 0) {
                    val target = drag.targetValue
                    drag.updateAnchors(anchors, if (target == Detent.Half && !partial) Detent.Full else target)
                }
            }
            LaunchedEffect(height > 0) {
                if (height > 0) {
                    if (still) {
                        drag.animateTo(start, snap())
                        opacity.animateTo(1f, Motion.fade(Motion.REDUCED_FADE))
                    } else drag.animateTo(start, sheetTravel)
                    entered = true
                }
            }
            LaunchedEffect(drag.settledValue, entered) {
                if (entered && !closing && drag.settledValue == Detent.Hidden) dismiss()
            }
            val nested = remember(drag) { object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                    if (source == NestedScrollSource.UserInput && available.y < 0f) Offset(0f, drag.dispatchRawDelta(available.y)) else Offset.Zero
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                    if (source == NestedScrollSource.UserInput && available.y > 0f) Offset(0f, drag.dispatchRawDelta(available.y)) else Offset.Zero
                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (available.y < 0f && drag.requireOffset() > 0f) {
                        drag.animateTo(Detent.Full, sheetTravel)
                        return Velocity(0f, available.y)
                    }
                    return Velocity.Zero
                }
                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    drag.settle(sheetTravel)
                    return Velocity(0f, available.y)
                }
            } }
            Box(Modifier.fillMaxSize().drawBehind {
                if (height > 0 && !drag.offset.isNaN()) {
                    val visible = ((height - drag.offset) / min(height.toFloat(), room / 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    drawRect(Color.Black.copy(alpha = .32f * visible * opacity.value * (1f - .35f * back.value)))
                }
            }
                .clickable(interactionSource = null, indication = null, onClick = ::dismiss).clearAndSetSemantics { })
            Column(modifier.align(Alignment.BottomCenter).widthIn(max = 640.dp).fillMaxWidth()
                .onSizeChanged { height = it.height }
                .graphicsLayer {
                    val f = if (still) 0f else back.value
                    alpha = if (height == 0 || drag.offset.isNaN()) 0f else opacity.value * (if (still) 1f - .25f * back.value else 1f)
                    translationY = (if (drag.offset.isNaN()) size.height else drag.offset) + size.height * .12f * f
                    scaleX = 1f - .04f * f
                    scaleY = scaleX
                }
                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(p.canvas).then(surface)
                .semantics { paneTitle = title }
                .nestedScroll(nested).anchoredDraggable(drag, Orientation.Vertical, enabled = entered && !closing,
                    flingBehavior = AnchoredDraggableDefaults.flingBehavior(drag, animationSpec = sheetTravel))) {
                // A tinted sheet is one surface: its header takes the same tint instead of cutting it with a bar.
                val bar = if (surface == Modifier) Modifier.background(p.bar) else Modifier
                Box(Modifier.fillMaxWidth().then(bar).semantics {
                    if (partial) {
                        if (drag.currentValue == Detent.Half) expand { scope.launch { drag.animateTo(Detent.Full, sheetTravel) }; true }
                        else collapse { scope.launch { drag.animateTo(Detent.Half, sheetTravel) }; true }
                    }
                }.padding(top = 8.dp, bottom = 4.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(p.separator))
                }
                Row(Modifier.fillMaxWidth().then(bar).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BarButton(PhosphorPaths.XBold, "Tutup", ::dismiss)
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = T.headline, color = p.ink, textAlign = TextAlign.Center)
                    if (action != null && onAction != null) PlainButton(action, onAction, enabled = actionEnabled)
                    else Spacer(Modifier.width(48.dp))
                }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                    .padding(top = 8.dp, bottom = 16.dp), content = content)
            }
        }
    }
}
