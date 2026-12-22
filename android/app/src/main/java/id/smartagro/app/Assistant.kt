package id.smartagro.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Nagi speaks for actions (water, care), Ritsu for the data. */
internal enum class Speaker(val label: String) { Nagi("Nagi"), Ritsu("Ritsu") }

/** What a mascot knows about one pot when it speaks: the same numbers and words the screens show, nothing made up. */
internal data class PotFacts(
    val name: String, val species: String, val speciesId: Int, val day: Int?, val phase: String?,
    val moisture: Double?, val word: Word?, val temperature: Double?, val hot: Boolean, val ph: Double?, val phWord: Word?,
    /** Share of the shown range the moisture sat within its reference, and that range in words ("24 jam", "7 hari"). */
    val okShare: Float?, val range: String?,
    /** What to check before watering, when the rule doubts the reading. */
    val check: String? = null,
) {
    val reading get() = moisture != null || temperature != null || ph != null
}

/** The facts of [unit]: its readings now, its species and day, and (when its history is the one loaded) its share in range. */
internal fun potFacts(state: AppState, unit: PlantUnit, now: Instant): PotFacts {
    val h = health(state, unit, now)
    val cycle = state.garden?.plants?.firstOrNull { it.unitId == unit.id && it.endedOn == null }
    val species = cycle?.let { SpeciesCatalog.byCode(it.species) } ?: SpeciesCatalog.ofCrop(unit.crop)
    val day = cycle?.let { ChronoUnit.DAYS.between(it.plantedOn, LocalDate.now()).toInt().coerceAtLeast(0) } ?: practiceDay(unit.id).takeIf { state.demo }
    val carePlant = state.carePlants.firstOrNull { it.unitId == unit.id }
    val ref = liveReferenceFor(species, carePlant, state.demo) ?: species.takeIf { it.curated }?.let { referenceFor(it.speciesId) }
    val window = chartWindow(state)
    val share = if (ref != null && window != null && state.selectedUnit?.id == unit.id && state.historyLoaded)
        zoneSplit(state.history, Sensor.Moisture, ref, window).takeIf { it.total > 0 }?.let { it.share(it.ok) } else null
    return PotFacts(unit.name, species.name, species.speciesId, day, day?.let { phaseAt(species.phases, it) },
        h.moisture, moistureWord(h.moisture, ref), h.temperature, ref != null && h.temperature != null && h.temperature >= ref.hotC,
        h.ph, phWord(h.ph, ref), share, state.historyRange.label, checkFirst(state, unit.id))
}

private fun pct(v: Double) = "${v.roundToInt()}%"

/** One sentence on the pot now, the one a tap on Nagi says first. */
internal fun summaryLine(f: PotFacts): String {
    val m = f.moisture
    return when {
        !f.reading -> "Aku belum dapat kabar dari ${f.name}. Periksa daya dan Wi-Fi alatnya, ya."
        m == null -> "Sensor lembap ${f.name} belum siap. Suhu dan pH tetap kupantau."
        f.word?.tone == Tone.Dry && f.check != null -> "Tanah ${f.name} terbaca kering, ${pct(m)}. ${f.check}, ya."
        f.word?.text == "Kering" -> "Tanah ${f.name} kering, ${pct(m)}. Siram hari ini, ya."
        f.word?.tone == Tone.Dry -> "Tanah ${f.name} mulai kering, ${pct(m)}. Siram nanti sore."
        f.word?.tone == Tone.Wet -> "Tanah ${f.name} masih basah, ${pct(m)}. Tunda siram dulu."
        f.word?.tone == Tone.Ok -> "${f.name} aman. Tanah ${pct(m)} lembap" + (f.phase?.let { ", pas untuk tahap ${it.lowercase()}" } ?: "") + "."
        else -> "Tanah ${f.name} ${pct(m)} lembap. Aku masih mempelajari pola pot ini."
    }
}

/**
 * The face that goes with [summaryLine], so what Nagi shows and what he says agree: worried by dry or hot soil, sad with
 * no news from the pot, watchful while it dries, calm when it is fine (the happy face is kept for being tapped or carried
 * and for a watering just logged).
 */
internal fun moodFace(f: PotFacts?): Face = when {
    f == null || !f.reading -> Face.Sad
    f.word?.text == "Kering" || f.hot -> Face.Worried
    f.word?.tone == Tone.Dry -> Face.Focus
    else -> Face.Neutral
}

/** A care tip for the species' stage; plain, and true for the crop in general rather than for this pot. */
internal fun stageTip(f: PotFacts): String? = when (f.speciesId to f.phase) {
    1 to "Awal tanam", 1 to "Vegetatif" -> "Cabai muda suka tanah lembap merata dan matahari pagi."
    1 to "Berbunga" -> "Saat berbunga, jaga tanah tetap lembap. Kering lalu basah mendadak bisa membuat bunga cabai rontok."
    1 to "Berbuah" -> "Petik cabai yang sudah merah supaya buah baru terus tumbuh. Siram dengan teratur."
    2 to "Awal tanam", 2 to "Vegetatif" -> "Bawang merah suka tanah lembap tapi tidak becek. Pastikan air bisa keluar dari dasar pot."
    2 to "Pembentukan umbi" -> "Umbi sedang membesar. Siram teratur dan jangan sampai air tergenang."
    2 to "Pematangan umbi" -> "Daun yang menguning menjelang panen itu wajar. Kurangi siram supaya umbi tidak busuk."
    else -> null
}

/** What a tap says, in turn: the pot now, then a tip (Nagi) or the range in numbers (Ritsu), then how to ask more. */
internal fun mascotLines(who: Speaker, f: PotFacts?): List<String> {
    if (f == null) return listOf("Pilih satu pot dulu, nanti aku ceritakan keadaannya.")
    val ask = "Ketuk aku dua kali kalau mau bertanya."
    return when (who) {
        Speaker.Nagi -> listOfNotNull(summaryLine(f), stageTip(f), ask)
        Speaker.Ritsu -> listOfNotNull(
            f.okShare?.let { "Selama ${f.range} terakhir, tanah ${f.name} ${(it * 100).roundToInt()}% waktu ada di rentang pas." } ?: summaryLine(f),
            listOfNotNull(f.temperature?.let { "Suhu tanah ${valueWithUnit(Sensor.Temperature, it)}" }, f.ph?.let { "pH ${formatValue(Sensor.Ph, it)}" })
                .takeIf { it.isNotEmpty() }?.joinToString(", ", postfix = "."),
            ask)
    }
}

/**
 * The answer to a typed question, from the pot's data.
 * ponytail: matches words, not meaning; swap in the backend AI call (its own function and key) when that exists.
 */
internal fun answer(question: String, f: PotFacts?): String {
    if (f == null) return mascotLines(Speaker.Nagi, null).first()
    val q = question.lowercase()
    fun has(vararg words: String) = words.any { it in q }
    val m = f.moisture
    return when {
        has("pupuk") -> "Pemupukan belum tercatat untuk ${f.name}. Catat di Aktivitas setiap kali memupuk, supaya aku bisa mengingatnya."
        has("siram", "air", "kering", "basah", "lembap") -> summaryLine(f)
        has("suhu", "panas", "dingin", "hangat") -> when {
            f.temperature == null -> "Sensor suhu ${f.name} belum mengirim bacaan."
            f.hot -> "Tanah sedang panas, ${valueWithUnit(Sensor.Temperature, f.temperature)}. Pindahkan pot ke tempat teduh di siang hari."
            else -> "Suhu tanah ${valueWithUnit(Sensor.Temperature, f.temperature)}, masih di bawah batas panas."
        }
        has("ph", "asam", "basa") -> when {
            f.ph == null -> "Sensor pH ${f.name} belum mengirim bacaan."
            f.phWord == null -> "pH tanah ${formatValue(Sensor.Ph, f.ph)}. Spesies ini belum punya rentang acuan."
            else -> "pH tanah ${formatValue(Sensor.Ph, f.ph)}, ${f.phWord.text.lowercase()}."
        }
        has("panen", "kapan", "berbuah", "berbunga", "umbi", "tahap", "hari ke", "umur") -> phaseAnswer(f)
        has("layu", "kuning", "daun", "sakit", "kenapa", "hama") -> buildString {
            append("Daun layu biasanya tanda tanah terlalu kering atau terlalu panas. ")
            val now = listOfNotNull(m?.let { "tanah ${pct(it)}" }, f.temperature?.let { "suhu ${valueWithUnit(Sensor.Temperature, it)}" })
            if (now.isNotEmpty()) append("Sekarang ${now.joinToString(" dan ")}. ")
            append("Kalau tanah cukup lembap tapi daun tetap layu, periksa akar dan hama, lalu catat di Aktivitas.")
        }
        has("halo", "hai", "pagi", "siang", "sore", "malam") -> "Halo! " + summaryLine(f)
        else -> summaryLine(f) + " Aku bisa bantu soal siram, suhu, pH, dan tahap tumbuh."
    }
}

private fun phaseAnswer(f: PotFacts): String {
    val phases = SpeciesCatalog.all.firstOrNull { it.speciesId == f.speciesId }?.phases.orEmpty()
    val day = f.day ?: return "Tanggal tanam ${f.name} belum tercatat, jadi aku belum tahu tahapnya."
    val next = phases.firstOrNull { it.start > day }
    val now = "${f.name} hari ke-$day" + (f.phase?.let { ", tahap ${it.lowercase()}" } ?: "") + "."
    return when {
        f.speciesId == 2 && f.phase == "Pematangan umbi" -> "$now Panen bawang merah biasanya saat sebagian besar daun sudah menguning dan rebah."
        next != null -> "$now Tahap ${next.name.lowercase()} biasanya mulai sekitar hari ke-${next.start}, kira-kira ${next.start - day} hari lagi."
        else -> now
    }
}

// ------------------------------------------------------------------------------------------------------------ Talking

/**
 * A mascot that speaks: a tap says the next line in a bubble above it (which closes by itself, or on a tap anywhere), two
 * taps open "Tanya", and a long press still lets it be dragged.
 */
@Composable internal fun TalkingMascot(model: AgroViewModel, unitId: String?, who: Speaker, facts: () -> PotFacts?, modifier: Modifier = Modifier, face: Face = Face.Neutral,
                                     look: Float? = null, lookY: Float? = null, draggable: Boolean = true, greeting: String? = null,
                                     dismissBubble: Int = 0, onActivity: (() -> Unit)? = null, onTalkingChange: ((Boolean) -> Unit)? = null,
                                     reaction: GardenReaction? = null) {
    val owner = model.state.email
    var said by remember(owner, unitId) { mutableStateOf<String?>(null) }
    var turn by remember { mutableIntStateOf(0) }
    var asking by remember(owner, unitId) { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }
    LaunchedEffect(dismissBubble) { if (dismissBubble > 0) { dismissed = true; said = null } }
    val talking = said != null || asking
    LaunchedEffect(talking) { onTalkingChange?.invoke(talking) }
    val speak: () -> Unit = { onActivity?.invoke(); val lines = mascotLines(who, facts()); said = lines[turn % lines.size]; turn++ }
    val ask: () -> Unit = { onActivity?.invoke(); said = null; asking = true }
    // A first hello that says what he can do: skipped if the owner already dragged or tapped him before it fires.
    if (greeting != null) LaunchedEffect(greeting) { delay(1400); if (said == null && !asking && !dismissed) said = greeting }
    Box(modifier) {
        if (reaction != null) {
            ReactionMascot(reaction, who == Speaker.Ritsu, Modifier.fillMaxWidth(), face, look, lookY, ask) {
                onActivity?.invoke()
                said = it
            }
        } else when (who) {
            Speaker.Nagi -> Nagi(Modifier.fillMaxWidth(), face, look, interactive = true, onTap = speak, onDoubleTap = ask, draggable = draggable, lookY = lookY)
            Speaker.Ritsu -> Ritsu(Modifier.fillMaxWidth(), face, interactive = true, onTap = speak, onDoubleTap = ask, look = look, lookY = lookY)
        }
        SpeechBubble(said) { said = null }
    }
    if (asking) key(owner, unitId) { AskSheet(who, facts(), unitId, model.state.demo, onDismiss = { asking = false }) { topic ->
        model.askMascot(owner, requireNotNull(unitId), topic)
    } }
}

@Composable internal fun ReactionMascot(reaction: GardenReaction, water: Boolean, modifier: Modifier,
    face: Face = Face.Neutral, look: Float? = null, lookY: Float? = null, ask: (() -> Unit)? = null,
    say: ((String) -> Unit)? = null) {
    val still = LocalReducedMotion.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val p = palette
    var taps by remember { mutableIntStateOf(0) }
    var active by remember { mutableStateOf<GardenReaction?>(null) }
    val halo = remember { Animatable(1f) }
    val tone = when (active?.face) {
        Face.Worried -> p.dryInk
        Face.Surprised -> p.water
        else -> p.tint
    }
    LaunchedEffect(taps) {
        if (taps == 0) return@LaunchedEffect
        halo.snapTo(0f)
        halo.animateTo(1f, tween(if (still) Motion.REDUCED_FADE else 400, easing = LinearEasing))
        delay(1800)
        active = null
    }
    val tap: () -> Unit = {
        active = reaction
        taps++
        UiSounds.play(context, when (reaction.face) {
            Face.Happy -> UiSounds.Cue.Happy
            Face.Worried, Face.Surprised -> UiSounds.Cue.Worried
            else -> UiSounds.Cue.Open
        })
        say?.invoke(reaction.line)
    }
    Box(modifier.drawBehind {
        val t = halo.value
        if (t < 1f) drawCircle(tone, size.maxDimension * (if (still) .65f else .5f + .3f * Motion.EaseOut.transform(t)),
            alpha = .14f * (1f - t))
    }) {
        val body = Modifier.fillMaxWidth().graphicsLayer {
            if (!still) rotationZ = -5f * kotlin.math.sin(halo.value * kotlin.math.PI).toFloat()
        }
        val shown = active?.face ?: face
        if (water) Ritsu(body, shown, interactive = true, onTap = tap, onDoubleTap = ask, cheerOnTap = false, look = look, lookY = lookY)
        else Nagi(body, shown, look, interactive = true, onTap = tap, onDoubleTap = ask, cheerOnTap = false, draggable = false, lookY = lookY)
        if (say == null) SpeechBubble(active?.line) { active = null }
    }
}

/** Above the anchor when there is room, else below it, always inside the window; reports where the tail should point. */
private class BubblePlacement(private val gap: Int, private val margin: Int, private val tail: MutableFloatState, private val below: MutableState<Boolean>) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin))
        val above = anchorBounds.top - popupContentSize.height - gap
        val under = above < margin
        tail.floatValue = (anchorBounds.center.x - x).toFloat()
        below.value = under
        return IntOffset(x, if (under) anchorBounds.bottom + gap else above)
    }
}

/**
 * The words in a bubble: it rises 6 dp out of the mascot and settles (300 ms, no overshoot), the words appear as if spoken
 * (about 45 letters a second; all at once with reduced motion), and TalkBack reads them once.
 */
@Composable private fun SpeechBubble(text: String?, onDismiss: () -> Unit) {
    val p = palette
    val still = LocalReducedMotion.current
    val density = LocalDensity.current
    val visible = remember { MutableTransitionState(false) }
    var shown by remember { mutableStateOf("") }
    if (text != null) shown = text
    visible.targetState = text != null
    LaunchedEffect(text) { if (text != null) { delay(4200L + text.length * 45L); onDismiss() } }
    if (!visible.currentState && !visible.targetState) return
    val tail = remember { mutableFloatStateOf(0f) }
    val below = remember { mutableStateOf(false) }
    val placement = remember(density) { with(density) { BubblePlacement(6.dp.roundToPx(), 12.dp.roundToPx(), tail, below) } }
    Popup(popupPositionProvider = placement, onDismissRequest = onDismiss, properties = PopupProperties(focusable = false)) {
        AnimatedVisibility(visible, enter = fadeIn(tween(220, easing = Motion.Emphasized)) +
            scaleIn(tween(300, easing = Motion.Emphasized), initialScale = .92f, transformOrigin = TransformOrigin(.5f, if (below.value) 0f else 1f)),
            exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = .96f)) {
            val letters = remember(shown) { Animatable(if (still) shown.length.toFloat() else 0f) }
            LaunchedEffect(shown) { letters.animateTo(shown.length.toFloat(), tween((shown.length * 22).coerceAtMost(1800), easing = LinearEasing)) }
            val path = remember { Path() }
            val tailSize = with(density) { 8.dp.toPx() }
            val shape = RoundedCornerShape(18.dp)
            Box(Modifier.padding(vertical = 8.dp).widthIn(max = 264.dp)
                .drawBehind {
                    // The tail, pointing at the mascot from the bubble's near edge.
                    val x = tail.floatValue.coerceIn(tailSize * 2, size.width - tailSize * 2)
                    path.apply {
                        rewind()
                        if (below.value) { moveTo(x - tailSize, 0f); lineTo(x, -tailSize); lineTo(x + tailSize, 0f) }
                        else { moveTo(x - tailSize, size.height); lineTo(x, size.height + tailSize); lineTo(x + tailSize, size.height) }
                        close()
                    }
                    drawPath(path, p.raised)
                }
                .shadow(14.dp, shape, ambientColor = p.shadow, spotColor = p.shadow)
                .clip(shape).background(p.raised).clickable(role = Role.Button, onClickLabel = "Tutup", onClick = onDismiss)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 14.dp, vertical = 11.dp)) {
                // Every letter is laid out from the start (unspoken ones are clear), so the bubble never changes size.
                val spoken = letters.value.toInt().coerceIn(0, shown.length)
                Text(buildAnnotatedString {
                    append(shown.substring(0, spoken))
                    withStyle(SpanStyle(color = Color.Transparent)) { append(shown.substring(spoken)) }
                }, style = T.subhead, color = p.ink)
            }
        }
    }
}

// --------------------------------------------------------------------------------------------------------------- Chat

private data class ChatLine(val id: Int, val mine: Boolean, val text: String, val source: String? = null)

internal fun mascotReplySourceLabel(source: String): String = when (source) {
    "journal" -> "Dari jurnal perawatan 31 hari"
    "ai_explained" -> "Berdasarkan data pot & penjelasan AI"
    "rule_fallback" -> "Berdasarkan data sensor & aturan Tane"
    else -> "Dari data pot ini"
}

private val SUGGESTIONS = listOf("Perlu siram?", "Kapan panen?", "Suhu aman?", "Kenapa daun layu?", "pH tanahnya?", "Kapan terakhir pupuk?", "Cuaca hari ini?")

/**
 * "Tanya Nagi / Ritsu": greets with the pot's state, then answers typed questions or quick chips.
 * Only a canonical topic leaves the sheet. The current pot and owner are checked again by the model.
 */
@Composable internal fun AskSheet(who: Speaker, facts: PotFacts?, unitId: String?, demo: Boolean,
                                 onDismiss: () -> Unit, onAskServer: suspend (String) -> MascotReply) {
    val p = palette
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf(listOf(ChatLine(0, false, if (facts == null) mascotLines(who, null).first() else "Hai! ${summaryLine(facts)}"))) }
    var typing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    fun send(question: String) {
        val text = question.trim()
        if (text.isEmpty() || typing) return
        lines = lines + ChatLine(lines.size, true, text)
        draft = ""
        typing = true
        scope.launch {
            val topic = mascotTopic(text)
            val reply = try {
                when {
                    unitId == null -> ChatLine(lines.size, false, "Pilih pot dulu.")
                    demo -> ChatLine(lines.size, false, "Latihan · " +
                        if (topic == "Cuaca?") "Cuaca contoh ${practiceWeather(unitId)}." else answer(text, facts))
                    topic == null -> ChatLine(lines.size, false, "Aku hanya membahas sensor, cuaca dan perawatan pot ini.")
                    else -> {
                        val result = onAskServer(topic)
                        check(result.unitId == unitId)
                        ChatLine(lines.size, false, result.text, mascotReplySourceLabel(result.source))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ChatLine(lines.size, false, answer(text, facts), "Dari data pot ini (server belum terjangkau)")
            } finally { typing = false }
            lines = lines + reply
        }
    }
    LaunchedEffect(lines.size, typing) { list.animateScrollToItem((lines.size - 1 + if (typing) 1 else 0).coerceAtLeast(0)) }
    val height = (LocalConfiguration.current.screenHeightDp * .42f).dp
    AgroSheet("Tanya ${who.label}", onDismiss, expanded = true) {
        LazyColumn(Modifier.fillMaxWidth().height(height), state = list, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(lines, key = { it.id }) { ChatBubble(it, who) }
            if (typing) item(key = "typing") { Typing(who) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SUGGESTIONS.forEach { s ->
                Text(s, Modifier.clip(CircleShape).background(p.soft).clickable(enabled = !typing, role = Role.Button) { send(s) }
                    .padding(horizontal = 14.dp, vertical = 9.dp), style = T.subhead, color = p.onSoft)
            }
        }
        val ready = draft.isNotBlank() && !typing
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(p.cell)
            .padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(draft, { draft = it.take(300) }, Modifier.weight(1f).padding(vertical = 13.dp), textStyle = T.body.copy(color = p.ink),
                cursorBrush = SolidColor(p.tint), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(draft) }), decorationBox = { field ->
                    Box { if (draft.isEmpty()) Text("Tulis pertanyaan", style = T.body, color = p.tertiary); field() }
                })
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (ready) p.tint else p.fill)
                .clickable(enabled = ready, role = Role.Button, onClickLabel = "Kirim") { send(draft) }, contentAlignment = Alignment.Center) {
                Icon(icon(PhosphorPaths.ArrowUpRight), "Kirim", Modifier.size(18.dp).rotate(-45f), tint = if (ready) p.onTint else p.tertiary)
            }
        }
        Text(if (demo) "Jawaban latihan, tanpa AI." else "AI menerima topik dan ringkasan sensor. Jangan tulis data pribadi.", Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            style = T.footnote, color = p.secondary)
    }
}

@Composable private fun Avatar(who: Speaker) = Box(Modifier.size(30.dp), contentAlignment = Alignment.BottomCenter) {
    when (who) { Speaker.Nagi -> Nagi(Modifier.width(30.dp)); Speaker.Ritsu -> Ritsu(Modifier.width(24.dp)) }
}

@Composable private fun ChatBubble(line: ChatLine, who: Speaker) {
    val p = palette
    val still = LocalReducedMotion.current
    val rise = with(LocalDensity.current) { 10.dp.toPx() }
    val shown = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(320, easing = Motion.Emphasized)) }
    Row(Modifier.fillMaxWidth().graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * rise },
        horizontalArrangement = if (line.mine) Arrangement.End else Arrangement.Start, verticalAlignment = Alignment.Bottom) {
        if (!line.mine) { Avatar(who); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.widthIn(max = 280.dp)
            .clip(RoundedCornerShape(20.dp, 20.dp, if (line.mine) 6.dp else 20.dp, if (line.mine) 20.dp else 6.dp))
            .background(if (line.mine) p.tint else p.cell).padding(horizontal = 14.dp, vertical = 10.dp)) {
            Text(line.text, style = T.body, color = if (line.mine) p.onTint else p.ink)
            if (!line.mine && line.source != null) {
                Text(line.source, Modifier.padding(top = 4.dp), style = T.caption, color = p.secondary)
            }
        }
    }
}

/** Three dots that brighten one after another on a slow sine (1.2 s): a calm "thinking", never a blink. */
@Composable private fun Typing(who: Speaker) {
    val p = palette
    val still = LocalReducedMotion.current
    val phase by rememberInfiniteTransition(label = "Mengetik").animateFloat(0f, 1f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "Titik")
    Row(verticalAlignment = Alignment.Bottom) {
        Avatar(who)
        Spacer(Modifier.width(8.dp))
        Canvas(Modifier.clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).background(p.cell).padding(horizontal = 14.dp, vertical = 14.dp).size(34.dp, 8.dp)) {
            for (i in 0..2) {
                val wave = if (still) .6f else ((sin((phase - i * .18f) * 2 * PI) + 1) / 2).toFloat()
                drawCircle(p.secondary.copy(alpha = .3f + .6f * wave), size.height / 2, Offset(size.height / 2 + i * (size.width - size.height) / 2, size.height / 2))
            }
        }
    }
}
