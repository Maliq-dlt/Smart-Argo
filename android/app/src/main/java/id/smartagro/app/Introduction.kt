package id.smartagro.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What Nagi calls the owner: the first word of the name they gave. */
internal fun firstName(name: String) = name.trim().substringBefore(' ').takeIf { it.isNotEmpty() }

/** What the soil of the practice pot asks for: -1 water, 0 nothing, 1 patience. The bounds belong to the picture, not to a sensor. */
internal fun soilAsks(level: Float) = when { level < .34f -> -1; level > .74f -> 1; else -> 0 }

/** What Nagi says about that soil, and what he will do about it from now on. */
internal fun introWords(asks: Int) = when (asks) {
    -1 -> "Tanahnya kering." to "Kalau sudah begini, aku kabari untuk menyiram."
    1 -> "Terlalu basah." to "Tunggu sampai airnya turun, jangan disiram dulu."
    else -> "Lembapnya pas." to "Tidak perlu apa-apa. Aku tidak akan mengganggu."
}

/**
 * What a new account meets once: the label of its own garden, written while the name is typed, and a pot whose water moves
 * under the finger while Nagi says what he would do about it. Two steps, each of which is tried rather than read.
 */
@Composable internal fun Introduction(state: AppState, model: AgroViewModel) {
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    var watering by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf(state.displayName) }
    BackHandler(watering) { watering = false }
    val next = { if (name.isNotBlank()) { UiSounds.play(context, UiSounds.Cue.Open); watering = true } }
    Box(Modifier.fillMaxSize().page(palette)) {
        AnimatedContent(watering, Modifier.fillMaxSize(), transitionSpec = {
            fadeIn(tween(if (still) Motion.REDUCED_FADE else 420)) togetherWith fadeOut(tween(if (still) Motion.REDUCED_FADE else 260))
        }, label = "Perkenalan") { pot ->
            if (pot) TryThePot(firstName(name), { watering = false }) { model.finishIntro(name) }
            else NameTheGarden(name, { if (it.length <= 40) name = it }, { model.finishIntro(null) }, next)
        }
    }
}

@Composable private fun NameTheGarden(name: String, onName: (String) -> Unit, onSkip: () -> Unit, onNext: () -> Unit) {
    val p = palette
    val focus = LocalFocusManager.current
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val tall = maxHeight
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = tall)) {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.End) { PlainButton("Lewati", onSkip) }
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text("Kebun ini milik siapa?", Modifier.semantics { heading() }, style = T.title1, color = p.ink)
                Text("Namanya tertulis di label ini. Bisa diganti nanti di Akun.", Modifier.padding(top = 6.dp), style = T.callout, color = p.secondary)
            }
            Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
            NameLabel(name.ifBlank { "Nama Anda" }, "kebun baru", "Tulis nama", { focus.moveFocus(FocusDirection.Down) }, rememberNow())
            Spacer(Modifier.weight(1f).heightIn(min = 12.dp))
            Group(Modifier.padding(horizontal = 16.dp)) {
                FieldRow("Nama", name, onName, placeholder = "Nama panggilan", type = ContentType.PersonFullName, capitalize = true, ime = ImeAction.Done, onIme = onNext)
            }
            PrimaryButton("Lanjut", onNext, Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp).fillMaxWidth(), enabled = name.isNotBlank())
        }
    }
}

@Composable private fun TryThePot(who: String?, onBack: () -> Unit, onDone: () -> Unit) {
    val p = palette
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val water = remember { Animatable(.16f) }
    val asks by remember { derivedStateOf { soilAsks(water.value) } }
    var last by remember { mutableIntStateOf(asks) }
    LaunchedEffect(asks) {
        if (asks != last) { last = asks; haptics.tick(); UiSounds.play(context, if (asks == 0) UiSounds.Cue.Watered else UiSounds.Cue.Step) }
    }
    val stage = remember { LensStage(0, false).apply { rowHeight = 1f } }
    val pots = remember { listOf(LensPot("perkenalan", PotArt.Cabai) { water.value }) }
    val dark = if (p.dark) 1f else 0f
    fun set(to: Float) { scope.launch { water.snapTo(to.coerceIn(.04f, .96f)) } }
    // The first time the water rises by itself, so it is clear what a finger can do.
    LaunchedEffect(Unit) { if (still) water.snapTo(.5f) else { delay(1_400); water.animateTo(.55f, settle(2.2f)) } }
    Box(Modifier.fillMaxSize()) {
        // The pot stands between the words and the button; both are measured, so large text never runs into it.
        LensCanvas(pots, stage, { dark }, { 0f }, Modifier.matchParentSize())
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().onSizeChanged { stage.titleBottom = it.height.toFloat() }) {
                Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 4.dp)) { PlainButton("Kembali", onBack) }
                val (title, body) = introWords(asks)
                Column(Modifier.padding(horizontal = 24.dp).fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                    Text(title, style = T.title1, color = p.ink)
                    Text(body, Modifier.padding(top = 6.dp), style = T.callout, color = p.secondary, minLines = 2)
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { stage.homeRow = stage.titleBottom + it.height }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, moved -> change.consume(); set(water.value - moved / (size.height * .55f)) }
                }
                .progressSemantics(water.value)
                .semantics { contentDescription = "Air di dalam pot"; setProgress { set(it); true } }) {
                Nagi(Modifier.align(Alignment.BottomStart).padding(start = 14.dp).width(76.dp).nagiSeat("intro"), face = if (asks == 0) Face.Happy else Face.Worried, look = 1f)
            }
            Text("Geser naik atau turun pada pot untuk mengubah airnya.", Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
                style = T.subhead, color = p.secondary, textAlign = TextAlign.Center)
            PrimaryButton(who?.let { "Siap, $it" } ?: "Ke Hari ini", onDone, Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp).fillMaxWidth())
        }
    }
}

/**
 * A mascot's speech bubble: a raised card with a soft tail on its top edge, pointing up at whoever speaks. [tailX] is
 * the tail's x in the bubble (read while drawing, so it can follow a moving speaker); null centers it.
 */
@Composable internal fun SpeechBubble(modifier: Modifier = Modifier, tailX: (() -> Float)? = null, content: @Composable ColumnScope.() -> Unit) {
    val fill = palette.raised
    val path = remember { Path() }
    Column(modifier.padding(top = 10.dp).drawBehind {
        val r = 22.dp.toPx()
        val half = 10.dp.toPx()
        val tip = 10.dp.toPx()
        val x = (tailX?.invoke() ?: (size.width / 2f)).coerceIn(r + half, size.width - r - half)
        path.reset()
        path.addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
        path.moveTo(x - half, 1f)
        path.cubicTo(x - half * .45f, 1f, x - 2.dp.toPx(), -tip + 1.5.dp.toPx(), x, -tip)
        path.cubicTo(x + 2.dp.toPx(), -tip + 1.5.dp.toPx(), x + half * .45f, 1f, x + half, 1f)
        path.close()
        drawPath(path, fill)
    }.padding(horizontal = 18.dp, vertical = 14.dp), content = content)
}
