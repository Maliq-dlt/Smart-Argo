package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import java.util.Locale

private val locale = Locale.forLanguageTag("id-ID")
internal enum class BatteryBand { Low, Medium, High }
internal fun batteryBand(days: Double?) = when {
    days == null -> null
    days >= 5 -> BatteryBand.High
    days >= 2 -> BatteryBand.Medium
    else -> BatteryBand.Low
}

internal fun batteryFraction(days: Double?) = ((days ?: 0.0) / 14).coerceIn(0.0, 1.0).toFloat()
internal fun batteryText(days: Double?) = if (days == null) "Belum cukup data"
    else String.format(locale, if (days < 3) "± %.1f hari lagi" else "± %.0f hari lagi", days)

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun BatteryEstimate(days: Double?, volts: Double?) {
    val p = palette
    val still = LocalReducedMotion.current
    val color = when (batteryBand(days)) {
        BatteryBand.High -> p.leaf
        BatteryBand.Medium -> p.sun
        BatteryBand.Low -> p.warn
        null -> p.separator
    }
    val target = batteryFraction(days)
    val fill = remember { Animatable(if (still) target else 0f) }
    LaunchedEffect(target, still) {
        if (still) fill.snapTo(target) else fill.animateTo(target, Motion.element())
    }
    val text = batteryText(days)
    val voltage = volts?.let { String.format(locale, "%.2f V", it) }
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 11.dp)
        .clearAndSetSemantics {
            contentDescription = "Perkiraan daya, " + text.replace("±", "sekitar") + (voltage?.let { ", $it" } ?: "")
        }, horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Perkiraan daya", Modifier.padding(end = 8.dp), style = T.body, color = p.ink)
        Column(horizontalAlignment = if (largeText()) Alignment.Start else Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.size(40.dp, 18.dp).border(1.dp, p.secondary, CircleShape).clip(CircleShape)
                    .drawBehind { drawRect(color, size = Size(size.width * fill.value, size.height)) })
                Text(text, style = T.body, color = p.ink)
            }
            voltage?.let { Text(it, style = T.footnote, color = p.secondary) }
        }
    }
}
