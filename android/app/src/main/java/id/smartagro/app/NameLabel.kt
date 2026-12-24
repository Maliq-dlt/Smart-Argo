package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** Where the sun stands over the label: 0 morning, 1 noon, 2 late afternoon; before and after the day it waits at an end. */
internal fun labelSun(now: Instant, zone: ZoneId = ZoneId.systemDefault()): Float =
    ((now.atZone(zone).toLocalTime().toSecondOfDay() / 3600f - 6f) / 6f).coerceIn(0f, 2f)

/**
 * Whose garden this is: a porcelain plant label with the name pressed into it, standing in soil under the light of the
 * hour (`design-previews/ikon-2026-12-23/benda.py`). A finger moves the light across it; Nagi looks over the edge.
 */
@Composable internal fun NameLabel(name: String, line: String, action: String, onClick: (() -> Unit)?, now: Instant, modifier: Modifier = Modifier) {
    val dark = palette.dark
    val still = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val morning = ImageBitmap.imageResource(R.drawable.label_morning)
    val noon = ImageBitmap.imageResource(R.drawable.label_noon)
    val dusk = ImageBitmap.imageResource(R.drawable.label_dusk)
    val moon = ImageBitmap.imageResource(R.drawable.label_night)
    val night = animateFloatAsState(if (dark) 1f else 0f, if (still) snap() else settle(.6f), label = "Malam label")
    val base = labelSun(now)
    // How far the finger has pushed the light from where the hour puts it.
    val push = remember { Animatable(0f) }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val wide = maxWidth
        val tall = wide * (761f / 1296f)
        val lift = if (largeText()) 0.dp else 40.dp
        if (!largeText()) Nagi(Modifier.align(Alignment.TopStart).offset(x = maxWidth * .64f, y = 2.dp).width(84.dp))
        Box(Modifier.padding(top = lift).fillMaxWidth().height(tall)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .pointerInput(still) {
                horizontalTouch(end = { scope.launch { if (still) push.snapTo(0f) else push.animateTo(0f, settle(1f)) } }) { _, moved ->
                    scope.launch { push.snapTo((moved.x / size.width * 2.6f).coerceIn(-2f, 2f)) }
                }
            }
            .then(if (onClick == null) Modifier else Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = action, onClick = onClick))
            .semantics(mergeDescendants = true) { }
            .drawWithContent {
                val whole = IntSize(size.width.roundToInt(), size.height.roundToInt())
                fun DrawScope.picture(image: ImageBitmap, alpha: Float) { if (alpha > .004f) drawImage(image, dstSize = whole, alpha = alpha.coerceAtMost(1f), filterQuality = FilterQuality.Medium) }
                val n = night.value
                if (n < 1f) {
                    // The finger pushes the shadow, so the light goes the other way.
                    val sun = (base - push.value).coerceIn(0f, 2f)
                    if (sun <= 1f) { picture(morning, 1f); picture(noon, sun) } else { picture(noon, 1f); picture(dusk, sun - 1f) }
                }
                if (n > 0f) {
                    picture(moon, n)
                    picture(if (push.value < 0f) dusk else morning, n * (abs(push.value) * .5f).coerceAtMost(.7f))
                }
                drawContent()
                drawRect(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent, startY = size.height * .82f, endY = size.height), blendMode = BlendMode.DstIn)
            }) {
            Column(Modifier.padding(start = wide * .33f, end = wide * .125f, top = tall * .085f).fillMaxWidth().height(tall * .515f), verticalArrangement = Arrangement.Center) {
                val size = when { name.length <= 13 -> 26; name.length <= 20 -> 21; else -> 18 }
                Text(name, style = T.title2.copy(fontSize = capped(size, 1.25f), lineHeight = capped(size + 5, 1.25f), fontWeight = FontWeight.SemiBold,
                    shadow = Shadow(Color.White.copy(alpha = .75f), Offset(0f, 2.2f), 1.2f)), color = Color(0xFF43291A), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(line, Modifier.padding(top = 3.dp), style = T.subhead.copy(fontSize = capped(14, 1.25f), lineHeight = capped(18, 1.25f),
                    shadow = Shadow(Color.White.copy(alpha = .5f), Offset(0f, 1.6f), 1f)), color = Color(0xFF50331F), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
