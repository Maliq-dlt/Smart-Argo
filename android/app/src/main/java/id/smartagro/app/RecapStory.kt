package id.smartagro.app

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.em
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private enum class StoryPage { Days, Pot, Streak, Finish }

@Composable internal fun RecapStory(state: AppState, onClose: () -> Unit) {
    val today = remember { LocalDate.now() }
    val recap = remember { monthRecap(shownJournal(state, java.time.Instant.now()), today) }
    if (recap == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val pot = remember { state.units.find { it.id == recap.topPotId } }
    val pages = remember { StoryPage.entries.filter { it != StoryPage.Pot || pot != null } }
    val p = palette
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val active = state.screen == Screen.Recap
    var index by remember { mutableIntStateOf(0) }
    var held by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var returning by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var closing by remember { mutableStateOf(false) }
    val progress = remember(index) { Animatable(0f) }
    var entered by remember { mutableStateOf(false) }
    val threshold = with(LocalDensity.current) { 84.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }
    fun close() {
        if (!active || closing) return
        closing = true
        UiSounds.play(context, UiSounds.Cue.Close)
        onClose()
    }
    fun move(step: Int) {
        if (!active || closing) return
        val next = index + step
        if (next > pages.lastIndex) close()
        else if (next >= 0) {
            index = next
            haptics.tick()
        }
    }
    LaunchedEffect(progress, held, still, active) {
        if (still || held || !active) return@LaunchedEffect
        progress.animateTo(1f, tween(((1f - progress.value) * 5000).toInt(), easing = LinearEasing))
        move(1)
    }
    val page = pages[index]
    val water = if (recap.wateringCount > 0) "Menyiram ${recap.wateringCount} kali" else null
    val encouragement = "Terus luangkan waktu untuk tanaman Anda."
    val description = when (page) {
        StoryPage.Days -> "${recap.careDays} hari merawat" + (water?.let { ". $it" } ?: "")
        StoryPage.Pot -> "${pot?.name} paling sering dirawat"
        StoryPage.Streak -> "${recap.longestStreak} hari merawat berturut-turut"
        StoryPage.Finish -> encouragement
    }
    val species = remember(pot) {
        pot?.let { u -> state.garden?.plants?.find { it.unitId == u.id && it.endedOn == null }?.species ?: SpeciesCatalog.ofCrop(u.crop).speciesId } ?: 1
    }
    val passed = remember { if (recap.month == java.time.YearMonth.from(today)) today.dayOfMonth else recap.month.lengthOfMonth() }
    val garden = remember(state.garden, state.units) {
        (listOf(PotArt.of(species)) + state.garden?.plants.orEmpty().filter { it.endedOn == null }.map { PotArt.of(it.species) } +
            state.units.map { PotArt.of(SpeciesCatalog.ofCrop(it.crop).speciesId) }).distinct().take(3)
    }
    // The first page is soil: dry at the top, soaked at the bottom, so its bottom buttons sit on dark earth.
    val ends = if (page == StoryPage.Days) DarkPalette.on(p.page) else p
    Box(Modifier.fillMaxSize().zoom("recap")
        .pointerInput(active) {
            val tracker = VelocityTracker()
            awaitEachGesture {
                val down = awaitFirstDown(false, PointerEventPass.Initial)
                held = true
                returning?.cancel()
                val start = drag
                tracker.resetTracking()
                tracker.addPosition(down.uptimeMillis, down.position)
                var pulled = false
                var velocity = 0f
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        val delta = change.position - down.position
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!pulled && delta.getDistance() > viewConfiguration.touchSlop) {
                            if (delta.y <= kotlin.math.abs(delta.x)) break
                            pulled = true
                        }
                        if (pulled) {
                            change.consume()
                            drag = (start + delta.y).coerceAtLeast(0f)
                        }
                        if (!change.pressed) {
                            if (pulled) velocity = tracker.calculateVelocity().y
                            if (pulled && (drag >= threshold || velocity > threshold * 8)) close()
                            break
                        }
                    }
                } finally {
                    held = false
                    if (!closing && drag > 0f) returning = scope.launch {
                        animate(drag, 0f, velocity, Motion.element()) { value, _ -> drag = value.coerceAtLeast(0f) }
                    }
                }
            }
        }.pointerInput(active) {
            detectTapGestures(onLongPress = {}, onTap = { move(if (it.x < size.width / 2f) -1 else 1) })
        }.graphicsLayer { if (!still) translationY = drag }
        .page(p)) {
        AnimatedContent(page, Modifier.fillMaxSize().clearAndSetSemantics {
            contentDescription = description
            liveRegion = LiveRegionMode.Polite
        }, transitionSpec = {
            if (still) calm().using(null)
            else (fadeIn(tween(420, easing = Motion.EaseOut)) togetherWith fadeOut(tween(420, easing = LinearEasing))).using(null)
        }, label = "Rekap") { shown ->
            // Each scene arrives once: water rises, the pot steps closer, the string is threaded.
            val arrive = remember { Animatable(if (still) 1f else 0f) }
            LaunchedEffect(Unit) { arrive.animateTo(1f, settle(if (shown == StoryPage.Pot) .9f else 1.7f)) }
            when (shown) {
                StoryPage.Days -> SoilScene(recap, passed, { arrive.value }, { progress.value })
                StoryPage.Pot -> PotScene(pot?.name.orEmpty(), PotArt.of(species)) { arrive.value }
                StoryPage.Streak -> StringScene(recap.longestStreak) { arrive.value }
                StoryPage.Finish -> FinishScene(recap.waterMl, encouragement, garden) { arrive.value }
            }
        }
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 20.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pages.indices.forEach { i ->
                    Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(p.fill).drawBehind {
                        val fraction = when {
                            i < index -> 1f
                            i > index -> 0f
                            still -> 1f
                            else -> progress.value
                        }
                        drawRect(p.ink, size = Size(size.width * fraction, size.height))
                    })
                }
            }
            Box(Modifier.align(Alignment.End).padding(top = 4.dp)) { BarButton(PhosphorPaths.XBold, "Tutup rekap", ::close) }
            Spacer(Modifier.weight(1f))
            CompositionLocalProvider(LocalPalette provides ends) {
                Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    BarButton(PhosphorPaths.CaretLeftBold, "Sebelumnya", { move(-1) }, enabled = index > 0)
                    if (page == StoryPage.Finish) PrimaryButton("Selesai", ::close)
                    else BarButton(PhosphorPaths.CaretRightBold, "Berikutnya", { move(1) })
                }
            }
        }
    }
}

/** What every scene keeps free at the bottom for the two buttons. */
private val Foot = 92.dp
private val Cream = Color(0xFFFFF6EA)
@Composable private fun giant() = T.figure.copy(fontSize = capped(128, 1.15f), lineHeight = capped(128, 1.15f), fontWeight = FontWeight.SemiBold, letterSpacing = (-.055).em)

/**
 * The month as earth: the more of its days were cared for, the higher the soaked soil stands. It keeps between a third and
 * four fifths of the page, so the number always lies on wet earth and the top always stays dry.
 */
@Composable private fun SoilScene(recap: MonthRecap, passed: Int, arrive: () -> Float, time: () -> Float) {
    val res = LocalContext.current.resources
    val soil by produceState<Pair<ImageBitmap, ImageBitmap>?>(null) {
        value = withContext(Dispatchers.IO) { ImageBitmap.imageResource(res, R.drawable.soil_tall_dry) to ImageBitmap.imageResource(res, R.drawable.soil_tall_wet) }
    }
    val dark = palette.dark
    val level = (recap.careDays / passed.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) * .44f + .34f
    val edge = remember { Path() }
    Box(Modifier.fillMaxSize().drawBehind {
        val (dry, wet) = soil ?: return@drawBehind
        fun cover(image: ImageBitmap) {
            val k = max(size.width / image.width, size.height / image.height)
            drawImage(image, dstOffset = IntOffset(((size.width - image.width * k) / 2).roundToInt(), ((size.height - image.height * k) / 2).roundToInt()),
                dstSize = IntSize((image.width * k).roundToInt(), (image.height * k).roundToInt()), filterQuality = FilterQuality.Medium)
        }
        cover(dry)
        val y = size.height * (1f - level * arrive())
        val swell = 5.dp.toPx()
        edge.rewind(); edge.moveTo(0f, size.height)
        for (i in 0..24) { val x = i / 24f; edge.lineTo(x * size.width, y + swell * sin(x * 5.2f + time() * 5f) * (.55f + .45f * cos(x * 2.1f - time() * 3f))) }
        edge.lineTo(size.width, size.height); edge.close()
        clipPath(edge) { cover(wet) }
        // Capillary shade above the water, and night over all of it in the dark appearance.
        drawPath(edge, Color(0xFF2E2018), alpha = .35f, style = Stroke(7.dp.toPx()))
        if (dark) drawRect(Color(0xFF0E0906), alpha = .42f)
    }) {
        Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = Foot)
            .graphicsLayer { alpha = ((arrive() - .45f) / .4f).coerceIn(0f, 1f) }) {
            Text(recap.careDays.toString(), style = giant(), color = Cream)
            Text("dari $passed hari Anda merawat", style = T.title2, color = Cream)
            if (recap.wateringCount > 0) Text("${recap.wateringCount} kali menyiram", Modifier.padding(top = 4.dp), style = T.body, color = Cream)
        }
    }
}

/** The pot looked after most, whole, on its own colour, as it stands on Hari ini. */
@Composable private fun PotScene(name: String, art: PotArt, arrive: () -> Float) {
    val own = palette.on(art.ground)
    val picture = rememberPotPictures(art)?.closed
    Column(Modifier.fillMaxSize().page(own).systemBarsPadding().padding(top = 64.dp, bottom = Foot)) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val image = picture ?: return@Canvas
            val a = arrive()
            val k = min(size.width * 1.16f / image.width, size.height / image.height) * lerp(.94f, 1f, a)
            withTransform({ translate((size.width - image.width * k) / 2, size.height - image.height * k); scale(k, k, Offset.Zero) }) {
                drawImage(image, dstSize = IntSize(image.width, image.height), alpha = a.coerceIn(0f, 1f), filterQuality = FilterQuality.Medium)
            }
        }
        Text(name, Modifier.padding(horizontal = 24.dp), style = T.largeTitle, color = own.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("Paling sering dirawat", Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp), style = T.title3.copy(fontWeight = FontWeight.Normal), color = own.ink)
    }
}

/** Days in a row as porcelain beads on one hanging string, a bead for each day. */
@Composable private fun StringScene(days: Int, arrive: () -> Float) {
    val own = palette.on(Ground.Terakota)
    Column(Modifier.fillMaxSize().page(own).systemBarsPadding().padding(top = 64.dp, bottom = Foot)) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val n = days.coerceIn(1, 31)
            val drop = size.height * .74f
            // A hanging string, from above one corner to above the other.
            fun at(u: Float): Offset { val x = u * 2 - 1; return Offset(size.width * (.5f + .56f * x), size.height * .1f + drop * (1f - x * x)) }
            val steps = 120
            val length = FloatArray(steps + 1)
            for (i in 1..steps) length[i] = length[i - 1] + (at(i / steps.toFloat()) - at((i - 1) / steps.toFloat())).getDistance()
            fun along(d: Float): Offset { var i = 0; while (i < steps - 1 && length[i + 1] < d) i++; return at((i + ((d - length[i]) / (length[i + 1] - length[i])).coerceIn(0f, 1f)) / steps) }
            val whole = length[steps]
            val r = min(19.dp.toPx(), whole * .86f / n / 2f)
            val thread = Path().apply { moveTo(at(0f).x, at(0f).y); for (i in 1..steps) at(i / steps.toFloat()).let { lineTo(it.x, it.y) } }
            drawPath(thread, own.ink, alpha = .55f, style = Stroke(1.3.dp.toPx()))
            val a = arrive()
            for (i in 0 until n) {
                // Threaded from the middle outwards: every bead slides in along the string from the right.
                val shown = ((a * (n + 5) - i) / 5f).coerceIn(0f, 1f)
                if (shown <= 0f) continue
                val rest = whole / 2 + (i - (n - 1) / 2f) * r * 2.04f
                val c = along(lerp(min(whole, rest + 90.dp.toPx()), rest, shown))
                bead(c, r, shown, if (own.dark) .22f else 0f)
            }
        }
        Text(days.toString(), Modifier.padding(start = 24.dp), style = giant(), color = own.ink)
        Text("hari merawat berturut-turut", Modifier.padding(horizontal = 24.dp), style = T.title2, color = own.ink)
    }
}

/** One glazed bead, lit from the upper left like everything else in the app. */
private fun DrawScope.bead(c: Offset, r: Float, alpha: Float, dim: Float) {
    drawCircle(Brush.radialGradient(listOf(Color(0x40301408), Color.Transparent), c + Offset(r * .3f, r * .62f), r * 1.35f), r * 1.35f, c + Offset(r * .3f, r * .62f), alpha = alpha)
    drawCircle(Brush.radialGradient(0f to Color(0xFFFFFDF8), .45f to Color(0xFFF6EADB), .85f to Color(0xFFD9BFA8), 1f to Color(0xFFC49F86), center = c - Offset(r * .32f, r * .38f), radius = r * 1.5f), r, c, alpha = alpha)
    drawCircle(Color.White, r * .17f, c - Offset(r * .38f, r * .44f), alpha = .9f * alpha)
    if (dim > 0f) drawCircle(Color(0xFF1A0D07), r, c, alpha = dim * alpha)
}

/** The last word: the garden standing together, Nagi in front of it, and how much water it got. */
@Composable private fun FinishScene(waterMl: Double, line: String, arts: List<PotArt>, arrive: () -> Float) {
    val p = palette
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(top = 64.dp, bottom = Foot)) {
        val pots = arts.map { rememberClosedPot(it) }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Canvas(Modifier.fillMaxSize()) {
                val a = arrive()
                // The first pot in front, the others behind its shoulders.
                for (i in pots.indices.reversed()) {
                    val image = pots[i] ?: continue
                    val side = when (i) { 0 -> if (pots.size == 1) 0f else .12f; 1 -> -.25f; else -> .40f }
                    val k = min(size.width * (if (i == 0) .92f else .74f) / image.width, size.height / image.height)
                    val x = size.width * (.5f + side) - image.width * k / 2
                    val y = size.height - image.height * k - (if (i == 0) 0f else 26.dp.toPx()) + (1f - a) * (14 + i * 8).dp.toPx()
                    withTransform({ translate(x, y); scale(k, k, Offset.Zero) }) {
                        drawImage(image, alpha = (a * 1.5f - i * .2f).coerceIn(0f, 1f), filterQuality = FilterQuality.Medium)
                    }
                }
            }
            Nagi(Modifier.align(Alignment.BottomStart).padding(start = 24.dp).width(92.dp), face = Face.Happy)
        }
        Column(Modifier.padding(horizontal = 24.dp)) {
            if (waterMl >= 100) {
                Text(formatLitres(waterMl), Modifier.padding(top = 10.dp), style = giant(), color = p.ink)
                Text("liter air untuk kebun Anda", style = T.title2, color = p.ink)
            }
            Text(line, Modifier.padding(top = 8.dp), style = if (waterMl >= 100) T.body else T.title1, color = if (waterMl >= 100) p.secondary else p.ink)
        }
    }
}

internal fun formatLitres(ml: Double): String = (ml / 1000).let { l -> if (l >= 10 || l % 1.0 < .05) l.roundToInt().toString() else String.format(java.util.Locale.forLanguageTag("id"), "%.1f", l) }
