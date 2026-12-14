package id.smartagro.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.cutoutPath
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.flow.drop
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.State
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.view.ViewCompat
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Notch Island, after the motion study docs/previews/notch-island.html (BeUI capsule, Liquid Glass Toast composition).
 * One news: the black capsule below the status bar widens into a card with Nagi or Ritsu. Several: the capsule stays small
 * and glass cards come up under it, the newest in front and two rims behind; pressing the pile opens a list under
 * "Kabar" with Ringkas and Bersihkan, and each card is swiped (or ✕-ed) away. Closing a card only hides it here.
 */

private val IslandFont = FontFamily(Font(R.font.inter_medium, FontWeight.Medium))

/** The study's ease, cubic-bezier(.2,.72,.16,1): quick out, long soft landing. */
private val IslandEase = CubicBezierEasing(.2f, .72f, .16f, 1f)
private val EaseInOut = CubicBezierEasing(.42f, 0f, .58f, 1f)
private val EaseOut = CubicBezierEasing(0f, 0f, .58f, 1f)

/**
 * Liquid Glass Toast's arrival spring: mass 1, stiffness 256, damping 19.2 (ζ 0.6, at rest in ≈ 650 ms). Cards grow from
 * 0.8, so the size passes its mark by under 2 % — a landing, not a bounce (Maliq 12 Des: slow springs are fine).
 */
private fun <T> arrival() = spring<T>(dampingRatio = .6f, stiffness = 256f)

private const val ARRIVAL_MS = 648
// Keep both ends in the same place as the reading changes. The camera never takes a share of this target.
internal val IslandWidth = 124.dp
private val FoldedHeight = 32.dp
private val TargetHeight = 48.dp
private val CapsuleInset = 4.dp
internal val IslandLabelTop = CapsuleInset + FoldedHeight
private val CardWidth = 360.dp
private val CardHeight = 72.dp
private val CardGap = 10.dp
private val Rim = 10.dp
private val ListTop = 54.dp

/** One keyframe of the study's Web Animations: at [at] the value is ([x], [y]); [ease] runs from here to the next. */
private class Key(val at: Float, val x: Float, val y: Float = x, val ease: Easing = LinearEasing)

private fun Array<Key>.sample(t: Float, vertical: Boolean = false): Float {
    val i = indexOfLast { it.at <= t }.coerceIn(0, size - 2)
    val a = this[i]; val b = this[i + 1]
    val f = a.ease.transform(((t - a.at) / (b.at - a.at)).coerceIn(0f, 1f))
    return if (vertical) a.y + (b.y - a.y) * f else a.x + (b.x - a.x) * f
}

/** The capsule draws in (squeezed), lets go a little past its size, and settles. Shared by the capsule and its card. */
private val Gather = arrayOf(Key(0f, 1f, 1f, EaseInOut), Key(.16f, .955f, .93f, CubicBezierEasing(.19f, .7f, .19f, 1f)),
    Key(.63f, 1.012f, 1.016f, EaseInOut), Key(1f, 1f, 1f))
/** One crest runs outwards from the rim as the capsule lets go, leaving the screen flat. */
private val WaveScale = arrayOf(Key(0f, 1f), Key(.16f, 1f), Key(.46f, 1.012f, 1.045f), Key(.67f, 1.035f, 1.095f), Key(1f, 1.061f, 1.145f))
private val WaveAlpha = arrayOf(Key(0f, 0f), Key(.16f, .35f), Key(.46f, .85f), Key(.67f, .6f), Key(1f, 0f))
/** Nagi tips his caping, Ritsu squashes, half way through the same gesture. */
private val React = arrayOf(Key(0f, 0f, ease = EaseInOut), Key(.53f, 1f, ease = EaseInOut), Key(1f, 0f))

private fun inkOf(news: IslandNews) = when (news.kind) {
    IslandKind.Water, IslandKind.Power -> DarkPalette.dryInk
    IslandKind.Hot -> Color(0xFFFFAD79)
    IslandKind.Wet -> DarkPalette.wetInk
    IslandKind.Stale -> DarkPalette.secondary
    IslandKind.Saved -> DarkPalette.tint
    IslandKind.Status -> if (news.attention == Attention.Fine) DarkPalette.tint else DarkPalette.secondary
}

/** The ink of a card on light glass: green for water and notes, warm for heat and power, blue for wet and delay. */
@Composable private fun cardInk(news: IslandNews) = when (news.kind) {
    IslandKind.Hot, IslandKind.Power -> palette.dryInk
    IslandKind.Wet, IslandKind.Stale -> palette.wetInk
    else -> palette.tint
}

/** The study's line glyphs on a 24-unit grid (stroke 1.75): a drop, a sun, waves, a battery, a signal, a leaf. */
private fun glyphData(kind: IslandKind): Pair<String, String?> = when (kind) {
    IslandKind.Hot -> "M16.6 12a4.6 4.6 0 1 1-9.2 0a4.6 4.6 0 1 1 9.2 0ZM12 1.8V4m0 16v2.2M1.8 12H4m16 0h2.2M4.8 4.8l1.6 1.6" +
        "m11.2 11.2 1.6 1.6m0-14.4-1.6 1.6M6.4 17.6l-1.6 1.6" to null
    IslandKind.Wet -> "M4 9c4-5 7 5 12 0q2-2 5 0M4 14c4-5 7 5 12 0q2-2 5 0M5 19c4-4 7 4 11 0q2-2 4 0" to null
    IslandKind.Power -> "M5 6h12a3 3 0 0 1 3 3v6a3 3 0 0 1-3 3H5a3 3 0 0 1-3-3V9a3 3 0 0 1 3-3ZM22 10v4" to
        "M6.2 9h.9a1.2 1.2 0 0 1 1.2 1.2v3.6a1.2 1.2 0 0 1-1.2 1.2h-.9A1.2 1.2 0 0 1 5 13.8v-3.6A1.2 1.2 0 0 1 6.2 9Z"
    IslandKind.Stale -> "M2 8Q12 0 22 8M5 12Q12 6 19 12M9 16Q12 13 15 16" to "M13 20a1 1 0 1 1-2 0a1 1 0 1 1 2 0Z"
    IslandKind.Saved -> "M6 17c-2-7 3-12 15-14 0 12-5 17-14 15M3 21l7-8M9 11l3 3 5-6" to null
    else -> "M12 2C10 6 5 10 5 14a7 7 0 1 0 14 0C19 10 14 6 12 2ZM8 14q0 3 3 4" to null
}

@Composable private fun IslandGlyph(kind: IslandKind, tint: Color, size: Dp) {
    val paths = remember(kind) {
        val (line, fill) = glyphData(kind)
        PathParser().parsePathString(line).toPath() to fill?.let { PathParser().parsePathString(it).toPath() }
    }
    val stroke = remember { Stroke(1.75f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
    Canvas(Modifier.size(size)) {
        val s = this.size.width / 24f
        scale(s, s, pivot = Offset.Zero) {
            drawPath(paths.first, tint, style = stroke)
            paths.second?.let { drawPath(it, tint) }
        }
    }
}

private val TitleStyle @Composable get() = T.headline.copy(fontFamily = IslandFont, fontWeight = FontWeight.Medium,
    fontSize = capped(14, 1.2f), lineHeight = capped(20, 1.2f))
private val WordsStyle @Composable get() = T.footnote.copy(fontFamily = IslandFont, fontWeight = FontWeight.Medium,
    fontSize = capped(13, 1.2f), lineHeight = capped(19, 1.2f))

/** The open capsule's card: the speaker, the pot and what to do, and the value in the news's ink. */
@Composable private fun SoloRow(news: IslandNews, modifier: Modifier, react: () -> Float) {
    val ink = inkOf(news)
    Row(modifier.clearAndSetSemantics { contentDescription = news.spoken },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // Static ink in a moving capsule: the mascot only reacts with the capsule's own gesture, never on its own clock.
        CompositionLocalProvider(LocalPalette provides DarkPalette, LocalReducedMotion provides true) {
            Box(Modifier.size(54.dp).graphicsLayer {
                val r = react()
                transformOrigin = TransformOrigin(.5f, .9f)
                if (news.nagi) rotationZ = -6f * r else { scaleX = 1f - .05f * r; scaleY = 1f + .04f * r }
            }, contentAlignment = Alignment.Center) {
                if (news.nagi) Nagi(Modifier.width(50.dp), face = if (news.kind == IslandKind.Saved) Face.Happy else Face.Focus)
                else Ritsu(Modifier.width(38.dp), face = if (news.announce) Face.Worried else Face.Neutral)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(news.unit.name, style = TitleStyle, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(news.headline, style = WordsStyle, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(news.value, style = T.title3.copy(fontFamily = IslandFont, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum",
            fontSize = capped(if (news.value.length <= 4) 22 else 17, 1.15f)), color = ink, maxLines = 1)
    }
}

/** A glass card's face: glyph, pot and state, the value in a soft pill, and ✕ once the pile is a list. */
@Composable private fun CardRow(news: IslandNews, listing: Float, onRemove: () -> Unit) {
    val p = palette
    val ink = cardInk(news)
    Row(Modifier.fillMaxWidth().height(CardHeight).padding(start = 15.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        IslandGlyph(news.kind, ink, 25.dp)
        Column(Modifier.weight(1f)) {
            Text(news.unit.name, style = TitleStyle, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(news.words, style = WordsStyle, color = p.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(news.value, Modifier.background(ink.copy(alpha = .1f), RoundedCornerShape(50)).padding(horizontal = 13.dp, vertical = 6.dp),
            style = T.footnote.copy(fontFamily = IslandFont, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum",
                fontSize = capped(13, 1.2f)), color = ink, maxLines = 1)
        // ✕ widens in with the list (the study's 0 → 34 px); hidden and untouchable while the pile is folded.
        Box(Modifier.width(44.dp * listing).height(48.dp).graphicsLayer { alpha = listing * .87f }
            .then(if (listing > .5f) Modifier.clickable(role = Role.Button, onClickLabel = "Tutup", onClick = onRemove)
                .semantics { contentDescription = "Tutup ${news.words} untuk ${news.unit.name}" } else Modifier.clearAndSetSemantics { }),
            contentAlignment = Alignment.Center) {
            if (listing > 0f) Text("×", style = T.title3, color = p.secondary)
        }
        if (listing < 1f) Spacer(Modifier.width(9.dp * (1f - listing)))
    }
}

/** Shows only the lower [rim] of a card folded behind the front one; [rim] null shows all of it. */
private class RimShape(private val radius: Float, private val rim: () -> Float?) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val top = rim()?.let { (size.height - it).coerceAtLeast(0f) } ?: 0f
        return Outline.Rounded(RoundRect(0f, top, size.width, size.height, CornerRadius(radius)))
    }
}

// Android owns touches in the status bar. Some devices reserve more for a cutout or system controls.
@Composable internal fun islandSafeTop(): Dp = with(LocalDensity.current) {
    maxOf(WindowInsets.statusBars.getTop(this), WindowInsets.displayCutout.getTop(this),
        WindowInsets.tappableElement.getTop(this)).toDp()
}

// A vendor may reserve a 40 dp square around a 10 dp lens. Only use its centre, never its radius.
internal fun cameraCentre(bounds: Rect?, width: Int, density: Float): Offset? {
    if (bounds == null || bounds.isEmpty || bounds.width > 52 * density || bounds.height > 52 * density ||
        abs(bounds.center.x - width / 2f) > 6 * density || bounds.center.y !in 8 * density..32 * density ||
        bounds.width > bounds.height * 2f) return null
    return bounds.center
}

/** The front camera in window pixels: its centre, and its lens diameter when the system draws the real hole. */
internal class IslandCamera(val centre: Offset, val lens: Float?)

/** The lens is only known from a hole-sized outline; a reserved square (often 40 dp) says nothing about it. */
internal fun lensOf(bounds: Rect?, density: Float): Float? =
    bounds?.takeIf { !it.isEmpty && it.width <= 24 * density && it.height <= 24 * density }?.let { min(it.width, it.height) }

/**
 * The folded capsule around a camera, as Dynamic Island hugs its sensors: about three lenses tall, at least 34 dp (the
 * floor open-source island overlays such as islandroid use; iPhone's island is 37 pt) and 3.6 heights wide, never under
 * the plain capsule's 124 dp. [step] is the user's own size from Akun › Tampilan, 2 dp of height each, and only a
 * fallback: the lens comes from the system. Returns (height, width) in px.
 */
internal fun capsuleAround(lens: Float?, density: Float, step: Int): Pair<Float, Float> {
    val h = (max((lens ?: (11 * density)) * 3.2f, 34 * density) + step * 2 * density).coerceIn(28 * density, 44 * density)
    return h to max(h * 3.6f, 124 * density)
}

@Composable internal fun islandCamera(): IslandCamera? {
    val window = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    if (window.width >= window.height || WindowInsets.displayCutout.getTop(density) == 0) return null
    val outline = WindowInsets.cutoutPath?.getBounds()
    cameraCentre(outline, window.width, density.density)?.let { return IslandCamera(it, lensOf(outline, density.density)) }
    val cutout = ViewCompat.getRootWindowInsets(LocalView.current)?.displayCutout ?: return null
    val hole = cutout.boundingRects.singleOrNull() ?: return null
    val bounds = Rect(hole.left.toFloat(), hole.top.toFloat(), hole.right.toFloat(), hole.bottom.toFloat())
    return cameraCentre(bounds, window.width, density.density)?.let { IslandCamera(it, lensOf(bounds, density.density)) }
}

/** The island over the signed-in shell; its own clock, so the minute tick recomposes only the island. */
@Composable internal fun BoxScope.ShellIsland(state: AppState, taps: State<Pair<Long, Offset>>, onOpen: (PlantUnit) -> Unit) {
    // Turned off or on in Akun › Tampilan, it fades rather than vanishing in one frame.
    val on = Appearance.island
    val shown by animateFloatAsState(if (on) 1f else 0f, if (LocalReducedMotion.current) snap() else tween(240), label = "Island")
    if (!on && shown == 0f) return
    val now = rememberNow()
    val items = remember(state, now) { islandItems(state, now) }
    val held = remember(state, now) { wateringHeld(state, now) }
    if (items.isEmpty()) return
    key(state.email, state.demo, state.islandUnitId) {
        TaneIsland(items, held, taps, onOpen, on) { shown }
    }
}

@Composable private fun BoxScope.TaneIsland(items: List<IslandNews>, held: Set<Pair<String, IslandKind>>, taps: State<Pair<Long, Offset>>,
                                             onOpen: (PlantUnit) -> Unit,
                                             enabled: Boolean, shown: () -> Float) {
    val view = LocalView.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val still = LocalReducedMotion.current

    // Closing a card hides it from the pile only; the pot, its data and the capsule stay. A key that goes away is
    // forgotten, so the same news coming back later is shown again.
    var dismissed by remember { mutableStateOf(emptySet<Pair<String, IslandKind>>()) }
    val keys = items.map { it.key }
    LaunchedEffect(keys) { dismissed = dismissed.filterTo(HashSet()) { it in keys } }
    val cards = items.filter { it.key !in dismissed }
    val single = cards.size <= 1
    // The capsule speaks for the front card, so a closed card hands the capsule to the next one (as in the study).
    val news = cards.firstOrNull() ?: items.first()

    var open by remember { mutableStateOf(false) }
    var listing by remember { mutableStateOf(false) }
    var automatic by remember { mutableStateOf(false) }
    var touched by remember { mutableIntStateOf(0) }
    var capsule by remember { mutableStateOf(Rect.Zero) }
    var pile by remember { mutableStateOf(Rect.Zero) }
    fun close() { automatic = false; listing = false; open = false }
    fun select(unit: PlantUnit) { close(); onOpen(unit) }

    // The capsule widens into the card only for one news; with several it stays a capsule and the pile comes up under it.
    val grow = remember { Animatable(0f) }
    LaunchedEffect(open, single, still) {
        val target = if (open && single) 1f else 0f
        if (still) grow.snapTo(target)
        else if (target == 1f) grow.animateTo(1f, tween(340, delayMillis = if (grow.value == 0f) 104 else 0, easing = IslandEase))
        else grow.animateTo(0f, tween(295, easing = IslandEase))
    }
    // One gesture per arrival: gather, let go, ripple. Only news that came in by itself plays it (Maliq 13 Des): a tap
    // just opens, smoothly, so reading or opening a card never sets the page moving.
    // On Android 13+ the page under the island takes the gather and the ripple too (PageRipple), from the capsule's middle.
    // Counted per arrival, never keyed to the front card: closing a card hands the capsule to the next one quietly.
    val phase = remember { Animatable(1f) }
    val ripple = LocalPageRipple.current
    val anchor = remember { FloatArray(1) }
    var arrivals by remember { mutableIntStateOf(0) }
    LaunchedEffect(arrivals, still) {
        if (arrivals > 0 && !still) {
            phase.snapTo(0f)
            if (ripple?.supported == true) launch { ripple.play(Offset(view.width / 2f, anchor[0])) }
            launch { delay(PageRipple.IN.toLong()); UiSounds.play(context, UiSounds.Cue.Ripple) }
            phase.animateTo(1f, tween(ARRIVAL_MS, easing = LinearEasing))
        } else phase.snapTo(1f)
    }
    // The first snapshot, a changed value and a changed pin are not new alerts. Nor is water on a pot whose watering note
    // was just undone or is still waiting for its reading: that pot already asked once.
    val active = items.filter { it.announce }.map { it.key }.toSet()
    val known = active + held
    var seen by remember { mutableStateOf(known) }
    LaunchedEffect(active, enabled) {
        if (enabled && !open && active.any { it !in seen }) {
            open = true
            automatic = true
            arrivals++
        }
        seen = known
        if (!enabled || (automatic && active.isEmpty())) close()
    }
    // Folds by itself after five seconds (longer when the system asks for more time), never while the list is open
    // and never while a finger works on it: every touch restarts the clock.
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(open, listing, touched, accessibility) {
        if (open && !listing) {
            delay(accessibility?.calculateRecommendedTimeoutMillis(5000, containsIcons = true,
                containsText = true, containsControls = true) ?: 5000)
            close()
        }
    }
    val expanded by remember { derivedStateOf { open || grow.value > 0f } }
    val first = remember { mutableStateOf(true) }
    LaunchedEffect(open) { if (first.value) first.value = false else UiSounds.play(context, if (open) UiSounds.Cue.Open else UiSounds.Cue.Close) }
    BackHandler(open) { if (listing) listing = false else close() }

    val safeTop = islandSafeTop()
    val camera = if (Appearance.alignCamera) islandCamera() else null
    val windowWidth = LocalWindowInfo.current.containerSize.width
    val handle = palette.secondary
    with(density) {
        val top = safeTop.roundToPx()
        val inset = CapsuleInset.roundToPx()
        val around = camera?.let { capsuleAround(it.lens, density.density, Appearance.islandSize) }
        val h0 = around?.first?.roundToInt() ?: FoldedHeight.roundToPx()
        val w0 = around?.second?.roundToInt() ?: IslandWidth.roundToPx()
        val h1 = CardHeight.roundToPx()
        val shift = camera?.let { it.centre.x - windowWidth / 2f } ?: 0f
        // Centred on the lens, so the camera sits in the middle of the black.
        val foldedTop = camera?.let {
            (it.centre.y + Appearance.cameraOffset.dp.toPx() - h0 / 2f).roundToInt().coerceIn(0, top)
        } ?: (top + inset)
        anchor[0] = foldedTop + h0 / 2f
        val r1 = 33.dp.toPx()
        val shape = remember(h0, r1) { islandShape(h0 / 2f, r1) { grow.value } }
        val wave = 4.dp.toPx()
        val waveStroke = remember(density) { Stroke(1.4.dp.toPx()) }
        val rimStroke = remember(density) { Stroke(1.dp.toPx()) }

        // A tap anywhere else folds the list or closes the island. The shell only watches its fingers (see
        // MainActivity), so the island has no scrim and the tap still does what it was aimed at.
        LaunchedEffect(taps, single) {
            snapshotFlow { taps.value }.drop(1).collect { tap ->
                val at = tap.second
                if (open && !capsule.contains(at) && (single || !pile.contains(at))) { if (listing) { listing = false; touched++ } else close() }
            }
        }
        Box(Modifier.align(Alignment.TopCenter)
            .layout { measurable, constraints ->
                val k = grow.value
                val openWidth = (constraints.maxWidth - 28.dp.roundToPx()).coerceIn(w0, CardWidth.roundToPx())
                val w = (w0 + (openWidth - w0) * k).roundToInt().coerceAtMost(constraints.maxWidth)
                val h = (h0 + (h1 - h0) * k).roundToInt()
                // Only the control lives below the safe edge. Its invisible padding never crosses the system bar.
                val placeable = measurable.measure(Constraints.fixed(w, max(TargetHeight.roundToPx(), inset + h)))
                layout(w, top + placeable.height) { placeable.place(0, top) }
            }
            .onGloballyPositioned { capsule = it.boundsInRoot() }
            // The island's own gesture is the press feedback, so no ripple (it would also spill over the unseen strip).
            .clickable(enabled = enabled, interactionSource = null, indication = null, role = Role.Button,
                onClickLabel = when { !open -> "Lihat kabar"; single -> "Buka pot"; else -> "Tutup kabar" }) {
                // A plain tap only opens, smoothly: no buzz, no gather (Maliq 14 Des). Only arriving news reacts.
                when {
                    !open -> open = true
                    single -> select(news.unit)
                    else -> close()
                }
            }
            .testTag("island").clearAndSetSemantics {
                contentDescription = if (cards.size > 1) "${cards.size} kabar, ${news.spoken}"
                    else (if (news.nagi) "Nagi, " else "Ritsu, ") + news.spoken
            }
            // Android owns status-bar touches. Keep the 48 dp button and its visible handle below it.
            .drawBehind {
                if (camera != null) {
                    val y = 12.dp.toPx()
                    val half = 10.dp.toPx()
                    drawLine(handle.copy(alpha = .65f * shown() * (1f - grow.value)), Offset(center.x - half, y),
                        Offset(center.x + half, y), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                }
            }
            .layout { measurable, constraints ->
                val k = grow.value
                val h = (h0 + (h1 - h0) * k).roundToInt()
                // Clear system icons before the wide card and its text appear.
                val folded = (1f - k / .32f).coerceAtLeast(0f)
                val width = constraints.maxWidth
                val placeable = measurable.measure(Constraints.fixed(width, h))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place((constraints.maxWidth - width) / 2 + (shift * folded).roundToInt(),
                        inset + ((foldedTop - top - inset) * folded).roundToInt())
                }
            }
            // The crest and the clear rim sit outside the squeezed layer: the camera opening, garden and insets never scale.
            .drawBehind {
                val t = phase.value
                val radius = (h0 / 2f + (r1 - h0 / 2f) * grow.value).coerceAtMost(size.height / 2f)
                drawRoundRect(Color.White.copy(alpha = .5f * shown()), Offset.Zero, size, CornerRadius(radius), style = rimStroke)
                // The plain ring stands in for the page's own ripple where the page cannot take one (before Android 13).
                val a = if (ripple?.supported == true) 0f else WaveAlpha.sample(t) * shown()
                if (a > 0f) {
                    val sx = WaveScale.sample(t); val sy = WaveScale.sample(t, vertical = true)
                    val w = (size.width + 2 * wave) * sx; val h = (size.height + 2 * wave) * sy
                    val left = (size.width - w) / 2f; val topY = (size.height - h) / 2f
                    // Bright at both ends, clear over the camera: the study's horizontal mask.
                    val white = Color.White.copy(alpha = .93f * a)
                    val brush = Brush.horizontalGradient(0f to white, .23f to white.copy(alpha = .4f * a), .42f to Color.Transparent,
                        .58f to Color.Transparent, .77f to white.copy(alpha = .4f * a), 1f to white, startX = left, endX = left + w)
                    drawRoundRect(brush, Offset(left, topY), Size(w, h), CornerRadius(radius + wave * sy), style = waveStroke)
                }
            }
            .graphicsLayer {
                val t = phase.value
                scaleX = Gather.sample(t); scaleY = Gather.sample(t, vertical = true)
                transformOrigin = TransformOrigin(.5f, (h0 / 2f) / size.height.coerceAtLeast(1f))
                this.shape = shape; clip = true; alpha = shown()
            }
            .background(Color.Black)) {
            Row(Modifier.matchParentSize().graphicsLayer {
                val k = grow.value
                alpha = (1f - k * 1.65f).coerceIn(0f, 1f)
                scaleX = 1f - .33f * k; scaleY = scaleX
                transformOrigin = TransformOrigin(.5f, (h0 / 2f) / size.height.coerceAtLeast(1f))
            }.padding(horizontal = (h0 * .4f).toDp()).height(h0.toDp()),
                verticalAlignment = Alignment.CenterVertically) {
                IslandGlyph(news.kind, inkOf(news), if (camera == null) 16.dp else 18.dp)
                Spacer(Modifier.weight(1f))
                Text(news.value, modifier = if (camera == null) Modifier else Modifier.widthIn(max = ((w0 - h0) / 2.4f).toDp()),
                    style = T.caption.copy(fontFamily = IslandFont, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum",
                    fontSize = capped(if (news.value.length > 4) 11 else 12, 1.2f), lineHeight = capped(16, 1.2f)),
                    color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (expanded && single) {
                SoloRow(news, Modifier.matchParentSize().graphicsLayer {
                    val r = ((grow.value - .32f) / .68f).coerceIn(0f, 1f)
                    alpha = r
                    translationY = -7.dp.toPx() * (1f - r)
                    scaleX = .95f + .05f * r; scaleY = scaleX
                }.padding(start = 14.dp, end = 18.dp, top = 8.dp, bottom = 8.dp)) {
                    React.sample(phase.value)
                }
            }
        }
        if (!single && (open || cards.isNotEmpty())) {
            IslandPile(cards, open, listing, still, Modifier.align(Alignment.TopCenter)
                .padding(start = 12.dp, end = 12.dp, top = safeTop + TargetHeight + 2.dp)
                .widthIn(max = CardWidth)
                .onGloballyPositioned { pile = it.boundsInRoot() },
                onFront = { listing = true; touched++; UiSounds.play(context, UiSounds.Cue.Spread) },
                onLess = { listing = false; touched++; UiSounds.play(context, UiSounds.Cue.Fold) },
                onClear = { dismissed = dismissed + cards.map { it.key }; close() },
                onSelect = ::select,
                onTouch = { touched++ },
                onDismiss = { item -> dismissed = dismissed + item.key; touched++; UiSounds.play(context, UiSounds.Cue.Dismiss) })
        }
    }
}

/**
 * The glass pile under the capsule (Liquid Glass Toast): newest in front, the next two 5 % smaller each and showing a
 * 10 dp rim. Pressing the front card opens the pile into a list under "Kabar"; every card follows a finger sideways and
 * goes past a quarter of its width, dissolving where it stands (text blurs, glass fades as it grows a little, 150 ms).
 */
@Composable private fun IslandPile(cards: List<IslandNews>, open: Boolean, listing: Boolean, still: Boolean, modifier: Modifier,
                                   onFront: () -> Unit, onLess: () -> Unit, onClear: () -> Unit, onSelect: (PlantUnit) -> Unit,
                                   onTouch: () -> Unit, onDismiss: (IslandNews) -> Unit) {
    val p = palette
    val density = LocalDensity.current
    val context = LocalContext.current
    val list = remember { Animatable(if (listing) 1f else 0f) }
    LaunchedEffect(listing, still) { if (still) list.snapTo(if (listing) 1f else 0f) else list.animateTo(if (listing) 1f else 0f, tween(350, easing = IslandEase)) }
    val shown = remember { Animatable(if (open && still) 1f else 0f) }
    LaunchedEffect(open, still) {
        if (open && !still) UiSounds.play(context, UiSounds.Cue.Arrive)
        shown.animateTo(if (open) 1f else 0f, if (still) tween(150) else tween(if (open) 200 else 145, easing = EaseOut))
    }
    if (!open && shown.value == 0f) return
    val shape = RoundedCornerShape(22.dp)
    val backdrop = LocalShellBackdrop.current
    val glass = if (backdrop == null) Modifier.background(p.cell.copy(alpha = .97f), shape)
    else Modifier.drawBackdrop(backdrop = backdrop, shape = { shape }, effects = { vibrancy(); blur(10.25.dp.toPx()) },
        onDrawSurface = { drawRect(p.cell.copy(alpha = if (p.dark) .78f else .64f)) }, shadow = null, highlight = null)
    val n = cards.size
    with(density) {
        val cardH = CardHeight.toPx(); val pitch = (CardHeight + CardGap).toPx(); val listTop = ListTop.toPx()
        val folded = cardH + Rim.toPx() * min(2, n - 1)
        val opened = listTop + pitch * (n - 1) + cardH
        Box(modifier.fillMaxWidth().testTag("island-stack").heightIn(max = 420.dp)
            .verticalScroll(rememberScrollState(), enabled = listing)
            .layout { measurable, constraints ->
                val h = (folded + (opened - folded) * list.value).roundToInt()
                val placeable = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                layout(placeable.width, h) { placeable.place(0, 0) }
            }.graphicsLayer { alpha = shown.value }) {
            // The heading now sits over the page title. Give it the same contrast as the cards.
            if (list.value > 0f) Row(Modifier.fillMaxWidth().height(TargetHeight).graphicsLayer {
                alpha = list.value; translationY = -8.dp.toPx() * (1f - list.value)
            }.then(glass).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Kabar", Modifier.weight(1f).semantics { heading() },
                    style = T.headline.copy(fontSize = capped(16, 1.2f), lineHeight = capped(21, 1.2f)),
                    color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                PillButton("Ringkas", onLess)
                Spacer(Modifier.width(4.dp))
                PillButton("Bersihkan", onClear)
            }
            cards.forEachIndexed { order, item ->
                key(item.key) {
                    PileCard(item, order, open, listing, still, glass, shape,
                        onTap = { if (listing) onSelect(item.unit) else onFront() }, onTouch = onTouch, onDismiss = { onDismiss(item) })
                }
            }
        }
    }
}

@Composable private fun PillButton(text: String, onClick: () -> Unit) {
    val p = palette
    Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, Modifier.background(p.cell.copy(alpha = .72f), RoundedCornerShape(50))
            .border(1.dp, Color.White.copy(alpha = if (p.dark) .22f else .85f), RoundedCornerShape(50))
            .padding(horizontal = 11.dp, vertical = 8.dp), style = T.footnote.copy(fontWeight = FontWeight.Medium,
                fontSize = capped(13, 1.2f), lineHeight = capped(18, 1.2f)), maxLines = 1, color = p.ink)
    }
}

@Composable private fun PileCard(item: IslandNews, order: Int, open: Boolean, listing: Boolean, still: Boolean,
                                 glass: Modifier, shape: RoundedCornerShape,
                                 onTap: () -> Unit, onTouch: () -> Unit, onDismiss: () -> Unit) {
    val p = palette
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    // Each card comes up once, one after another (150 ms + 165 ms per place), on the arrival spring.
    val enter = remember { Animatable(if (still) 1f else 0f) }
    val fade = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(open, still) {
        if (!open) return@LaunchedEffect
        if (still) { enter.snapTo(1f); fade.animateTo(1f, tween(150)); return@LaunchedEffect }
        delay(150L + 165L * order.coerceAtMost(2))
        launch { fade.animateTo(1f, tween(200, easing = EaseOut)) }
        enter.animateTo(1f, arrival())
    }
    // A list opened mid-entrance lands at once (the study's stopStackEntrance).
    LaunchedEffect(listing) { if (listing && enter.value < 1f) { enter.stop(); enter.snapTo(1f); fade.snapTo(1f) } }
    // Cards step into the list 55 ms apart and back into the pile together.
    val lay = remember { Animatable(if (listing) 1f else 0f) }
    LaunchedEffect(listing, still) {
        if (still) lay.snapTo(if (listing) 1f else 0f)
        else lay.animateTo(if (listing) 1f else 0f, tween(350, delayMillis = if (listing) 55 * order else 0, easing = IslandEase))
    }
    val drag = remember { Animatable(0f) }
    val exit = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(0f) }
    // Written by the layer, read by the gesture: a plain holder, so drawing never schedules a recomposition.
    val width = remember { FloatArray(1) { 1f } }
    val front = order == 0
    val active = front || listing
    fun leave(direction: Float) {
        if (leaving != 0f) return
        leaving = if (direction == 0f) 1f else direction
        scope.launch {
            if (still) exit.snapTo(1f) else exit.animateTo(1f, tween(150, easing = EaseOut))
            onDismiss()
        }
    }
    val close = CustomAccessibilityAction("Tutup kabar") { leave(1f); true }
    with(density) {
        val pitch = (CardHeight + CardGap).toPx()
        Box(Modifier.fillMaxWidth().height(CardHeight)
            .graphicsLayer {
                width[0] = size.width
                val e = enter.value; val l = lay.value; val x = exit.value
                val stackY = Rim.toPx() * order.coerceAtMost(2); val stackS = 1f - .05f * order.coerceAtMost(2)
                val startY = (if (front) -8.dp else -5.dp).toPx(); val startS = if (front) .8f else stackS
                val baseY = startY + (stackY - startY) * e; val baseS = startS + (stackS - startS) * e
                val listY = ListTop.toPx() + pitch * order
                translationY = baseY + (listY - baseY) * l
                val s = (baseS + (1f - baseS) * l) * (1f + .03f * x)
                scaleX = s; scaleY = s
                transformOrigin = TransformOrigin(.5f, 1f)
                translationX = if (still) 0f else drag.value + leaving * 1.14f * size.width * x
                // Past the third card the pile waits; the list shows every card.
                alpha = fade.value * (1f - x) * (if (order > 2) l else 1f)
                if (!still && x > 0f) renderEffect = BlurEffect(10.dp.toPx() * x, 10.dp.toPx() * x)
            }
            .then(if (active) Modifier.pointerInput(item.key, listing) {
                detectHorizontalDragGestures(
                    onDragStart = { onTouch() },
                    onDragEnd = {
                        if (abs(drag.value) > width[0] * .26f) leave(sign(drag.value))
                        else scope.launch { drag.animateTo(0f, tween(210, easing = IslandEase)) }
                    },
                    onDragCancel = { scope.launch { drag.animateTo(0f, tween(210, easing = IslandEase)) } },
                ) { change, amount -> change.consume(); scope.launch { drag.snapTo(drag.value + amount) } }
            } else Modifier)
            .graphicsLayer {
                // Folded behind the front card only the lower rim shows; its words stay hidden (also from TalkBack).
                this.shape = RimShape(22.dp.toPx()) { if (front) null else 17.dp.toPx() + (CardHeight.toPx()) * lay.value }
                clip = true
            }
            .then(glass)
            .border(1.dp, Color.White.copy(alpha = if (p.dark) .25f else .87f), shape)
            .then(if (active) Modifier.clickable(role = Role.Button, onClickLabel = if (listing) "Buka pot" else "Tampilkan semua kabar") {
                onTouch(); onTap()
            }.semantics { contentDescription = item.spoken; customActions = listOf(close) }.testTag(if (front) "island-unfold" else "island-card")
            else Modifier.clearAndSetSemantics { })) {
            Box(Modifier.graphicsLayer { alpha = if (front) 1f else lay.value }) {
                CardRow(item, lay.value) { leave(1f) }
            }
        }
    }
}

/** Corners go from half the folded height (a capsule) to [open] as [grow] goes 0 to 1; never more than half the height. */
private fun islandShape(folded: Float, open: Float, grow: () -> Float) = object : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = (folded + (open - folded) * grow()).coerceAtMost(size.height / 2)
        return Outline.Rounded(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
    }
}
