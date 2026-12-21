package id.smartagro.app

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A garden cycle on the A3 Apple surface kit: species stage, phase guide, learning mode, cycles, and community sharing. */
@Composable
internal fun GardenPlantScreen(state: AppState, model: AgroViewModel) {
    val plant = state.gardenPlant
    if (plant == null) {
        TitledScreen("Kebun", back = "Hari ini", onBack = model::back) {
            item { EmptyState("Tanaman belum tersedia", "Pilih tanaman lain dari Hari ini.", "Kembali", image = R.drawable.art_kosong_pot, onAction = model::back) }
        }
        return
    }
    val p = palette
    val site = state.garden?.sites?.find { it.id == plant.siteId }
    val slot = state.garden?.slots?.find { it.id == plant.slotId }
    val unit = plant.unitId?.let { id -> state.units.find { it.id == id } }
    val species = SpeciesCatalog.byCode(plant.species)
    val days = ChronoUnit.DAYS.between(plant.plantedOn, LocalDate.now()).toInt().coerceAtLeast(0)
    var cutaway by rememberSaveable(plant.id) { mutableStateOf(false) }
    var switching by rememberSaveable(plant.id) { mutableStateOf(false) }
    var showCommunity by rememberSaveable(plant.id) { mutableStateOf(false) }
    var shareTargetId by rememberSaveable(plant.id) { mutableStateOf<String?>(null) }

    val weather = state.weather.takeIf { state.weatherSiteId == site?.id }
    val outdoor = site?.placement?.let { it != "indoor" } == true
    val slotHistory = remember(state.garden, plant.slotId) {
        state.garden?.plants.orEmpty().filter { it.slotId == plant.slotId && it.endedOn != null }.sortedByDescending { it.plantedOn }
    }

    TitledScreen(
        plant.name,
        subtitle = "${plant.tag} \u00b7 ${plant.crop}",
        back = if (state.gardenFromDashboard) state.selectedUnit?.name ?: "Detail" else "Tanaman",
        onBack = model::back,
        actions = {
            if (!state.demo) BarButton(PhosphorPaths.ArrowsLeftRight, "Ganti tanaman", { switching = true }, enabled = !state.busy)
        },
    ) {
        notices(state)
        if (!state.demo) item(key = "slot-unit") {
            SectionTitle("Perangkat untuk pot ini")
            Group(footer = "Lepaskan unit dari pot lama sebelum memindahkannya ke pot ini.") {
                Cell("Unit terhubung", value = unit?.name ?: "Belum terhubung", chevron = false)
                if (plant.unitId != null) Cell("Lepaskan perangkat", enabled = !state.busy, onClick = { model.assignSlotUnit(plant.slotId, null) })
                // One unit per pot or zone (set_my_slot_unit refuses a unit another active plant holds).
                state.units.filter { u -> state.garden?.plants.orEmpty().none { it.unitId == u.id && it.endedOn == null } }.forEach { available ->
                    Cell("Gunakan ${available.name}", enabled = !state.busy, onClick = { model.assignSlotUnit(plant.slotId, available.id) })
                }
            }
        }
        item(key = "stage") {
            Panel {
                // The photograph of the plant by default; the drawing when its roots and soil are asked for.
                val render = renderFor(plant.species, days)
                val sway = rememberSway()
                androidx.compose.animation.Crossfade(render != null && !cutaway, animationSpec = Motion.fade(280), label = "Foto atau penampang") { photo ->
                    if (photo && render != null) PlantStage(render, Modifier.fillMaxWidth().height(252.dp).brushes(sway), sway, breeze = true,
                        description = "Foto ${plant.name}, tahap ${render.phase.lowercase()}")
                    else PlantScene(
                        Modifier.fillMaxWidth().height(252.dp),
                        onion = plant.species == 2,
                        speciesId = plant.species,
                        cutaway = cutaway,
                        day = days,
                        interactive = true,
                        daylight = if (outdoor) weather?.condition != "malam" else null,
                        cloudy = weather?.condition in listOf("berawan", "mendung", "hujan"),
                    )
                }
                ToggleCell("Lihat akar & media", cutaway, { cutaway = it })
            }
        }
        item(key = "identity") {
            SectionTitle("Siklus berjalan")
            Group(
                footer = if (species?.curated == false) "Mengamati \u00b7 profil perawatan spesies ini belum dikurasi."
                else "Kode permanen ${plant.code} di zona ${plant.zone}.",
            ) {
                Cell("Lokasi", value = listOfNotNull(site?.name, plant.zone).joinToString(" · "), chevron = false)
                Cell("Ditanam", value = "${plant.plantedOn} ($days hari)", chevron = false)
                if (unit != null) {
                    Cell("Unit sensor", value = unit.name, onClick = { model.openUnit(unit) })
                }
            }
        }
        if (unit == null) {
            item(key = "no-unit") {
                Spacer(Modifier.height(12.dp))
                EmptyState("Pot tanpa sensor", "Belum ada unit sensor terhubung ke zona ini. Aplikasi tidak menampilkan bacaan atau saran perangkat tanpa data.",
                    if (state.demo) "Kembali" else "Lihat produk", water = true) {
                    if (state.demo) model.back() else model.navigate(Screen.ManageProducts)
                }
            }
        }
        if (species != null) {
            item(key = "phases") {
                SectionTitle("Panduan fase")
                PhaseGuide(species.speciesId, days)
            }
        }
        if (site != null) {
            item(key = "weather-title") { SectionTitle("Cuaca di ${site.name}") }
            item(key = "weather") { WeatherSection(site, weather, state.weatherBusy, state.weatherMessage, model::loadWeather) }
        }
        item(key = "community") {
            SectionTitle("Komunitas & opsi")
            Group(inset = 60.dp) {
                if (slot != null && !state.demo) {
                    ToggleCell(
                        "Bagikan pola siklus ke komunitas",
                        slot.share,
                        { model.setSlotSharing(slot.id, it) },
                        subtitle = "Membagikan siklus selesai secara anonim di zona Anda.",
                        glyph = PhosphorPaths.ShareNetwork,
                        glyphColor = p.tint,
                        enabled = !state.busy,
                    )
                }
                Cell("Pengetahuan komunitas", subtitle = "Ringkasan pola dari pemilik di zona iklim sama", glyph = PhosphorPaths.UsersThree, glyphColor = p.secondary, onClick = { showCommunity = true })
                if (!state.demo) {
                    Cell("Ganti atau tutup siklus", subtitle = "Catat hasil panen lalu mulai spesies baru", glyph = PhosphorPaths.ArrowsLeftRight, glyphColor = p.tint, onClick = { switching = true })
                }
            }
        }
        if (slotHistory.isNotEmpty()) {
            item(key = "cycle-history") {
                SectionTitle("Riwayat siklus zona ini")
                Group {
                    slotHistory.forEach { old ->
                        Cell(
                            "${old.tag} · ${old.name}",
                            subtitle = "${old.plantedOn} s/d ${old.endedOn} · ${old.outcome ?: "selesai"}",
                            chevron = false,
                            trailing = {
                                when {
                                    old.shared && !state.demo -> PlainButton("Tarik", { model.unshareGardenCycle(old.id) }, enabled = !state.busy)
                                    slot?.share == true && old.outcome == "berhasil" && !state.demo -> PlainButton("Bagikan", { shareTargetId = old.id }, enabled = !state.busy)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (switching) SwitchPlantSheet(plant, state, model) { switching = false }
    if (showCommunity) CommunityKnowledgeSheet(plant.species, state, model) { showCommunity = false }
    slotHistory.find { it.id == shareTargetId }?.let { target -> ShareCycleSheet(target, state, model) { shareTargetId = null } }
}

internal fun currentPhase(ranges: List<Pair<String, String>>, today: Int?): Int? {
    if (today == null) return null
    return ranges.indexOfFirst { (range, _) ->
        today in range.substringBefore('–').toInt()..range.substringAfter('–').toInt()
    }.takeIf { it >= 0 }
}

@Composable
internal fun PhaseGuide(speciesId: Int, today: Int?) {
    val p = palette
    val ranges = remember(speciesId) { SpeciesCatalog.phaseRanges(speciesId) }
    val active = currentPhase(ranges, today)
    var open by rememberSaveable(speciesId, active) { mutableStateOf(active) }
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val still = LocalReducedMotion.current
    val rise = with(LocalDensity.current) { 8.dp.roundToPx() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ranges.forEachIndexed { index, (range, name) ->
            val isOpen = open == index
            val running = active == index
            val days = "Hari " + range.replace("–", " sampai ")
            val round by animateFloatAsState(if (isOpen) 0f else 1f, Motion.element(), label = "Sudut fase")
            fun toggle() {
                haptics.tick()
                UiSounds.play(context, UiSounds.Cue.Press)
                open = if (isOpen) null else index
            }
            Column(Modifier.graphicsLayer {
                val radius = 24.dp.toPx()
                val pill = when {
                    !still -> round
                    isOpen -> 0f
                    else -> 1f
                }
                shape = RoundedCornerShape(radius + (size.height / 2 - radius) * pill)
                clip = true
            }.background(p.cell)
                .then(if (still) Modifier else Modifier.animateContentSize(Motion.element()))
                .fillMaxWidth(if (still || isOpen) 1f else .95f)
                .clickable(role = Role.Button, onClick = ::toggle)
                .clearAndSetSemantics {
                    contentDescription = "Fase ${name.lowercase()}, ${days.lowercase()}" + if (running) ", sedang berjalan" else ""
                    stateDescription = if (isOpen) "Terbuka" else "Tertutup"
                    if (isOpen) collapse { toggle(); true } else expand { toggle(); true }
                }) {
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(9.dp).background(if (running) p.tint else p.separator, CircleShape))
                    if (largeText()) Column(Modifier.weight(1f)) {
                        Text(name, style = T.headline, color = p.ink)
                        Text("Hari $range", style = T.subhead, color = p.secondary)
                    } else {
                        Text(name, Modifier.weight(1f), style = T.headline, color = p.ink)
                        Text("Hari $range", style = T.subhead, color = p.secondary)
                    }
                }
                val enter = if (still) fadeIn(Motion.fade(150)) else
                    fadeIn(tween(220, 40, Motion.EaseOut)) + slideInVertically(tween(220, 40, Motion.EaseOut)) { rise }
                AnimatedVisibility(isOpen, enter = enter, exit = fadeOut(Motion.fade(150))) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        SpeciesPreview(speciesId, range.substringBefore('–').toInt(), Modifier.fillMaxWidth().height(96.dp))
                        Text("$days setelah tanam.", style = T.subhead, color = p.secondary)
                    }
                }
            }
        }
    }
}
