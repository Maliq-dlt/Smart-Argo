package id.smartagro.app

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * The appearance chosen in Akun › Tampilan: 0 follows the phone, 1 is light, 2 is dark. Kept in its own preferences so
 * signing out keeps it. On a switch, a picture of the screen as it was is faded out over the new one, as iOS does.
 */
object Appearance {
    var choice by mutableIntStateOf(0)
        private set
    internal var before by mutableStateOf<ImageBitmap?>(null)
    internal var capture: (suspend () -> ImageBitmap)? = null
    private fun prefs(context: Context) = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    fun load(context: Context) { choice = prefs(context).getInt("choice", 0).coerceIn(0, 2) }

    suspend fun choose(context: Context, value: Int) {
        if (value == choice) return
        // No picture (a test host or a failed capture) only means the switch is instant.
        before = runCatching { capture?.invoke() }.getOrNull()
        choice = value
        prefs(context).edit().putInt("choice", value).apply()
    }

    /** Light or dark for this appearance, given whether the phone is in dark mode. */
    fun dark(system: Boolean) = when (choice) { 1 -> false; 2 -> true; else -> system }
}

/** On the app's root: draws it into a layer (so [Appearance] can keep a picture of it) and fades that picture out after a switch. */
@Composable internal fun Modifier.appearanceFade(reduced: Boolean): Modifier {
    val shot = rememberGraphicsLayer()
    val fade = remember { Animatable(0f) }
    DisposableEffect(shot) {
        Appearance.capture = { shot.toImageBitmap() }
        onDispose { Appearance.capture = null }
    }
    val before = Appearance.before
    LaunchedEffect(before) {
        if (before == null) return@LaunchedEffect
        fade.snapTo(1f)
        if (!reduced) fade.animateTo(0f, tween(450, easing = Motion.Emphasized))
        Appearance.before = null
    }
    return drawWithContent {
        shot.record { this@drawWithContent.drawContent() }
        drawLayer(shot)
        before?.let { drawImage(it, alpha = fade.value.coerceIn(0f, 1f)) }
    }
}

/** Tampilan: three small screens (follow the phone, light, dark) to pick from, like Settings › Display & Brightness. */
@Composable internal fun AppearancePicker() {
    val p = palette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 14.dp).selectableGroup(), horizontalArrangement = Arrangement.SpaceEvenly) {
        listOf("Otomatis", "Terang", "Gelap").forEachIndexed { i, label ->
            val selected = Appearance.choice == i
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                .selectable(selected, role = Role.RadioButton) { scope.launch { Appearance.choose(context, i) } }
                .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                ScreenThumb(i, selected)
                // Three columns cannot reflow, so the label grows only to 130 % (as a tab bar label does).
                Text(label, Modifier.padding(top = 10.dp), style = T.subhead.copy(fontSize = capped(15, 1.3f), lineHeight = capped(20, 1.3f)),
                    color = p.ink, maxLines = 1)
                val fill by animateColorAsState(if (selected) p.tint else Color.Transparent, tween(240), label = "radio")
                Box(Modifier.padding(top = 6.dp).size(22.dp).clip(CircleShape).background(fill)
                    .border(1.5.dp, if (selected) p.tint else p.tertiary, CircleShape), contentAlignment = Alignment.Center) {
                    if (selected) Icon(icon(PhosphorPaths.CheckBold), null, Modifier.size(12.dp), tint = p.onTint)
                }
            }
        }
    }
}

/** A tiny Hari ini in [kind]'s colors: half light and half dark for "Otomatis". */
@Composable private fun ScreenThumb(kind: Int, selected: Boolean) {
    val p = palette
    val ring by animateColorAsState(if (selected) p.tint else p.separator, tween(240), label = "ring")
    Canvas(Modifier.size(width = 60.dp, height = 100.dp)) {
        val corner = CornerRadius(12.dp.toPx())
        when (kind) {
            1 -> miniScreen(LightPalette, corner)
            2 -> miniScreen(DarkPalette, corner)
            else -> {
                miniScreen(LightPalette, corner)
                clipPath(Path().apply {
                    moveTo(size.width * .62f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height)
                    lineTo(size.width * .38f, size.height); close()
                }) { miniScreen(DarkPalette, corner) }
            }
        }
        drawRoundRect(ring, cornerRadius = corner, style = Stroke((if (selected) 2.5.dp else 1.dp).toPx()))
    }
}

private fun DrawScope.miniScreen(c: Palette, corner: CornerRadius) {
    val u = size.width / 60f
    fun bar(x: Float, y: Float, w: Float, h: Float, color: Color) =
        drawRoundRect(color, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(h * u / 2))
    drawRoundRect(c.canvas, cornerRadius = corner)
    bar(7f, 12f, 26f, 5f, c.ink)
    drawRoundRect(c.cell, Offset(5f * u, 24f * u), Size(50f * u, 34f * u), CornerRadius(7f * u))
    bar(11f, 30f, 17f, 7f, c.tint)
    bar(11f, 42f, 34f, 3.5f, c.secondary.copy(alpha = .55f))
    bar(11f, 49f, 24f, 3.5f, c.secondary.copy(alpha = .55f))
    drawRoundRect(c.cell, Offset(5f * u, 62f * u), Size(50f * u, 26f * u), CornerRadius(7f * u))
    bar(11f, 69f, 30f, 3.5f, c.secondary.copy(alpha = .55f))
    bar(11f, 77f, 20f, 3.5f, c.secondary.copy(alpha = .55f))
}
