package id.smartagro.app

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** One day in words: how wet it was and whether it was watered. */
internal fun daySentence(day: SoilDaySummary, ref: Reference?): String {
    val name = "${longDay(day.date)}, ${day.date.dayOfMonth} ${day.date.format(DateTimeFormatter.ofPattern("MMMM", ID_LOCALE))}"
    val level = day.level
    val soil = when {
        level == null -> "belum cukup bacaan"
        ref != null && level < ref.low -> "tanah kering, sekitar ${level.roundToInt()}%"
        ref != null && level > ref.wet -> "tanah sangat basah, sekitar ${level.roundToInt()}%"
        else -> "lembap sekitar ${level.roundToInt()}%"
    }
    return "$name: $soil${if (day.watered) ", dan disiram" else ""}."
}

/**
 * A month as slices of the pot's own soil: the higher the dark part, the wetter that day was. A drop marks the days it was
 * watered. The slices are cut from the same pictures the glass shows.
 */
@Composable internal fun SoilCalendar(shown: SoilMonthState?, art: PotArt, ref: Reference?, planted: LocalDate?, onMonth: (YearMonth) -> Unit) {
    val p = palette
    val today = LocalDate.now()
    val month = shown?.month ?: YearMonth.from(today)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val still = LocalReducedMotion.current
    val pictures = rememberPotPictures(art)
    val days = shown?.days.orEmpty()
    // The slices fill together once the month is here, from the floor up.
    val grown by animateFloatAsState(if (shown != null && !shown.loading) 1f else 0f, if (still) snap() else settle(.9f), label = "Irisan tanah")
    Column(Modifier.fillMaxWidth().then(if (still) Modifier else Modifier.animateContentSize(Motion.element()))) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(month.format(DateTimeFormatter.ofPattern(if (month.year == today.year) "MMMM" else "MMMM yyyy", ID_LOCALE)),
                Modifier.weight(1f).semantics { heading() }, style = T.title3, color = p.ink)
            val first = planted?.let(YearMonth::from) ?: YearMonth.from(today).minusMonths(12)
            BarButton(PhosphorPaths.CaretLeftBold, "Bulan sebelumnya", { picked = null; onMonth(month.minusMonths(1)) }, enabled = month > first, floating = false)
            BarButton(PhosphorPaths.CaretRightBold, "Bulan berikutnya", { picked = null; onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.from(today), floating = false)
        }
        val chosen = days.find { it.date.toString() == picked }
        Text(when {
            chosen != null -> daySentence(chosen, ref)
            shown?.error != null -> shown.error
            shown == null || shown.loading -> "Memuat bulan ini…"
            days.none { it.level != null } -> "Belum ada bacaan di bulan ini."
            else -> monthSentence(days, ref) ?: "Ketuk satu hari untuk melihat isinya."
        }, Modifier.padding(horizontal = 20.dp).heightIn(min = 46.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = T.body, color = p.secondary)
        val lead = month.atDay(1).dayOfWeek.value - 1
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (row in 0 until (lead + month.lengthOfMonth() + 6) / 7) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (column in 0..6) {
                    val number = row * 7 + column - lead + 1
                    if (number !in 1..month.lengthOfMonth()) {
                        Spacer(Modifier.weight(1f))
                        continue
                    }
                    val date = month.atDay(number)
                    val day = days.find { it.date == date }
                    val on = picked == date.toString()
                    fun pick() { picked = if (on) null else date.toString() }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).then(if (day == null) Modifier else Modifier.clickable(role = Role.Button) { pick() })
                        .clearAndSetSemantics {
                            contentDescription = day?.let { daySentence(it, ref) } ?: "Tanggal $number, belum ada bacaan"
                            selected = on
                            if (day != null) onClick { pick(); true }
                        }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 3.dp).height(44.dp).clip(RoundedCornerShape(9.dp)).drawBehind {
                            val level = day?.level
                            if (level == null || pictures == null) drawRect(p.fill, alpha = if (date > today) .45f else 1f)
                            else soilSlice(pictures, art, number, level / 100f * grown)
                            if (day?.watered == true) drop(Offset(size.width / 2, 12.dp.toPx()), 4.5f.dp.toPx(), if (level == null) p.water else Color(0xFFE6F4FA))
                            if (on) drawRoundRect(p.ink, style = Stroke(5.dp.toPx()), cornerRadius = CornerRadius(9.dp.toPx()))
                        })
                        Text("$number", Modifier.padding(top = 3.dp),
                            style = T.footnote.copy(fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal, fontFeatureSettings = "tnum"),
                            color = if (date == today || on) p.ink else if (date > today) p.tertiary else p.secondary, textAlign = TextAlign.Center, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A piece of the pictured soil, from another place for every day so no two slices look stamped. */
private fun DrawScope.soilSlice(pictures: PotPictures, art: PotArt, number: Int, level: Float) {
    val w = pictures.dry.width
    val h = pictures.dry.height
    val from = IntSize((w * .085f).roundToInt(), (w * .085f * size.height / size.width).roundToInt())
    val room = ((h * (art.lo - art.hi)).roundToInt() - from.height - h / 40).coerceAtLeast(1)
    val at = IntOffset((w * (.36f + .011f * (number * 5 % 11))).roundToInt(), (h * art.hi).roundToInt() + h / 60 + room * (number * 7 % 13) / 13)
    val to = IntSize(size.width.roundToInt(), size.height.roundToInt())
    drawImage(pictures.dry, at, from, dstSize = to, filterQuality = FilterQuality.Medium)
    clipRect(top = size.height * (1f - level.coerceIn(0f, 1f))) { drawImage(pictures.wet, at.copy(y = at.y - pictures.wetTop), from, dstSize = to, filterQuality = FilterQuality.Medium) }
}

private fun DrawScope.drop(centre: Offset, r: Float, color: Color) {
    val path = Path().apply {
        moveTo(centre.x, centre.y - r * 1.5f)
        cubicTo(centre.x + r * .4f, centre.y - r * .7f, centre.x + r, centre.y - r * .2f, centre.x + r, centre.y + r * .3f)
        cubicTo(centre.x + r, centre.y + r * 1.45f, centre.x - r, centre.y + r * 1.45f, centre.x - r, centre.y + r * .3f)
        cubicTo(centre.x - r, centre.y - r * .2f, centre.x - r * .4f, centre.y - r * .7f, centre.x, centre.y - r * 1.5f)
        close()
    }
    drawPath(path, color)
}
