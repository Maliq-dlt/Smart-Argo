package id.smartagro.app

import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

internal const val SMART_AGRO_LEAF_PATH =
    "M24 67C15 36 39 24 77 23c1 14-1 24-5 32-9-8-19-14-31-18 10 6 20 14 28 23-3 5-6 9-11 12-7-11-16-20-26-27 8 9 15 20 20 30-8 3-16 3-23 1 0-7-1-13-4-20 1 5 1 8-1 11Z"

/** Brand mark matching ikon.svg: emerald squircle with single terraced leaf. */
@Composable
fun SmartAgroMark(modifier: Modifier = Modifier, showTile: Boolean = true) {
    Canvas(modifier.semantics { contentDescription = "Ikon Tane" }) {
        val side = min(size.width, size.height)
        val s = side / 100f
        withTransform({
            translate((size.width - side) / 2f, (size.height - side) / 2f)
            scale(s, s, Offset.Zero)
        }) {
            if (showTile) {
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF2D7257), Color(0xFF0B3D32)),
                        start = Offset.Zero,
                        end = Offset(90f, 100f),
                    ),
                    size = Size(100f, 100f),
                    cornerRadius = CornerRadius(23f, 23f),
                )
            }
            drawPath(
                path = illustrationPaths.get(SMART_AGRO_LEAF_PATH),
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFA0D099), Color(0xFFF2F8CF)),
                    start = Offset(20f, 78f),
                    end = Offset(78f, 22f),
                ),
            )
        }
    }
}

private val illustrationPaths = object : LruCache<String, Path>(192) {
    override fun create(key: String): Path = PathParser().parsePathString(key).toPath()
}

private fun roundStroke(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val rootLine = roundStroke(2.2f)
private val orchidRoot = roundStroke(4.2f)
private val potLine = roundStroke(1.6f)
private val genericStem = roundStroke(3f)
private val chiliStem = roundStroke(4.5f)
private val orchidStem = roundStroke(3.6f)
private val deviceLine = Stroke(1.6f)
private val deviceRing = Stroke(1.4f)
private val bulbLine = Stroke(1.2f)
private val petalLine = Stroke(.7f)

private fun DrawScope.svg(d: String, color: Color, stroke: Stroke? = null) {
    drawPath(
        illustrationPaths.get(d),
        color,
        style = stroke ?: Fill,
    )
}

private fun smoothstep(t: Float): Float = t.coerceIn(0f, 1f).let { u -> u * u * (3f - 2f * u) }
private fun dirOf(side: Int, elev: Float): Float = if (side > 0) -elev else 180f + elev

private const val steps = 10
private fun FloatArray.point(i: Int) = Offset(this[i * 2], this[i * 2 + 1])
private fun FloatArray.point(i: Int, x: Float, y: Float) { this[i * 2] = x; this[i * 2 + 1] = y }
private class Ribbon {
    val left = FloatArray((steps + 1) * 2)
    val right = FloatArray((steps + 1) * 2)
    val spine = FloatArray((steps + 1) * 2)
    val path = Path()
}
private val ribbonEdge = roundStroke(1f)
private val ribLine = Stroke(1.1f, cap = StrokeCap.Round)

private fun DrawScope.drawRibbon(ribbon: Ribbon,
    x: Float,
    y: Float,
    angleDeg: Float,
    len: Float,
    curveDeg: Float,
    width: Float,
    shape: (Float) -> Float,
    fill: Color,
    edge: Color? = null,
    rib: Color? = null,
) {
    if (len <= 1.5f) return
    val left = ribbon.left
    val right = ribbon.right
    val spine = ribbon.spine
    var px = x
    var py = y
    var th = (angleDeg * PI / 180.0).toFloat()
    val dth = (curveDeg * PI / 180.0).toFloat() / steps
    val step = len / steps
    for (i in 0..steps) {
        val t = i.toFloat() / steps
        val w = width * shape(t) * 0.5f
        val nx = -sin(th)
        val ny = cos(th)
        left.point(i, px + nx * w, py + ny * w)
        right.point(i, px - nx * w, py - ny * w)
        spine.point(i, px, py)
        th += dth
        px += cos(th) * step
        py += sin(th) * step
    }
    val body = ribbon.path.apply {
        rewind()
        moveTo(left.point(0).x, left.point(0).y)
        for (i in 1 until steps) {
            val a = left.point(i)
            val b = left.point(i + 1)
            quadraticTo(a.x, a.y, (a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
        }
        lineTo(left.point(steps).x, left.point(steps).y)
        lineTo(right.point(steps).x, right.point(steps).y)
        for (i in steps - 1 downTo 1) {
            val a = right.point(i)
            val b = right.point(i - 1)
            quadraticTo(a.x, a.y, (a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
        }
        lineTo(right.point(0).x, right.point(0).y)
        close()
    }
    drawPath(body, fill)
    if (edge != null) drawPath(body, edge, style = ribbonEdge)
    if (rib != null) {
        val mid = ribbon.path.apply {
            rewind()
            moveTo(spine.point(0).x, spine.point(0).y)
            for (i in 1 until steps) {
                val a = spine.point(i)
                val b = spine.point(i + 1)
                quadraticTo(a.x, a.y, (a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
            }
            lineTo(spine.point(steps).x, spine.point(steps).y)
        }
        drawPath(mid, rib, style = ribLine)
    }
}

/**
 * Interactive 460 x 485 plant stage ported from Fase 2 plantScene/plants.ts + parts.ts:
 * organic ribbon leaves, blossoms/fruit, shallot bulbs, orchid spikes, cutaway soil + drainage gravel,
 * and the Smart Agro solar sensor seated on the right rim. Motion settles cleanly to equilibrium on touch (no loop).
 */
@Composable
fun PlantScene(
    modifier: Modifier = Modifier,
    onion: Boolean = false,
    moisture: Double? = null,
    cutaway: Boolean = true,
    day: Int? = 35,
    interactive: Boolean = false,
    daylight: Boolean? = null,
    cloudy: Boolean? = null,
    speciesId: Int = if (onion) 2 else 1,
    arrival: Any? = null,
) {
    var touch by remember { mutableIntStateOf(0) }
    val response = remember { Animatable(0f) }
    LaunchedEffect(touch) {
        if (touch > 0) {
            response.animateTo(1f, tween(240, easing = FastOutSlowInEasing))
            response.animateTo(0f, tween(720, easing = FastOutSlowInEasing))
        }
    }
    val trailing by animateFloatAsState(response.value, tween(160), label = "Leaf follow through")
    val species by animateFloatAsState(if (onion) 1f else 0f, tween(560), label = "Plant species")
    val observedMoisture = moisture?.takeIf { it.isFinite() && it in 0.0..100.0 }
    val hasMoisture by animateFloatAsState(if (observedMoisture != null) 1f else 0f, tween(440), label = "Soil reading visibility")
    val shell by animateFloatAsState(if (cutaway) 0f else 1f, tween(560), label = "Pot cutaway")
    val growth by animateFloatAsState(day?.let { min(1f, .12f + it / if (onion) 48f else 62f) } ?: .65f,
        tween(320), label = "Illustrative growth")
    // A new reading ([arrival] changed) that raised the index arrives as water: the wetter soil spreads down from the
    // surface over 1.8 s. Drying and every other change settle in place. Without a reading the soil stays neutral.
    val targetWet = observedMoisture?.div(100)?.toFloat() ?: .5f
    var baseWet by remember { mutableFloatStateOf(targetWet) }
    val front = remember { Animatable(1f) }
    LaunchedEffect(targetWet, arrival) {
        if (arrival != null && targetWet > baseWet + .02f) { front.snapTo(0f); front.animateTo(1f, tween(1800, easing = FastOutSlowInEasing)) }
        baseWet = targetWet
    }
    val wet by animateFloatAsState(targetWet, tween(600), label = "Soil moisture")
    val before by animateFloatAsState(baseWet, tween(600), label = "Soil before water")
    val neutralSoil = Color(0xFF82766D)
    fun soil(w: Float) = androidx.compose.ui.graphics.lerp(neutralSoil, androidx.compose.ui.graphics.lerp(Color(0xFFAB8B6C), Color(0xFF473B31), w), hasMoisture)
    val media = soil(before)
    val arriving = soil(wet)
    // Leaves droop as the index falls below 40, the same rule as the web stage; they straighten after water arrives.
    val dry by animateFloatAsState(observedMoisture?.let { ((40 - it) / 40).toFloat().coerceIn(0f, 1f) } ?: 0f,
        tween(1400, easing = FastOutSlowInEasing), label = "Leaves droop when dry")
    val sky by animateFloatAsState(if (daylight == null) 0f else 1f, tween(600), label = "Weather scene visibility")
    val night by animateFloatAsState(if (daylight == false) 1f else 0f, tween(600), label = "Weather scene daylight")
    val cloud by animateFloatAsState(if (cloudy == true) 1f else 0f, tween(600), label = "Weather scene clouds")
    val interaction = if (!interactive) Modifier else Modifier.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        role = Role.Button,
        onClickLabel = "Gerakkan daun",
        onClick = { touch++ },
    )
    val ribbon = remember { Ribbon() }
    val shellBrush = remember { Brush.horizontalGradient(listOf(Color(0xFF9B7D6A), Soil, Color(0xFFCEB29C))) }
    Canvas(modifier.then(interaction)) {
        val s = min(size.width / 460f, size.height / 485f)
        withTransform({ translate((size.width - 460 * s) / 2, (size.height - 485 * s) / 2); scale(s, s, Offset.Zero) }) {
            if (sky > .001f) {
                drawCircle(Color(0xFFD5B463).copy(alpha = sky * (1f - night)), 23f, Offset(345f, 72f))
                drawCircle(Color(0xFFB0BCB6).copy(alpha = sky * night), 20f, Offset(345f, 72f))
                drawOval(Color(0xFFA6B5AC).copy(alpha = sky * cloud * .7f), Offset(299f, 77f), Size(96f, 25f))
            }
            // Anchored pot foundation across Cabai & Bawang so in-place species crossfades keep pot grounded.
            val orchid = speciesId == 3
            drawOval(Color(0x1818211B), Offset(83f, 439f), Size(290f, 24f))
            if (orchid) {
                val barkPath = "M118 316H336L314 435Q226 446 140 435Z"
                svg(barkPath, Color(0xFF3B2F26))
                svg(barkPath, Color(0xFF13202A).copy(alpha = wet * hasMoisture * .5f))
                clipPath(illustrationPaths.get(barkPath)) {
                    repeat(28) { i ->
                        val cx = 132f + ((i * 53) % 192)
                        val cy = 326f + ((i * 31) % 102)
                        drawOval(Color(if (i % 2 == 0) 0xFF7A5A3D else 0xFF5D432E).copy(alpha = 1f - shell * .5f), Offset(cx, cy), Size(20f, 13f))
                    }
                    withTransform({ scale(1f, .28f + growth * .72f, Offset(225f, 315f)) }) {
                        svg("M192 318Q184 352 204 388T188 424M224 316Q238 348 214 384T236 422M262 318Q278 352 252 390T270 424", Color(0xFFB8C9A8), orchidRoot)
                    }
                }
                svg("M104 313H350L321 444Q226 459 133 444Z", Color(0x42FFFFFF))
                svg("M104 313H350L321 444Q226 459 133 444Z", Color(0xD8FFFFFF), potLine)
                svg("M102 306Q225 295 352 306L350 318Q225 307 104 318Z", Color(0x88FFFFFF))
            } else {
                svg("M104 313H350L321 444Q226 459 133 444Z", Color(0xFFB99B87))
                val mediaPath = "M114 316H340L314 435H140Z"
                svg(mediaPath, media)
                clipRect(110f, 316f, 342f, 316f + 124f * front.value) { svg(mediaPath, arriving) }
                // Soil & drainage gravel band when pot wall is cut open.
                clipPath(illustrationPaths.get(mediaPath)) {
                    svg("M119 339Q181 334 231 341T335 337M127 372Q175 378 228 371T326 376", Color(0xFF8E745E), ribbonEdge)
                    drawRect(Color(0xFF8A8579), Offset(114f, 412f), Size(226f, 26f))
                    repeat(10) { i ->
                        drawOval(Color(if (i % 2 == 0) 0xFFA8A396 else 0xFF7C776B), Offset(138f + i * 19f, 416f + (i % 3) * 5f), Size(16f, 10f))
                    }
                }
                clipRect(110f, 316f, 342f, 316f + 124f * (1f - shell)) {
                    withTransform({ scale(1f, .28f + growth * .72f, Offset(225f, 315f)) }) {
                        svg("M226 307Q228 338 215 357T222 415M227 327Q248 344 253 374L270 398M221 335Q189 351 184 379L174 402M222 355Q207 382 204 424", Color(0xFFDBC49D), rootLine)
                        svg("m217 350-21 10-16-2m33 17 15 11 5 20m-31-53-18 6-15 15m76-22 21 8 11 24m-20-13-9 20 4 15m-47-1-19 10-9 14m26-1 9 9m-44-23-16 3m57 10 8 9m-23-2-10 8m65-28 12 5", Color(0xFFDBC49D), ribbonEdge)
                    }
                    // Steel probe tips peeking into cut-open soil below rim-mounted Smart Agro sensor.
                    repeat(2) { i ->
                        val px = 291f + i * 16f
                        drawRoundRect(Color(0xFFCDD6CD), Offset(px, 316f), Size(4.4f, 30f), CornerRadius(2f))
                        drawLine(Color(0xFF6A7A70), Offset(px, 326f), Offset(px + 4.4f, 326f), 1.4f)
                        drawLine(Color(0xFF6A7A70), Offset(px, 336f), Offset(px + 4.4f, 336f), 1.4f)
                    }
                }
                svg("M102 306Q225 295 352 306L350 318Q225 307 104 318Z", Color(0xFFCEB29C))
            }

            // Smart Agro cartoon device sitting cleanly on the right pot rim (y=252..310).
            drawPotDevice(x = 278f, y = 258f, online = observedMoisture != null)

            // Crown
            if (speciesId in 1..2) repeat(2) { index ->
                val isOnion = index == 1
                val opacity = if (isOnion) species else 1f - species
                if (opacity > .001f) withTransform({ rotate(response.value * 1.4f, Offset(225f, 312f)) }) {
                    plantCrown(ribbon, isOnion, growth, day ?: 0, opacity, dry, response.value, trailing)
                }
            }
            if (speciesId !in 1..2) {
                orchidOrGenericCrown(ribbon, speciesId, growth, day ?: 0, dry, response.value, trailing)
            }
            if (!orchid && shell > .001f) {
                drawPath(
                    illustrationPaths.get("M114 316H340L314 435Q226 450 140 435Z"),
                    shellBrush, alpha = shell,
                )
            }
            if (!orchid) {
                svg("M125 443Q226 454 328 442L335 449Q227 467 118 451Z", Color(0xFF9B7D6A))
            }
        }
    }
}

private fun DrawScope.drawPotDevice(x: Float, y: Float, online: Boolean) {
    // Solar panel roof + off-white squircle body + sage base skirt + steady LED.
    drawRoundRect(Color(0xFF35525E), Offset(x + 6f, y - 5f), Size(34f, 9f), CornerRadius(3f))
    drawRoundRect(Color(0xFF4F7384), Offset(x + 9f, y - 3f), Size(28f, 5f), CornerRadius(1.5f))
    drawRoundRect(Color(0xFFECE6CF), Offset(x, y + 2f), Size(46f, 48f), CornerRadius(14f))
    drawRoundRect(Color(0xFF857F5C), Offset(x, y + 2f), Size(46f, 48f), CornerRadius(14f), style = deviceLine)
    drawRoundRect(Color(0xFF4D6556), Offset(x + 2f, y + 36f), Size(42f, 14f), CornerRadius(8f))
    drawCircle(if (online) Color(0xFF52C88F) else Color(0xFFE0A23A), 3.4f, Offset(x + 14f, y + 17f))
    drawCircle(Color(0xFF2F5A3C), 2.5f, Offset(x + 28f, y + 18f), style = deviceRing)
}

private val orchidBlooms = arrayOf(Offset(235f, 46f), Offset(222f, 22f), Offset(228f, 0f))
private val bulbs = arrayOf(-24f to .75f, 22f to .8f, -1f to 1f)
private val chiliBlooms = arrayOf(Offset(195f, 208f), Offset(256f, 186f), Offset(208f, 152f))
private val pods = arrayOf(Triple(196f, 198f, 16f), Triple(252f, 182f, -18f), Triple(216f, 148f, 10f))
private val orchidRoots = arrayOf(180f to -1, 270f to 1, 196f to -1)
private val orchidLeaves = arrayOf(Triple(-1, 14f, 108f), Triple(1, 14f, 108f), Triple(-1, 32f, 92f), Triple(1, 32f, 92f))

private fun DrawScope.plantCrown(ribbon: Ribbon, onion: Boolean, growth: Float, day: Int, opacity: Float, dry: Float, response: Float, trailing: Float) {
    val h = 214f * growth
    if (onion) {
        val bulbScale = smoothstep(((day - 8f) / 40f).coerceIn(0f, 1f))
        val bw = 18f + 16f * bulbScale
        val bh = 18f + 12f * bulbScale
        // Cluster of purple-rose shallot bulbs at soil level.
        for ((bx, s) in bulbs) {
            drawOval(Color(0xFFB57681).copy(alpha = opacity), Offset(214f + bx - bw * s * .5f, 314f - bh * s), Size(bw * s, bh * s))
            drawOval(Color(0xFF8E5368).copy(alpha = opacity), Offset(214f + bx - bw * s * .5f, 314f - bh * s), Size(bw * s, bh * s), style = bulbLine)
        }
        val ripe = ((day - 48f) / 17f).coerceIn(0f, 1f)
        repeat(9) { i ->
            val c = (i - 4f) / 4f
            val side = if (c < 0f) -1f else 1f
            val leafLen = (68f + 150f * growth) * (.68f + .32f * (1f - abs(c)))
            val curve = side * (abs(c) * 18f + dry * 28f + ripe * 24f) + side * (response * (1f - i / 9f) + trailing * (i / 9f) * 2f) * 2.5f
            val fill = lerpColor(Color(if (i % 2 == 0) 0xFF4F8F46 else 0xFF6AA650), Color(0xFFC3BD6A), ripe * .75f).copy(alpha = opacity)
            drawRibbon(ribbon,
                x = 198f + i * 4.5f,
                y = 304f,
                angleDeg = -90f + c * 22f,
                len = leafLen,
                curveDeg = curve,
                width = 8.4f,
                shape = { t -> if (t < .07f) .55f + t * 6f else 1f - t.pow(3.2f) * .92f },
                fill = fill,
                edge = Color(0xFF33642D).copy(alpha = opacity),
                rib = Color(0xFFB6E0A4).copy(alpha = opacity * .65f),
            )
        }
    } else {
        val green = Color(0xFF52714B).copy(alpha = opacity)
        ribbon.path.apply { rewind(); moveTo(227f, 311f); quadraticTo(217f, 315f - h / 2, 226f, 310f - h) }
        drawPath(ribbon.path, green, style = chiliStem)
        val count = min(7, 2 + day.coerceAtLeast(0) / 8)
        repeat(count * 2) { i ->
            val tier = i / 2
            val side = if (i % 2 == 1) 1 else -1
            val y = 292f - (tier + 1) * h / (count + 1)
            val leafLen = (52f + (count - tier) * 5f) * min(1f, growth + .4f)
            val elev = (38f - tier * 3f) - dry * 16f
            val twist = side * (response * (1f - tier.toFloat() / count) * 2f + trailing * tier / count * 3f)
            rotate(twist, Offset(225f, y + 10f)) {
                drawLine(green, Offset(225f, y + 12f), Offset(225f + side * 14f, y + 4f), 2f, cap = StrokeCap.Round)
                drawRibbon(ribbon,
                    x = 225f + side * 13f,
                    y = y + 4f,
                    angleDeg = dirOf(side, elev),
                    len = leafLen,
                    curveDeg = side * (14f + dry * 22f),
                    width = leafLen * .46f,
                    shape = { t -> sin(PI * t.pow(.72f)).toFloat() },
                    fill = Color(if (i % 3 == 0) 0xFF789367 else 0xFF52714B).copy(alpha = opacity),
                    edge = Color(0xFF37692F).copy(alpha = opacity),
                    rib = Color(0xFFA9D79A).copy(alpha = opacity * .7f),
                )
            }
        }
        // Flowers after day 31, chili pods after day 56.
        if (day >= 31 && day < 68) {
            val bloomAlpha = smoothstep((day - 31f) / 10f) * (1f - smoothstep((day - 56f) / 12f))
            chiliBlooms.forEach { fc ->
                repeat(5) { k ->
                    rotate(k * 72f, fc) {
                        drawOval(Color(0xFFFBFAF2).copy(alpha = opacity * bloomAlpha), Offset(fc.x - 3f, fc.y - 10f), Size(6f, 10f))
                    }
                }
                drawCircle(Color(0xFFE3D98A).copy(alpha = opacity * bloomAlpha), 2.5f, fc)
            }
        }
        if (day >= 56) {
            val podScale = smoothstep((day - 56f) / 12f)
            val podColor = lerpColor(Color(0xFF7FAE4E), Color(0xFFC4472F), ((day - 56f) / 30f).coerceIn(0f, 1f)).copy(alpha = opacity)
            pods.forEach { (px, py, rot) ->
                withTransform({ translate(px, py); rotate(rot, Offset.Zero); scale(podScale, podScale, Offset.Zero) }) {
                    svg("M0 0C3 9 4 20 1.5 32C-1 22 -3 10 0 0Z", podColor)
                    drawCircle(Color(0xFF4F7F3A).copy(alpha = opacity), 2.6f, Offset.Zero)
                }
            }
        }
    }
}

private fun DrawScope.orchidOrGenericCrown(ribbon: Ribbon, speciesId: Int, growth: Float, day: Int, dry: Float, response: Float, trailing: Float) {
    withTransform({ rotate(response * 1.4f + trailing * 1.2f, Offset(225f, 310f)) }) {
        if (speciesId == 3) {
            // Aerial orchid roots spilling gracefully outside rim.
            for ((rx, side) in orchidRoots) {
                drawRibbon(ribbon, rx, 306f, if (side > 0) -14f else 194f, 66f, side * 78f, 6.2f, { 1f - it * .45f }, Color(0xFFB4C4A6), Color(0xFF8DA07F))
            }
            // Layered oval leaves
            orchidLeaves.forEach { (side, elev, len) ->
                drawRibbon(ribbon,
                    225f + side * 4f, 302f, dirOf(side, elev - dry * 12f), len * growth.coerceAtLeast(.4f), side * (36f + dry * 16f),
                    34f, { sin(PI * it.pow(.78f)).pow(.55).toFloat() }, Color(0xFF2F6B3D), Color(0xFF265A31), Color(0xFFBFE3A8),
                )
            }
            // Orchid spike & blooms
            val sp = smoothstep((day - 20f) / 40f).coerceAtLeast(.35f)
            val topY = 300f - 170f * sp
            ribbon.path.apply { rewind(); moveTo(225f, 300f); quadraticTo(244f, (300f + topY) / 2, 228f, topY) }
            drawPath(ribbon.path, Color(0xFF7D9457), style = orchidStem)
            orchidBlooms.forEachIndexed { idx, c ->
                val sc = 1f - idx * .12f
                withTransform({ translate(c.x, topY + c.y); scale(sc, sc, Offset.Zero) }) {
                    repeat(5) { i ->
                        rotate(i * 72f, Offset.Zero) {
                            drawOval(Color(0xFFF6F1FA), Offset(-11f, -25f), Size(22f, 26f))
                            drawOval(Color(0xFFD6CFDC), Offset(-11f, -25f), Size(22f, 26f), style = petalLine)
                        }
                    }
                    drawOval(Color(0xFFB0467F), Offset(-6f, -3f), Size(12f, 14f))
                    drawCircle(Color(0xFFE8C34A), 3.4f, Offset(0f, 1f))
                }
            }
        } else {
            val green = Color(0xFF52714B)
            for (side in -1..1 step 2) rotate(side * 24f, Offset(225f, 310f)) {
                drawOval(green, Offset(if (side < 0) 155f else 225f, 267f), Size(70f, 35f))
            }
            svg("M225 310Q244 225 228 164", green, genericStem)
            if (speciesId == 4) {
                val center = Offset(228f, 164f)
                repeat(8) { i ->
                    rotate(i * 45f, center) {
                        drawOval(Color(0xFFE6B8C8), Offset(212f, 119f), Size(32f, 48f))
                    }
                }
                drawCircle(Color(0xFFD8B25B), 9f, center)
            } else drawOval(green, Offset(202f, 153f), Size(30f, 18f))
        }
    }
}
