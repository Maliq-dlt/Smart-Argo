package id.smartagro.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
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
    val scroll = key(index) { rememberScrollState() }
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
    val encouragement = "Terus luangkan waktu untuk tanamanmu."
    val description = when (page) {
        StoryPage.Days -> "${recap.careDays} hari merawat" + (water?.let { ". $it" } ?: "")
        StoryPage.Pot -> "${pot?.name} paling sering dirawat"
        StoryPage.Streak -> "${recap.longestStreak} hari merawat berturut-turut"
        StoryPage.Finish -> encouragement
    }
    Column(Modifier.fillMaxSize().zoom("recap")
        .pointerInput(active, scroll) {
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
                    // Claim only downward pulls at the top, before the story's scrollable text takes them.
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed) break
                        val delta = change.position - down.position
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!pulled && delta.getDistance() > viewConfiguration.touchSlop) {
                            if (scroll.canScrollBackward || delta.y <= kotlin.math.abs(delta.x)) break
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
        .background(p.canvas).systemBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            pages.indices.forEach { i ->
                Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(p.separator).drawBehind {
                    val fraction = when {
                        i < index -> 1f
                        i > index -> 0f
                        still -> 1f
                        else -> progress.value
                    }
                    drawRect(p.tint, size = Size(size.width * fraction, size.height))
                })
            }
        }
        Box(Modifier.align(Alignment.End)) { BarButton(PhosphorPaths.XBold, "Tutup rekap", ::close) }
        AnimatedContent(page, Modifier.weight(1f).fillMaxWidth().clearAndSetSemantics {
            contentDescription = description
            liveRegion = LiveRegionMode.Polite
        }, transitionSpec = {
            if (still) calm().using(null)
            else (fadeIn(tween(220, easing = Motion.EaseOut)) togetherWith fadeOut(tween(150, easing = LinearEasing))).using(null)
        }, label = "Rekap") { shown ->
            val rise = remember { Animatable(if (still || !entered) 0f else 12f) }
            LaunchedEffect(Unit) {
                entered = true
                if (rise.value > 0f) rise.animateTo(0f, tween(220, easing = Motion.EaseOut))
            }
            Column(Modifier.fillMaxSize().background(p.canvas)
                .graphicsLayer { if (!still) translationY = rise.value.dp.toPx() }
                .verticalScroll(remember { scroll }), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally) {
                when (shown) {
                    StoryPage.Days -> {
                        Nagi(Modifier.width(132.dp), face = Face.Happy)
                        RollingText(recap.careDays.toString(), T.figure, p.tint)
                        Text("hari merawat", style = T.title1, color = p.ink)
                        if (water != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                            Text("Menyiram", style = T.title3, color = p.secondary)
                            RollingText(recap.wateringCount.toString(), T.title3, p.secondary)
                            Text("kali", style = T.title3, color = p.secondary)
                        }
                    }
                    StoryPage.Pot -> if (pot != null) {
                        val plant = state.garden?.plants?.find { it.unitId == pot.id && it.endedOn == null }
                        val day = plant?.let { ChronoUnit.DAYS.between(it.plantedOn, today).toInt() }
                            ?: if (state.demo) practiceDay(pot.id) else 35
                        SpeciesPreview(plant?.species ?: SpeciesCatalog.ofCrop(pot.crop).speciesId, day,
                            Modifier.widthIn(max = 240.dp).fillMaxWidth().aspectRatio(1f))
                        Text(pot.name, style = T.largeTitle, color = p.ink, textAlign = TextAlign.Center)
                        Text("Paling sering dirawat", style = T.title3, color = p.secondary)
                    }
                    StoryPage.Streak -> {
                        val badge = streakBadge(recap.longestStreak)
                        Image(painterResource(badgeArt(badge)), null, Modifier.size(160.dp).graphicsLayer {
                            alpha = if (badge == null) .4f else 1f
                        })
                        RollingText(recap.longestStreak.toString(), T.figure, p.tint)
                        Text("hari merawat berturut-turut", style = T.title1, color = p.ink, textAlign = TextAlign.Center)
                    }
                    StoryPage.Finish -> {
                        Nagi(Modifier.width(156.dp), face = Face.Happy)
                        Text(encouragement, style = T.title1, color = p.ink, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            BarButton(PhosphorPaths.CaretLeftBold, "Sebelumnya", { move(-1) }, enabled = index > 0)
            if (page == StoryPage.Finish) PrimaryButton("Selesai", ::close)
            else BarButton(PhosphorPaths.CaretRightBold, "Berikutnya", { move(1) })
        }
    }
}
