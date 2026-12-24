package id.smartagro.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/*
 * What Akun is made of (Maliq 2026-12-24: the list looked like any settings page). Each part is shown as the thing it is:
 * the devices ([ToolStrip]), the wallet as a card in its pocket ([SinarPocket]), the news as the capsule it arrives in.
 */

/** The porcelain of the name label, for the shelf and the seals: lit from above. */
private fun porcelain(p: Palette) = if (p.dark) lerp(p.page.darkTop, Color.White, .2f) to lerp(p.page.darkTop, Color.Black, .12f)
    else lerp(p.page.top, Color.White, .7f) to lerp(p.page.top, p.page.bottom, .72f)

/** The devices, as quiet as the news: one picture and how they are doing. Each comes apart in its own sheet ([ToolSheet]). */
@Composable internal fun ToolStrip(sentence: String, onClick: () -> Unit) =
    Strip("Alat", sentence, onClick) { modifier -> ToolPortrait(modifier) }

/** The news: the top of the phone with the capsule that brings it. Switched off, the capsule folds back into the camera. */
@Composable internal fun NewsStrip(pot: Pot?, on: Boolean, onClick: () -> Unit) =
    Strip("Kabar", if (on) "Muncul sebentar di bilah atas HP saat pot butuh Anda." else "Tidak muncul di bilah atas HP.", onClick) { modifier ->
        Box(modifier, contentAlignment = Alignment.Center) { IslandPicture(pot, on, Modifier.fillMaxWidth()) }
    }

@Composable internal fun IslandPicture(pot: Pot?, on: Boolean, modifier: Modifier = Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val open by animateFloatAsState(if (on) 1f else 0f, if (still) snap() else settle(.6f), label = "Contoh kabar")
    val (lit, shade) = porcelain(p)
    Box(modifier.height(96.dp).clearAndSetSemantics { }.drawWithCache {
        // Only the upper edge of the phone: its rim and screen fade out downwards.
        val corner = androidx.compose.ui.geometry.CornerRadius(30.dp.toPx())
        val rim = 5.dp.toPx()
        val body = Brush.verticalGradient(listOf(lerp(shade, p.ink, if (p.dark) .2f else .12f), shade.copy(alpha = 0f)))
        val glass = Brush.verticalGradient(listOf(lit, lit.copy(alpha = 0f)))
        val tall = Size(size.width, size.height * 1.5f)
        onDrawBehind {
            drawRoundRect(body, size = tall, cornerRadius = corner)
            drawRoundRect(glass, Offset(rim, rim), Size(size.width - 2 * rim, tall.height), corner)
        }
    }, contentAlignment = Alignment.TopCenter) {
        BoxWithConstraints(Modifier.padding(top = 14.dp, start = 14.dp, end = 14.dp)) {
            val wide = maxWidth.coerceAtMost(230.dp)
            Box(Modifier.width(between(16f, wide.value, open).dp).height(between(16f, 40f, open).dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
                Row(Modifier.requiredWidth(wide).padding(start = 8.dp, end = 12.dp).graphicsLayer { alpha = ((open - .55f) / .45f).coerceIn(0f, 1f) },
                    verticalAlignment = Alignment.CenterVertically) {
                    SmallPot(pot?.species ?: 1, Modifier.size(28.dp, 31.dp))
                    Text(pot?.words ?: "Pot sehat", Modifier.padding(start = 6.dp).weight(1f), style = T.footnote.copy(fontWeight = FontWeight.SemiBold, fontSize = capped(13, 1f), lineHeight = capped(16, 1f)),
                        color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Words on the left, the thing itself on the right; with large text the thing stands under the words. */
@Composable private fun Strip(title: String, line: String, onClick: () -> Unit, big: String? = null, picture: @Composable (Modifier) -> Unit) {
    val p = palette
    val words = @Composable { modifier: Modifier ->
        Column(modifier) {
            Text(title, style = T.title3, color = p.ink)
            big?.let { Text(it, Modifier.padding(top = 2.dp), style = T.figure, color = p.ink, maxLines = 1) }
            Text(line, Modifier.padding(top = 2.dp), style = T.subhead, color = p.secondary)
        }
    }
    val frame = Modifier.arrive().padding(horizontal = 8.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).pressFeedback()
        .clickable(role = Role.Button, onClickLabel = "Buka $title", onClick = onClick).semantics(mergeDescendants = true) { }.padding(horizontal = 12.dp, vertical = 14.dp)
    if (largeText()) Column(frame, verticalArrangement = Arrangement.spacedBy(12.dp)) { words(Modifier.fillMaxWidth()); picture(Modifier.width(190.dp).height(104.dp)) }
    else Row(frame, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        words(Modifier.weight(1f)); picture(Modifier.width(150.dp).height(104.dp))
    }
}

/** How well the account is locked: one porcelain seal per key. The second is an empty place until it is set. */
@Composable internal fun LockSeals(second: Boolean) {
    val p = palette
    val (lit, shade) = porcelain(p)
    Column(Modifier.arrive().fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            for (set in listOf(true, second)) Box(Modifier.size(84.dp).drawWithCache {
                val r = size.minDimension / 2
                val face = Brush.linearGradient(listOf(lit, shade), Offset.Zero, Offset(size.width, size.height))
                val bowl = Brush.linearGradient(listOf(shade, lit), Offset.Zero, Offset(size.width, size.height))
                val dent = Brush.linearGradient(listOf(p.ink.copy(alpha = .16f), p.ink.copy(alpha = .02f)), Offset.Zero, Offset(size.width, size.height))
                val shadow = Brush.radialGradient(.6f to Color.Black.copy(alpha = .22f), 1f to Color.Transparent, center = Offset(size.width / 2, size.height / 2 + 7.dp.toPx()), radius = r * 1.12f)
                onDrawBehind {
                    if (set) {
                        drawCircle(shadow, r * 1.12f, Offset(center.x, center.y + 7.dp.toPx()))
                        drawCircle(face, r)
                        drawCircle(bowl, r * .8f)
                        drawCircle(face, r * .77f)
                    } else drawCircle(dent, r)
                }
            }, contentAlignment = Alignment.Center) {
                Glyph(if (set) PhosphorPaths.LockSimple else PhosphorPaths.Key, if (set) p.ink else p.tertiary)
            }
        }
        Text(if (second) "Dua kunci terpasang" else "Satu kunci terpasang", Modifier.padding(top = 16.dp), style = T.title2, color = p.ink, textAlign = TextAlign.Center)
        Text(if (second) "Orang lain butuh kata sandi dan HP Anda untuk masuk." else "Tambahkan kode dari HP agar kata sandi saja tidak cukup untuk masuk.",
            Modifier.padding(top = 4.dp), style = T.subhead, color = p.secondary, textAlign = TextAlign.Center)
    }
}
