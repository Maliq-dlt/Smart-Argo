package id.smartagro.app

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * The device itself (Maliq 2026-12-24: pots on Akun only repeated the other pages; on the page itself it looked forced, so
 * it lives in the sheet of the one that was picked). Opened, it comes apart into its seven parts and each says what it does. Only what the device really measures is given a state.
 */

/** A picture of one part: where its cut-out lies in the common frame, and how far it travels when the device opens. */
private class Layer(@DrawableRes val id: Int, val x: Int, val y: Int, val away: Float)

// Pixels of kemas_alat.py's 480 by 1120 frame, 320 to one unit of the model; the camera looks down 20 degrees.
private const val FRAME_W = 480f
private const val FRAME_H = 1120f
private const val UNIT = 320f * .9397f
/** Back to front: what stands inside is covered by the shell and by the front wall of the base. */
private val LAYERS = listOf(
    Layer(R.drawable.tool_feet, 171, 439, -1.46f), Layer(R.drawable.tool_base, 70, 368, -1.02f), Layer(R.drawable.tool_power, 150, 279, -.46f),
    Layer(R.drawable.tool_battery, 129, 115, .28f), Layer(R.drawable.tool_brain, 151, 148, 1.12f), Layer(R.drawable.tool_base_front, 73, 417, -1.02f),
    Layer(R.drawable.tool_wires, 213, 136, 2.62f),
    Layer(R.drawable.tool_shell, 66, 60, 1.98f), Layer(R.drawable.tool_panel, 124, 54, 2.62f))
// The whole device, opened, in the same pixels.
private const val OPEN_TOP = 54f - 2.62f * UNIT
private const val OPEN_BOTTOM = 1041f + 1.46f * UNIT

private var toolPictures: List<ImageBitmap>? = null

private fun load(res: Resources): List<ImageBitmap> = toolPictures ?: run {
    val options = BitmapFactory.Options().apply {
        inScaled = false
        if (Build.FINGERPRINT != "robolectric") inPreferredConfig = android.graphics.Bitmap.Config.HARDWARE
    }
    LAYERS.map { requireNotNull(BitmapFactory.decodeResource(res, it.id, options)).asImageBitmap() }.also { toolPictures = it }
}

@Composable private fun rememberTool(): List<ImageBitmap>? {
    val res = LocalContext.current.resources
    return produceState(toolPictures) { value = toolPictures ?: withContext(Dispatchers.IO) { load(res) } }.value
}

/** Draws the device [open] from 0 to 1. [scale] is screen pixels per frame pixel, [top] where the frame begins. */
private fun DrawScope.tool(pictures: List<ImageBitmap>, open: Float, left: Float, top: Float, scale: Float) {
    LAYERS.forEachIndexed { i, layer ->
        val picture = pictures[i]
        drawImage(picture, dstOffset = IntOffset((left + layer.x * scale).roundToInt(), (top + (layer.y - layer.away * UNIT * open) * scale).roundToInt()),
            dstSize = IntSize((picture.width * scale).roundToInt(), (picture.height * scale).roundToInt()), filterQuality = FilterQuality.Medium)
    }
}

/** The device seen from close by: its body, with the legs fading away below. */
@Composable internal fun ToolPortrait(modifier: Modifier = Modifier) {
    val pictures = rememberTool()
    Spacer(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
        val fade = Brush.verticalGradient(.72f to Color.Black, 1f to Color.Transparent)
        onDrawBehind {
            if (pictures == null) return@onDrawBehind
            val s = size.height / 640f
            clipRect { tool(pictures, 0f, (size.width - FRAME_W * s) / 2, -40f * s, s) }
            drawRect(fade, blendMode = BlendMode.DstIn)
        }
    })
}

/** One of the seven: its name, what it does or how it is, and where on the device its line ends (frame pixels). */
internal class ToolPart(val name: String, val line: String, val warn: Boolean, val x: Float, val y: Float)

internal fun toolParts(volts: Double?, news: String, late: Boolean, moisture: String?): List<ToolPart> {
    fun at(y: Float, away: Float) = y - away * UNIT
    val low = volts != null && volts < 3.4
    return listOf(
        ToolPart("Panel surya", "Mengisi baterai", false, 340f, at(110f, 2.62f)),
        ToolPart("Cangkang", "Melindungi isinya", false, 414f, at(290f, 1.98f)),
        ToolPart("Pengirim kabar", news, late, 340f, at(270f, 1.12f)),
        ToolPart("Baterai", when { volts == null -> "Tenaga saat malam"; low -> "Lemah, jemur alatnya"; else -> "Cukup" }, low, 325f, at(330f, .28f)),
        ToolPart("Pengatur daya", "Membagi tenaga", false, 347f, at(355f, -.46f)),
        ToolPart("Alas", "Menutup bagian bawah", false, 410f, at(465f, -1.02f)),
        ToolPart("Kaki pengukur", moisture?.let { "Kelembapan tanah $it" } ?: "Ditancapkan ke tanah", false, 300f, at(700f, -1.46f)))
}

/** Where the labels stand: beside their part, pushed apart just enough not to touch, and inside the stage. */
internal fun spread(wanted: List<Float>, tall: List<Int>, room: Int): List<Int> {
    val y = FloatArray(wanted.size) { wanted[it] - tall[it] / 2f }
    for (i in y.indices) y[i] = maxOf(y[i], if (i == 0) 0f else y[i - 1] + tall[i - 1])
    for (i in y.indices.reversed()) y[i] = minOf(y[i], (if (i == y.lastIndex) room.toFloat() else y[i + 1]) - tall[i])
    return y.map { it.roundToInt() }
}

private val STAGE = 430.dp

/** One device, asked for by name: it stands whole for a moment, then comes apart and each part says how it is. */
@Composable internal fun ToolSheet(pot: Pot, now: Instant) {
    val late = pot.health?.at?.let { java.time.Duration.between(it, now).toHours() >= 6 } ?: true
    val parts = toolParts(pot.health?.battery?.volts, ago(pot.health?.at, now), late, pot.moisture?.let { "${it.roundToInt()}%" })
    ToolDevice(pot.name, parts)
    if (largeText()) Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { parts.forEach { PartLabel(it) } }
    TintedButton("Buka pot", pot.open, Modifier.padding(16.dp).fillMaxWidth())
}

@Composable private fun PartLabel(part: ToolPart, modifier: Modifier = Modifier) {
    val p = palette
    Column(modifier.semantics(mergeDescendants = true) { }) {
        Text(part.name, style = T.subhead.copy(fontWeight = FontWeight.Medium), color = p.ink)
        Text(part.line, style = T.footnote, color = if (part.warn) p.warn else p.secondary)
    }
}

@Composable private fun ToolDevice(name: String, parts: List<ToolPart>) {
    val p = palette
    val still = LocalReducedMotion.current
    val large = largeText()
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val pictures = rememberTool()
    var opened by rememberSaveable { mutableStateOf(false) }
    val open = remember { Animatable(if (opened) 1f else 0f) }
    val hand = remember { floatArrayOf(0f) }
    var move by remember { mutableStateOf<Job?>(null) }
    val shown by remember { derivedStateOf { open.value > .5f } }
    fun go(to: Boolean, speed: Float = 0f) {
        move?.cancel()
        if (to != opened) {
            haptics.tick()
            UiSounds.play(context, if (to) UiSounds.Cue.Spread else UiSounds.Cue.Fold)
        }
        opened = to
        val end = if (to) 1f else 0f
        move = scope.launch { if (still) open.snapTo(end) else open.animateTo(end, settle(.8f), speed) }
    }
    LaunchedEffect(pictures != null) {
        if (pictures == null || opened) return@LaunchedEffect
        kotlinx.coroutines.delay(550)
        if (move == null) go(true)
    }
    // The device steps back as it opens, so its seven parts fit where the closed one stood.
    fun place(height: Float, width: Float): FloatArray {
        val f = open.value
        val far = height / (OPEN_BOTTOM - OPEN_TOP)
        val near = height * .86f / FRAME_H
        val s = near + (far - near) * f
        val top = (height - FRAME_H * near) / 2 * (1 - f) - OPEN_TOP * far * f
        val left = (width - FRAME_W * near) / 2 * (1 - f) + (if (large) (width - FRAME_W * far) / 2 else width * .06f - 66f * far) * f
        return floatArrayOf(left, top, s)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp)) {
        val span = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() * .7f }
        Box(Modifier.fillMaxWidth().height(STAGE)
            // Across, not up: an upward finger belongs to the page.
            .draggable(rememberDraggableState { dx ->
                hand[0] = (hand[0] + dx / span).coerceIn(0f, 1f)
                val at = hand[0]
                scope.launch { open.snapTo(at) }
            }, Orientation.Horizontal, enabled = !still, onDragStarted = {
                move?.cancel()
                hand[0] = open.value
            }, onDragStopped = { speed ->
                val v = speed / span
                go(if (abs(v) > .8f) v > 0 else hand[0] > .5f, v.coerceIn(-3f, 3f))
            })
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = if (shown) "Tutup alat" else "Buka alat") { go(!opened) }
            .semantics(mergeDescendants = true) { contentDescription = "Alat di $name"; stateDescription = if (shown) "Terbuka" else "Tertutup" }
            .drawBehind {
                if (pictures == null) return@drawBehind
                val (left, top, s) = place(size.height, size.width)
                // It stands in front of the page: a soft shadow that thins out as the parts come apart.
                val c = Offset(left + 240f * s, top + 480f * s)
                scale(1f, 1.25f, c) {
                    drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = (if (p.dark) .34f else .16f) * (1f - open.value)), Color.Transparent), c, 330f * s), 330f * s, c)
                }
                tool(pictures, open.value, left, top, s)
                if (!large) parts.forEachIndexed { i, part ->
                    val seen = ((open.value - .55f - i * .03f) / .27f).coerceIn(0f, 1f)
                    if (seen > 0f) {
                        val from = Offset(left + (part.x + 14f) * s, top + part.y * s)
                        val to = Offset(size.width * LABELS - 8.dp.toPx(), from.y)
                        val ink = if (part.warn) p.warn else p.ink.copy(alpha = .34f)
                        drawLine(ink, from, Offset(from.x + (to.x - from.x) * seen, from.y), 1.dp.toPx())
                        drawCircle(ink, 2.5.dp.toPx() * seen, from)
                    }
                }
            }) {
            if (!large) Layout({ parts.forEachIndexed { i, part ->
                PartLabel(part, (if (shown) Modifier else Modifier.clearAndSetSemantics { }).graphicsLayer {
                    alpha = ((open.value - .62f - i * .03f) / .2f).coerceIn(0f, 1f)
                    translationX = (1f - alpha) * 10.dp.toPx()
                })
            } }, Modifier.fillMaxSize()) { items, limits ->
                val from = (limits.maxWidth * LABELS).roundToInt()
                val placed = items.map { it.measure(limits.copy(minWidth = 0, minHeight = 0, maxWidth = limits.maxWidth - from)) }
                val far = limits.maxHeight / (OPEN_BOTTOM - OPEN_TOP)
                val y = spread(parts.map { (it.y - OPEN_TOP) * far }, placed.map { it.height }, limits.maxHeight)
                layout(limits.maxWidth, limits.maxHeight) { placed.forEachIndexed { i, label -> label.place(from, y[i]) } }
            }
            Text("Ketuk untuk membuka", Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = (1f - open.value * 4f).coerceIn(0f, 1f) },
                style = T.footnote, color = p.secondary)
        }
    }
}

/** Where the labels begin, as a share of the stage's width. */
private const val LABELS = .46f
