package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.launch

internal enum class Hold { Rest, Pull, Cancel, Open }
internal fun holdAt(ms: Long, moved: Boolean) = when {
    moved -> Hold.Cancel
    ms >= 450 -> Hold.Open
    ms >= 120 -> Hold.Pull
    else -> Hold.Rest
}

internal enum class PotAction(val title: String) {
    Water("Sudah disiram"), Pin("Sematkan di bilah atas"), Unpin("Lepas dari bilah atas"), Open("Buka pot")
}

internal fun potActions(thirsty: Boolean, waiting: Boolean, pinned: Boolean) = buildList {
    if (thirsty && !waiting) add(PotAction.Water)
    add(if (pinned) PotAction.Unpin else PotAction.Pin)
    add(PotAction.Open)
}

internal fun hitAction(rows: Map<PotAction, Rect>, point: Offset) = rows.entries.firstOrNull { point in it.value }?.key

internal class PeekState {
    var restored = false
    var source by mutableStateOf<Pot?>(null)
    var anchor = Rect.Zero
    val rows = mutableMapOf<PotAction, LayoutCoordinates>()
    val targets = mutableMapOf<PotAction, Rect>()
    var hovered by mutableStateOf<PotAction?>(null)
    var closing by mutableStateOf(false)
    var selected: PotAction? = null

    fun close(action: PotAction? = null) {
        if (closing) return
        selected = action
        closing = true
    }
}

internal class PeekHost(val peek: PeekState, val state: AppState, val model: AgroViewModel) {
    fun actions(pot: Pot) = potActions(pot.attention == Attention.NeedsWater && pot.care.check == null, pot.awaitingReading, state.islandUnitId == pot.unitId)
    fun enabled(action: PotAction) = when (action) {
        PotAction.Water -> !state.busy && state.pendingCare == null
        PotAction.Open -> true
        else -> (state.demo || state.cachedAt == null && !state.busy) && (Appearance.island || action == PotAction.Unpin)
    }

    fun run(pot: Pot, action: PotAction) {
        val id = pot.unitId ?: return
        if (action !in actions(pot) || !enabled(action) || state.units.none { it.id == id }) return
        when (action) {
            PotAction.Water -> model.recordCareWithUndo(id, "watering", null)
            PotAction.Open -> pot.open()
            else -> model.setIslandPin(id, action == PotAction.Pin)
        }
    }
}

internal val LocalPeek = compositionLocalOf<PeekHost> { error("Outside home") }

@Composable internal fun Modifier.potHold(pot: Pot): Modifier {
    if (pot.unitId == null) return this
    val host = LocalPeek.current
    val peek = host.peek
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    val bounds = remember { mutableStateOf(Rect.Zero) }
    val show by rememberUpdatedState {
        if (peek.source == null) {
            peek.restored = false
            peek.anchor = bounds.value
            peek.source = pot
            haptics.tick()
            UiSounds.play(context, UiSounds.Cue.Open)
        }
    }
    return onGloballyPositioned { bounds.value = Rect(it.positionOnScreen(), it.size.toSize()) }
        .semantics {
            customActions = listOf(CustomAccessibilityAction("Intip pot") { show(); true }) +
                host.actions(pot).filter(host::enabled).map { CustomAccessibilityAction(it.title) { host.run(pot, it); true } }
        }
        .pointerInput(pot.id, still) {
            awaitEachGesture {
                val down = awaitFirstDown(false, PointerEventPass.Initial)
                val origin = bounds.value.topLeft
                val start = android.os.SystemClock.uptimeMillis()
                try {
                    var phase = Hold.Rest
                    var elapsed = 0L
                    while (phase != Hold.Open) {
                        val until = if (phase == Hold.Rest) 120L else 450L
                        val change = withTimeoutOrNull(until - elapsed) {
                            awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
                        }
                        if (change != null && !change.pressed) return@awaitEachGesture
                        elapsed = if (change == null) until else maxOf(elapsed, android.os.SystemClock.uptimeMillis() - start, change.uptimeMillis - down.uptimeMillis)
                        val next = holdAt(elapsed, change != null && (change.position - down.position).getDistance() > viewConfiguration.touchSlop)
                        if (next == Hold.Cancel) return@awaitEachGesture
                        if (next == Hold.Pull && phase == Hold.Rest && !still) scope.launch {
                            pull.animateTo(1f, tween(330, easing = Motion.Emphasized))
                        }
                        phase = next
                    }
                    show()
                    var moved = false
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        moved = moved || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        peek.targets.clear()
                        for ((action, row) in peek.rows) if (row.isAttached) {
                            val corner = Offset(row.size.width.toFloat(), row.size.height.toFloat())
                            peek.targets[action] = Rect(row.positionOnScreen(), row.localToScreen(corner))
                        }
                        val hit = if (moved) hitAction(peek.targets, origin + change.position) else null
                        if (hit != peek.hovered && hit != null) haptics.tick()
                        peek.hovered = hit
                        if (!change.pressed) {
                            if (hit != null) peek.close(hit)
                            break
                        }
                    }
                } finally {
                    peek.hovered = null
                    if (!still) scope.launch { pull.animateTo(0f, tween(150, easing = Motion.Emphasized)) }
                }
            }
        }
        .graphicsLayer { scaleX = if (still) 1f else 1f - .035f * pull.value; scaleY = scaleX }
}

@Composable internal fun PotPeek(host: PeekHost, pot: Pot, sentence: String) {
    val peek = host.peek
    val latest by rememberUpdatedState { peek.selected?.let { host.run(pot, it) } }
    val p = palette
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val fade = remember { Animatable(if (peek.restored) 1f else 0f) }
    val card = remember { Animatable(if (peek.restored) 1f else 0f) }
    val menu = remember { Animatable(if (peek.restored) 1f else 0f) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(peek.closing, still) {
        if (!peek.closing) {
            launch { fade.animateTo(1f, Motion.fade(if (still) Motion.REDUCED_FADE else 220)) }
            if (!still) {
                launch { card.animateTo(1f, Motion.screen()) }
                kotlinx.coroutines.delay(40)
                menu.animateTo(1f, Motion.screen())
            }
        } else {
            UiSounds.play(context, UiSounds.Cue.Close)
            val exit = tween<Float>(if (still) Motion.REDUCED_FADE else 150, easing = Motion.Emphasized)
            launch { card.animateTo(0f, exit) }
            launch { menu.animateTo(0f, exit) }
            fade.animateTo(0f, exit)
            peek.source = null
            peek.rows.clear()
            peek.targets.clear()
            latest()
            peek.closing = false
            peek.selected = null
        }
    }
    @Composable fun surface(progress: Animatable<Float, *>): Modifier {
        val target = remember { mutableStateOf(Rect.Zero) }
        return Modifier.onGloballyPositioned { target.value = Rect(it.positionOnScreen(), it.size.toSize()) }.graphicsLayer {
            val end = target.value
            val t = if (still) 1f else progress.value.coerceIn(0f, 1f)
            alpha = if (still) fade.value else minOf(t * 3, fade.value)
            if (!end.isEmpty && !still && !peek.restored) {
                val start = peek.anchor
                translationX = (start.center.x - end.center.x) * (1 - t)
                translationY = (start.center.y - end.center.y) * (1 - t)
                scaleX = t + (1 - t) * start.width / end.width
                scaleY = t + (1 - t) * start.height / end.height
            }
        }
    }
    Popup(alignment = Alignment.Center, onDismissRequest = { peek.close() }, properties = PopupProperties(focusable = true)) {
        val scroll = rememberScrollState()
        BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = "Intip pot" }.pointerInput(scroll) {
            awaitEachGesture {
                val down = awaitFirstDown(false)
                if (scroll.value != 0) return@awaitEachGesture
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val delta = change.position - down.position
                    if (delta.y > 48.dp.toPx() && delta.y > kotlin.math.abs(delta.x)) {
                        change.consume()
                        peek.close()
                        break
                    }
                    if (!change.pressed) break
                }
            }
        },
            contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = fade.value }.background(Color.Black.copy(alpha = .32f))) // same dim as AgroSheet; a light ink would wash the page out in dark mode
            Column(Modifier.fillMaxWidth().verticalScroll(scroll).heightIn(min = maxHeight)
                .pointerInput(Unit) { detectTapGestures { peek.close() } }.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                Column(surface(card).widthIn(max = 360.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } }.clip(RoundedCornerShape(28.dp)).background(p.cell).padding(16.dp)) {
                    val render = renderFor(pot.species, pot.day)
                    val plant = Modifier.fillMaxWidth().height(if (largeText()) 96.dp else 144.dp)
                        .clip(RoundedCornerShape(22.dp)).background(p.soft)
                    if (render != null) PlantStage(render, plant, rememberSway(), breeze = true)
                    else PlantScene(plant, onion = pot.species == 2, speciesId = pot.species, day = pot.day, moisture = pot.moisture, cutaway = true)
                    Text(pot.name, Modifier.padding(top = 12.dp), style = T.title3, color = p.ink)
                    RollingPercent(pot.moisture)
                    Text(sentence, style = T.body, color = p.ink)
                }
                Column(surface(menu).widthIn(max = 360.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.cell)) {
                    host.actions(pot).forEach { action ->
                        key(action) {
                            val enabled = host.enabled(action)
                            DisposableEffect(enabled) { onDispose { peek.rows.remove(action) } }
                            Cell(action.title, Modifier.onGloballyPositioned {
                                if (enabled) peek.rows[action] = it
                            }.then(if (peek.hovered == action) Modifier.background(p.pressed) else Modifier),
                                enabled = enabled, chevron = false, onClick = { peek.close(action) })
                        }
                    }
                    Cell("Tutup", Modifier.focusRequester(focus), chevron = false, onClick = { peek.close() })
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
            }
        }
    }
}
