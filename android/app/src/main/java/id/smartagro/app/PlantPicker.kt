package id.smartagro.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/** The plant each look stands for while the name says nothing more exact. */
private fun PlantLook.species(): Int = when (this) {
    PlantLook.Cabai -> 1
    PlantLook.Bawang -> 2
    PlantLook.Anggrek -> 3
    PlantLook.Berbunga -> 106
    PlantLook.Perdu -> 101
    PlantLook.DaunLebar -> 102
    PlantLook.DaunTegak -> 103
    PlantLook.Menjuntai -> 104
    PlantLook.Berdaging -> 105
}

/** What the typed name leads to, or null when it says nothing yet. */
internal fun speciesFor(name: String): Int? = when (val guess = guessPlant(name)) {
    is PlantGuess.Known -> guess.species.speciesId
    is PlantGuess.Shaped -> guess.form.speciesId
    PlantGuess.Unknown -> null
}

/** The typed name is kept as the pot's own name unless it only repeats the species. */
internal fun nicknameFrom(name: String, speciesId: Int): String? = name.trim().takeIf {
    it.isNotEmpty() && SpeciesCatalog.fold(it) != SpeciesCatalog.fold(SpeciesCatalog.byCode(speciesId)?.name.orEmpty())
}

internal fun pickerSentence(name: String, speciesId: Int): String {
    val species = SpeciesCatalog.byCode(speciesId)
    val guessed = speciesFor(name)
    return when {
        species?.curated == true -> "Tane sudah punya panduan untuk tanaman ini."
        name.isBlank() -> "Tulis namanya, atau geser ke bentuk yang paling mirip."
        guessed == null -> "Tane belum mengenal nama ini. Geser ke bentuk yang paling mirip."
        species?.generic == false -> "Tane mengenal tanaman ini dan belajar dari pot Anda."
        guessed == speciesId -> "Bentuknya kira-kira begini. Geser bila kurang mirip."
        else -> "Tane akan belajar dari pot Anda."
    }
}

/**
 * Write the plant's name and the pot takes its shape; a name Tane does not know is placed by swiping to the nearest shape.
 * One field and one picture: the name typed here is also the pot's name ([nicknameFrom]).
 */
@Composable
internal fun SpeciesPicker(query: String, onQuery: (String) -> Unit, selectedId: Int, onSelect: (Int) -> Unit) {
    val p = palette
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val still = LocalReducedMotion.current
    val looks = PlantLook.entries
    val page = looks.indexOf(lookOf(selectedId))
    val pager = rememberPagerState(initialPage = page) { looks.size }
    val settled by rememberUpdatedState { at: Int ->
        if (looks[at] != lookOf(selectedId)) {
            haptics.tick()
            onSelect(speciesFor(query)?.takeIf { lookOf(it) == looks[at] } ?: looks[at].species())
        }
    }
    // Only a finger chooses: while the pager travels to a typed name, the pages it passes are not picks.
    var travelling by remember { mutableStateOf(false) }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { if (!travelling) settled(it) } }
    LaunchedEffect(page) {
        if (pager.settledPage != page) {
            travelling = true
            try { if (still) pager.scrollToPage(page) else pager.animateScrollToPage(page, animationSpec = Motion.element()) } finally { travelling = false }
        }
    }
    Group {
        FieldRow("Nama tanaman", query, { text ->
            val name = text.take(60)
            onQuery(name)
            speciesFor(name)?.takeIf { it != selectedId }?.let(onSelect)
        }, "Misalnya Monstera", ime = ImeAction.Done)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        val inset = ((maxWidth - 190.dp) / 2).coerceAtLeast(16.dp)
        HorizontalPager(pager, contentPadding = PaddingValues(horizontal = inset), beyondViewportPageCount = 1) { at ->
            val id = if (at == page) selectedId else looks[at].species()
            fun choose() { if (at != page) onSelect(id) }
            Box(Modifier.fillMaxWidth().height(226.dp).graphicsLayer {
                val away = abs(pager.currentPage - at + pager.currentPageOffsetFraction).coerceAtMost(1f)
                val size = if (still) 1f else 1f - .26f * away
                scaleX = size
                scaleY = size
                transformOrigin = TransformOrigin(.5f, .92f)
                alpha = 1f - .45f * away
            }.clickable(role = Role.Button) { choose() }.clearAndSetSemantics {
                contentDescription = SpeciesCatalog.byCode(id)?.name.orEmpty()
                role = Role.Button
                selected = at == page
                onClick { choose(); true }
            }, contentAlignment = Alignment.BottomCenter) { SmallPot(id, Modifier.fillMaxSize()) }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(SpeciesCatalog.byCode(selectedId)?.name.orEmpty(), style = T.title3, color = p.ink, textAlign = TextAlign.Center)
        Text(pickerSentence(query, selectedId), Modifier.padding(top = 4.dp).heightIn(min = 44.dp), style = T.subhead, color = p.secondary, textAlign = TextAlign.Center)
        Text("Gambar ini contoh bentuk, bukan foto tanaman Anda.", Modifier.padding(top = 4.dp), style = T.footnote, color = p.secondary, textAlign = TextAlign.Center)
    }
}

/** The day it was planted: today unless the plant is already older. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun PlantedOn(date: LocalDate, onDate: (LocalDate) -> Unit, enabled: Boolean) {
    val p = palette
    var open by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()
    Cell("Ditanam", value = if (date == today) "Hari ini" else date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", ID_LOCALE)), enabled = enabled, onClick = { open = true })
    if (!open) return
    fun millis(day: LocalDate) = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val picker = rememberDatePickerState(millis(date), yearRange = today.year - 5..today.year, selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= millis(today)
        override fun isSelectableYear(year: Int) = year <= today.year
    })
    val colors = DatePickerDefaults.colors(containerColor = p.cell, titleContentColor = p.secondary, headlineContentColor = p.ink, weekdayContentColor = p.secondary,
        navigationContentColor = p.ink, yearContentColor = p.ink, currentYearContentColor = p.ink, selectedYearContentColor = p.onTint, selectedYearContainerColor = p.tint,
        dayContentColor = p.ink, disabledDayContentColor = p.tertiary, selectedDayContentColor = p.onTint, selectedDayContainerColor = p.tint,
        todayContentColor = p.ink, todayDateBorderColor = p.ink)
    DatePickerDialog(onDismissRequest = { open = false }, confirmButton = {
        LinkButton("Pilih", p.tint) {
            picker.selectedDateMillis?.let { onDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            open = false
        }
    }, dismissButton = { LinkButton("Batal", p.tint) { open = false } }, colors = colors) { DatePicker(picker, title = null, showModeToggle = false, colors = colors) }
}

/** The closed pot alone, small. */
@Composable internal fun SmallPot(speciesId: Int, modifier: Modifier = Modifier) {
    val picture = rememberClosedPot(PotArt.of(speciesId))
    Box(modifier) { if (picture != null) Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
}
