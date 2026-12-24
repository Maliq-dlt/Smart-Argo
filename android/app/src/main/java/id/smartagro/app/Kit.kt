package id.smartagro.app

import kotlin.math.exp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.foundation.interaction.PressInteraction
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
import androidx.compose.ui.geometry.Rect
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
@Composable private fun Modifier.floatingSurface(shape: androidx.compose.ui.graphics.Shape, haze: HazeState?, motion: ButtonMotion): Modifier {
    val p = palette
    val sized = onSizeChanged { motion.width = it.width.toFloat(); motion.height = it.height.toFloat() }
    val backdrop = LocalFloatingBackdrop.current ?: return sized.graphicsLayer(motion.layer).clip(shape).floatingGlass(haze, p, shape)
    return sized.liquidCapsule(backdrop, p, shadow = 10.dp, layer = motion.layer)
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
    val motion = rememberButtonMotion()
    val haze = LocalShellHaze.current
    val context = LocalContext.current
    val roomy = LocalDensity.current.fontScale <= 1.6f
    val lensed = floating && LocalFloatingBackdrop.current != null
    Row(Modifier.heightIn(min = 48.dp).follows(motion).clickable(source, null, role = Role.Button) { UiSounds.play(context, UiSounds.Cue.Close); onClick() }
        .graphicsLayer { alpha = if (pressed && !lensed) .45f else 1f }.semantics(mergeDescendants = true) { contentDescription = "Kembali ke $spoken" },
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.padding(start = 4.dp).heightIn(min = 36.dp)
            .then(if (floating) Modifier.floatingSurface(RoundedCornerShape(50), haze, motion) else Modifier.clip(RoundedCornerShape(50)))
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
    val motion = rememberButtonMotion(enabled)
    val haze = LocalShellHaze.current
    val lensed = floating && LocalFloatingBackdrop.current != null
    Box(Modifier.size(48.dp).follows(motion).clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (floating) 38.dp else 34.dp).then(if (floating) Modifier.floatingSurface(CircleShape, haze, motion) else Modifier.clip(CircleShape))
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

/** A colour that passes over instead of switching, for what stays on screen while night falls under it. */
@Composable internal fun eased(color: Color) = animateColorAsState(color, if (LocalReducedMotion.current) snap() else Motion.fade(320), label = "Warna")

/**
 * The floating tab bar: a capsule of clear glass and a solid pill under the chosen tab. The motion is Liquid Glass UI's
 * GlassTabBar, from its source ([TabBarMotion]): a press lifts the pill into a lens, a drag carries it, it lengthens and
 * gathers with its own speed, and the bar swells under the finger and stretches after one that leaves it. Without a
 * backdrop the capsule is frosted Haze and the pill stays a pill; with reduced motion it is simply there.
 */
@Composable fun GlassTabBar(items: List<TabItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
                            onAdd: ((site: Boolean) -> Unit)? = null) {
    val p = palette
    val haptics = rememberHaptics()
    val shape = RoundedCornerShape(50)
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val unit = LocalDensity.current.density
    val now by rememberUpdatedState(selected)
    val choose by rememberUpdatedState(onSelect)
    val motion = remember { TabBarMotion() }
    val clock = rememberLiquidClock { dt -> if (still) { motion.rest(now); false } else motion.step(dt) }
    LaunchedEffect(selected, still) { if (still) motion.rest(selected) else motion.select(selected); clock.wake() }
    val gloss by eased(Color.White.copy(alpha = if (p.dark) .11f else .58f))
    val barSheen = listOf(gloss, Color.Transparent)
    val upper by eased(Color.White.copy(alpha = if (p.dark) .30f else .95f))
    val edge by eased(p.barEdge)
    val rim = Brush.verticalGradient(listOf(upper, edge, edge))
    // On clear glass the chosen tab is a solid piece: the one thing on the bar that must be read at a glance.
    val backdrop = LocalShellBackdrop.current
    val solid = backdrop != null
    val pillTop by eased(if (solid) (if (p.dark) p.tint.copy(alpha = .26f).compositeOver(p.canvas) else Color.White) else if (p.dark) p.tint.copy(alpha = .24f) else Color.White.copy(alpha = .82f))
    val pillBottom by eased(if (solid) (if (p.dark) p.tint.copy(alpha = .18f).compositeOver(p.canvas) else lerp(Color.White, p.soft, .35f)) else if (p.dark) p.tint.copy(alpha = .11f) else p.soft.copy(alpha = .62f))
    val pillRim by eased(if (p.dark) Color.White.copy(alpha = .18f) else Color.White.copy(alpha = .92f))
    val tabs = if (backdrop != null) rememberLayerBackdrop() else null
    val haze = LocalShellHaze.current
    fun Modifier.glassChrome(layer: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit): Modifier =
        if (backdrop != null) liquidCapsule(backdrop, p, layer = layer)
        else graphicsLayer(layer).shadow(22.dp, shape, ambientColor = p.shadow, spotColor = p.shadow).clip(shape).glassOver(haze, p)
            .background(Brush.verticalGradient(barSheen)).border(.75.dp, rim, shape)
    val up = { clock.frame; if (backdrop == null) 0f else motion.up }
    val lensBox = { room: Size ->
        clock.frame
        val area = Size(motion.lensW * unit, motion.lensH * unit)
        Rect(Offset(motion.lensX * unit - area.width / 2, (room.height - area.height) / 2), area)
    }
    // The capsule, and with [onAdd] a round glass + beside it: the one action that belongs to no tab sits apart.
    Row(modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp).widthIn(max = 440.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
    var finger by remember { mutableFloatStateOf(0f) }
    Box(Modifier.weight(1f).glassChrome {
            clock.frame
            translationX = motion.barX * unit; translationY = motion.barY * unit
            scaleX = motion.barSx; scaleY = motion.barSy
        }
        .onSizeChanged { size ->
            val w = size.width / unit
            val each = (w - 8) / items.size
            motion.layout(w, size.height / unit, List(items.size) { LensSlot(4 + each * (it + .5f), each) }, now)
            clock.wake()
        }
        // Watches the finger without taking it, so the tabs below still get the tap; once it slides, the lens goes with it.
        .pointerInput(items.size, still) { awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            finger = first.position.x
            if (!still) { motion.press(first.position / unit); clock.wake(); if (solid) UiSounds.play(context, UiSounds.Cue.Press) }
            var sliding = false
            var chosen = false
            try {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                    finger = c.position.x
                    if (!sliding && (c.position - first.position).getDistance() > viewConfiguration.touchSlop) sliding = true
                    if (sliding) { c.consume(); if (!still) { motion.move(c.position / unit); clock.wake() } }
                    if (!c.pressed) { chosen = true; break }
                }
            } finally {
                if (!still) {
                    motion.release(chosen); clock.wake()
                    if (sliding && chosen && motion.index != now) { haptics.tick(); choose(motion.index) }
                }
            }
        } }
        .drawBehind {
            // The light under the finger, and the pill as far as the lens has not cleared.
            val k = up()
            if (k > 0f) drawRoundRect(Brush.radialGradient(listOf(Color.White.copy(alpha = (if (p.dark) .28f else .75f) * k), Color.Transparent), Offset(finger, size.height / 2), size.height * 1.15f), cornerRadius = CornerRadius(size.height / 2))
            if (k < 1f) {
                val at = lensBox(size)
                val round = CornerRadius(at.height / 2)
                drawRoundRect(Brush.verticalGradient(listOf(pillTop, pillBottom), at.top, at.bottom), at.topLeft, at.size, round, alpha = 1 - k)
                val hair = at.deflate(.6f)
                drawRoundRect(pillRim, hair.topLeft, hair.size, round, Stroke(1.dp.toPx()), alpha = 1 - k)
                val inner = at.deflate(2.dp.toPx())
                drawRoundRect(p.tint.copy(alpha = if (p.dark) .28f else .14f), inner.topLeft, inner.size, round, Stroke(.65.dp.toPx()), alpha = 1 - k)
            }
        }) {
    Row(Modifier.fillMaxWidth().openUnder { if (up() > .01f) lensBox(it) else null }.backdropSource(tabs).padding(4.dp).selectableGroup()) {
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
    // The lens lies above the tabs so it can bend them, and may stand out past the bar; it takes no touches.
    if (tabs != null) Box(Modifier.matchParentSize()) {
        Box(Modifier.lensAt(lensBox).liquidLens(tabs, p, up, { 1 + .16f * max(0f, motion.size) }, words = p.tint))
    }
    }
    if (onAdd != null) {
        var expanded by remember { mutableStateOf(false) }
        TanePopup("Tambah", expanded, { expanded = false }, end = true, trigger = {
            val press = rememberButtonMotion()
            Box(Modifier.size(62.dp).follows(press).onSizeChanged { press.width = it.width.toFloat(); press.height = it.height.toFloat() }
                .glassChrome(press.layer).clip(shape).clickable(null, null, role = Role.Button) { expanded = true }, contentAlignment = Alignment.Center) {
                Icon(icon(PhosphorPaths.PlusBold), "Tambah", Modifier.size(22.dp), tint = p.tint)
            }
        }) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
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
    val change = { next: Boolean -> haptics.tick(); UiSounds.play(context, UiSounds.Cue.Press); onChange(next) }
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked, source, androidx.compose.foundation.LocalIndication.current, enabled = enabled, role = Role.Switch, onValueChange = change)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        glyph?.let { Glyph(it, glyphColor) }
        Column(Modifier.weight(1f)) {
            Text(title, style = T.body, color = if (enabled) p.ink else p.tertiary)
            subtitle?.let { Text(it, style = T.subhead, color = p.secondary, modifier = Modifier.padding(top = 2.dp)) }
        }
        AgroSwitch(checked, pressed = pressed && enabled, onChange = change.takeIf { enabled })
    }
}

/**
 * The switch, from Liquid Glass UI's Switch.tsx ([SwitchMotion]): a 28 dp track and a wide frosted knob that swells into
 * a clear lens, larger than the track, while it is held or crossing. With [onChange] the knob can be dragged and flicked;
 * a tap stays the row's. Before Android 12 and in tests the knob makes the same swell in white.
 */
@Composable fun AgroSwitch(checked: Boolean, modifier: Modifier = Modifier, pressed: Boolean = false, onChange: ((Boolean) -> Unit)? = null) {
    val p = palette
    val still = LocalReducedMotion.current
    val on by rememberUpdatedState(checked)
    val change by rememberUpdatedState(onChange)
    val motion = remember { SwitchMotion(checked) }
    val clock = rememberLiquidClock { dt -> if (still) { motion.still(on); false } else motion.step(on, dt) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(checked, pressed, held, still) { motion.pressed = pressed || held; clock.wake() }
    val track = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val clear = { clock.frame; motion.clear }
    val knob = { size: Size ->
        clock.frame
        val u = size.height / 60
        val w = 81 * (1 + .55f * motion.swell) * u
        val h = 51 * (1 + .55f * motion.swell) * u
        Rect(Offset((45f + motion.x * 47) * u - w / 2, (size.height - h) / 2), Size(w, h))
    }
    Box(modifier.size(63.9.dp, 28.dp).then(if (onChange == null) Modifier else Modifier.pointerInput(still) {
        val travel = 47 * size.height / 60f
        awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            held = true
            val from = if (on) 1f else 0f
            val trail = ArrayDeque(listOf(first.uptimeMillis to first.position.x))
            var moved = false
            var next: Boolean? = null
            try {
                while (true) {
                    val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                    val dx = c.position.x - first.position.x
                    if (!moved && abs(c.position.y - first.position.y) > viewConfiguration.touchSlop) break   // the page scrolls
                    trail.addLast(c.uptimeMillis to c.position.x)
                    while (trail.size > 2 && c.uptimeMillis - trail.first().first > 80) trail.removeFirst()
                    if (moved || abs(dx) >= 3.dp.toPx()) {
                        moved = true
                        c.consume()
                        motion.drag = clamp(from + dx / travel); clock.wake()
                    }
                    if (!c.pressed) {
                        if (moved) {
                            // A flick goes the way it was flicked, wherever the knob is.
                            val span = c.uptimeMillis - trail.first().first
                            val speed = if (span in 1..160) (c.position.x - trail.first().second) / density / span else 0f
                            next = if (abs(speed) >= .11f) speed > 0 else (motion.drag ?: 0f) > .5f
                        }
                        break
                    }
                }
            } finally { motion.drag = null; held = false; clock.wake() }
            next?.let { if (it != on) change?.invoke(it) }
        }
    })) {
        Canvas(Modifier.matchParentSize().openUnder { if (track != null && clear() > .01f) knob(it) else null }.backdropSource(track)) {
            clock.frame
            drawRoundRect(lerp(p.separator, if (p.dark) LightPalette.pot else p.tint, clamp(motion.x)), cornerRadius = CornerRadius(size.height / 2))
        }
        Box(Modifier.matchParentSize()) {
            Box(Modifier.lensAt(knob).then(if (track != null) Modifier.switchKnob(track, clear) else Modifier.background(Color.White, CircleShape)))
        }
    }
}

// ---------------------------------------------------------------- Controls

/**
 * The segmented control, from Liquid Glass UI's GlassLens ([SlidingLens]): a flat pill on a track. On its way to another
 * segment, held or dragged it is a clear lens a third taller than the track, and glass buds under a press held on another
 * segment. Moving values are read in layout and draw only. Each segment is a radio button.
 */
@Composable fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val labels = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val pick by rememberUpdatedState<(Int) -> Unit> { haptics.tick(); UiSounds.play(context, UiSounds.Cue.Press); onSelect(it) }
    val (lens, clock) = rememberSlidingLens(selected)
    val inset = with(LocalDensity.current) { 3.dp.toPx() }
    val clear = { clock.frame; if (lens.selected < 0) 0f else lens.clear }
    val glass = { size: Size -> clock.frame; lensBox(lens, inset, size.height - 2 * inset, size.height) }
    Box(modifier.fillMaxWidth().slides(lens, clock, still, inset) { pick(it) }) {
        Box(Modifier.fillMaxWidth().openUnder { if (labels != null && clear() > .01f) glass(it) else null }.backdropSource(labels)
            .drawBehind {
                clock.frame
                drawRoundRect(p.ink.copy(alpha = if (p.dark) .10f else .06f), cornerRadius = CornerRadius(size.height / 2))
                if (lens.selected < 0) return@drawBehind
                val h = size.height - 2 * inset
                val k = if (labels == null) 1f else lens.pillAlpha
                val at = Offset(inset + lens.pill.x - lens.pill.w / 2, inset)
                val area = Size(lens.pill.w, h)
                drawRoundRect(p.shadow.copy(alpha = .18f), at + Offset(0f, 1.5f), area, CornerRadius(h / 2), alpha = k)
                drawRoundRect(if (p.dark) lerp(p.raised, Color.White, .16f) else p.raised, at, area, CornerRadius(h / 2), alpha = k)
            }.padding(3.dp)) {
            Row(Modifier.fillMaxWidth().onSizeChanged { size ->
                val w = size.width / options.size.toFloat()
                lens.layout(List(options.size) { LensSlot(w * (it + .5f), w) }, selected); clock.wake()
            }.selectableGroup()) {
                options.forEachIndexed { index, label ->
                    val on = index == selected
                    Box(Modifier.weight(1f).heightIn(min = 48.dp).selectable(on, interactionSource = null, indication = null, role = Role.RadioButton) { if (!on) pick(index) }
                        .padding(horizontal = 6.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(label, style = T.subhead.copy(fontSize = capped(15, 1.3f), lineHeight = capped(18, 1.3f), fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Medium),
                            color = p.ink, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        // The lens lies above the labels so it can bend them; it takes no touches.
        if (labels != null && selected >= 0) Box(Modifier.matchParentSize()) {
            Box(Modifier.lensAt(glass).liquidLens(labels, p, clear, { 1 + .12f * lens.clear }))
        }
    }
}

@Composable private fun rememberSlidingLens(selected: Int): Pair<SlidingLens, LiquidClock> {
    val still = LocalReducedMotion.current
    val now by rememberUpdatedState(selected)
    val lens = remember { SlidingLens() }
    val clock = rememberLiquidClock { dt -> if (still) { lens.still(now); false } else lens.step(dt) }
    LaunchedEffect(selected, still) { if (still) lens.still(selected) else lens.select(selected); clock.wake() }
    return lens to clock
}

/** Where a sliding lens stands: 12 % wider and 35 % taller than its pill once it is clear. */
private fun lensBox(lens: SlidingLens, inset: Float, tall: Float, height: Float): Rect {
    val w = lens.w.x * (1 + .12f * lens.swell) * lens.size
    val h = tall * (1 + .35f * lens.swell) * lens.size
    return Rect(Offset(inset + lens.x.x - w / 2, (height - h) / 2), Size(w, h))
}

/** The finger of a sliding lens: a tap stays the option's own, a sideways drag carries the glass and chooses where it ends. */
private fun Modifier.slides(lens: SlidingLens, clock: LiquidClock, still: Boolean, inset: Float, choose: (Int) -> Unit): Modifier = pointerInput(lens, still) {
    if (still) return@pointerInput
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        lens.press(first.position.x - inset); clock.wake()
        var sliding = false
        var ended = false
        try {
            while (true) {
                val c = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == first.id } ?: break
                val way = c.position - first.position
                if (!sliding) {
                    if (abs(way.x) > viewConfiguration.touchSlop && abs(way.x) > abs(way.y)) sliding = true
                    else if (abs(way.y) > viewConfiguration.touchSlop) break   // the page scrolls
                }
                if (sliding) { lens.drag(c.position.x - inset); c.consume(); clock.wake() }
                if (!c.pressed) { ended = true; break }
            }
        } finally {
            val next = lens.release(ended)
            clock.wake()
            if (next >= 0) choose(next)
        }
    }
}

/**
 * A page with two faces has two titles instead of a title and a switch: solid words on the page, and one bead of clear
 * glass lying over the chosen one. It moves as every sliding lens here does ([SlidingLens]) and stays glass at rest.
 * Each word is a radio button.
 */
@Composable fun GlassTitles(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val slots = remember(options) { arrayOfNulls<LensSlot>(options.size) }
    val pick by rememberUpdatedState<(Int) -> Unit> { haptics.tick(); UiSounds.play(context, UiSounds.Cue.Press); onSelect(it) }
    val (lens, clock) = rememberSlidingLens(selected)
    // The bead carries its own light ground, so the words under it are seen once, through the glass.
    val ground = lerp(p.barGround, Color.White, if (p.dark) .10f else .62f)
    val words = if (liquidGlassSupported) rememberLayerBackdrop() else null
    Box(modifier.slides(lens, clock, still, 0f) { pick(it) }) {
        Row(Modifier.drawBehind {
            clock.frame
            // Glass that buds under a press leaves the chosen word's own bead behind, fading.
            val k = if (words == null) 1f else if (lens.pill.x == lens.x.x) 0f else lens.pillAlpha
            if (k > 0f) drawRoundRect(ground, Offset(lens.pill.x - lens.pill.w / 2, 0f), Size(lens.pill.w, size.height), CornerRadius(size.height / 2), alpha = k)
        }.backdropSource(words).selectableGroup()) {
            options.forEachIndexed { index, label ->
                val on = index == selected
                val ink by animateColorAsState(if (on) p.ink else p.secondary, Motion.fade(220), label = "Judul")
                Box(Modifier.onPlaced {
                    slots[index] = LensSlot(it.positionInParent().x + it.size.width / 2f, it.size.width.toFloat())
                    if (slots.all { slot -> slot != null }) { lens.layout(slots.map { slot -> slot!! }, selected); clock.wake() }
                }.heightIn(min = 52.dp).selectable(on, interactionSource = null, indication = null, role = Role.RadioButton) { if (!on) pick(index) }
                    .padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                    Text(label, style = T.largeTitle.copy(fontSize = capped(28, 1.3f), lineHeight = capped(34, 1.3f)), color = ink, maxLines = 1)
                }
            }
        }
        if (words != null) Box(Modifier.matchParentSize()) {
            Box(Modifier.lensAt { clock.frame; lensBox(lens, 0f, it.height, it.height) }.beadGlass(words, p, ground) { clock.frame; lens.clear })
        }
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
    val motion = rememberButtonMotion(enabled && !busy)
    // Its GLOW: light enters where the press lands, brightens the colour that is there, and spreads as it fades.
    val light = remember { Animatable(0f) }
    var landed by remember { mutableStateOf(Offset.Unspecified) }
    LaunchedEffect(source, still, enabled) {
        if (!still && enabled) source.interactions.collectLatest {
            if (it is PressInteraction.Press) { landed = it.pressPosition; light.animateTo(1f, spring(1f, 3600f)); delay(200); light.animateTo(0f, spring(1f, 30f, .001f)) }
            else light.animateTo(0f, spring(1f, 30f, .001f))
        }
    }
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
        .onSizeChanged { motion.width = it.width.toFloat(); motion.height = it.height.toFloat() }.follows(motion)
        .graphicsLayer { motion.layer(this); alpha = if (still && pressed) .82f else 1f }
        .clip(RoundedCornerShape(50))
        .drawWithContent {
            val base = if (enabled && !destructive && fill != null) fill.value else bg
            drawRect(base)
            val glow = light.value
            if (glow > 0f && kind == Kind.Filled) {
                val at = if (landed.isSpecified) landed else center
                val reach = size.height * (1.65f + 3f * (1 - glow))
                drawRect(Brush.radialGradient(*Array(6) { i -> val r = i / 5f; r to brighten(base, 1.8f * glow * exp(-6.25f * r * r)) }, center = at, radius = reach * 2.5f))
            }
            drawContent()
            motion.clock.frame
            val k = motion.pressed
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
