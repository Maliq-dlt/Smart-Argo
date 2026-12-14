package id.smartagro.app

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val SmoothCrossfadeEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * The appearance chosen in Akun › Tampilan: 0 follows the phone, 1 is light, 2 is dark. Kept in its own preferences so
 * signing out keeps it. On a switch, a picture of the screen as it was is faded out seamlessly over the new one,
 * starting at alpha = 1 on the exact first frame of recomposition so light/dark never blinks.
 */
object Appearance {
    var choice by mutableIntStateOf(0)
        private set
    internal var before by mutableStateOf<ImageBitmap?>(null)
    /** 1f while the old snapshot still dominates (> 0.5f), dropping to 0f as the new theme settles. */
    internal var overlayAlpha by mutableFloatStateOf(0f)
    internal var capture: (suspend () -> ImageBitmap)? = null
    private fun prefs(context: Context) = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)

    /** Akun › Tampilan › "Kabar di sekitar kamera": the island (Island.kt) on or off. */
    var island by mutableStateOf(true)
        private set

    fun setIsland(context: Context, on: Boolean) {
        island = on
        prefs(context).edit().putBoolean("island", on).apply()
    }

    var alignCamera by mutableStateOf(true)
        private set
    var cameraOffset by mutableIntStateOf(0)
        private set

    fun setCameraAlignment(context: Context, align: Boolean, offset: Int) {
        alignCamera = align
        cameraOffset = offset.coerceIn(-6, 6)
        prefs(context).edit().putBoolean("alignCamera", align).putInt("cameraOffset", cameraOffset).apply()
    }

    /** The capsule's own size around the camera, in 2 dp steps of height (−3…3), as island apps let you tune it. */
    var islandSize by mutableIntStateOf(0)
        private set

    fun setIslandSize(context: Context, step: Int) {
        islandSize = step.coerceIn(-3, 3)
        prefs(context).edit().putInt("islandSize", islandSize).apply()
    }

    fun load(context: Context) {
        islandSize = prefs(context).getInt("islandSize", 0).coerceIn(-3, 3)
        alignCamera = prefs(context).getBoolean("alignCamera", true)
        cameraOffset = prefs(context).getInt("cameraOffset", 0).coerceIn(-6, 6)
        island = prefs(context).getBoolean("island", true)
        choice = prefs(context).getInt("choice", 0).coerceIn(0, 2)
        syncSystemNightMode(context, choice)
    }

    suspend fun choose(context: Context, value: Int) {
        if (value == choice) return
        // Capture cleanly before mutating theme state, then publish snapshot + new choice in one atomic snapshot so
        // Compose never renders a single unmasked frame of the new theme (zero light/dark blink).
        val captured = runCatching { capture?.invoke() }.getOrNull()
        Snapshot.withMutableSnapshot {
            before = captured
            overlayAlpha = if (captured != null) 1f else 0f
            choice = value
        }
        prefs(context).edit().putInt("choice", value).apply()
        syncSystemNightMode(context, value)
    }

    /**
     * Persists the user's light/dark/auto preference into Android 12+'s per-app UiModeManager so cold-start
     * SplashScreen launches directly in the app's chosen theme (e.g. Light on a Dark phone) with zero dark->light
     * glitch. MainActivity declares android:configChanges="uiMode" so updating this never recreates the Activity.
     */
    internal fun syncSystemNightMode(context: Context, value: Int = choice) {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            val uiMode = context.getSystemService(UiModeManager::class.java) ?: return
            val target = when (value) {
                1 -> UiModeManager.MODE_NIGHT_NO
                2 -> UiModeManager.MODE_NIGHT_YES
                else -> UiModeManager.MODE_NIGHT_AUTO
            }
            uiMode.setApplicationNightMode(target)
        }
    }

    /** Light or dark for this appearance, given whether the phone is in dark mode. */
    fun dark(system: Boolean) = when (choice) { 1 -> false; 2 -> true; else -> system }
}

/**
 * On the app's root: draws it into a hardware layer (so [Appearance] can snapshot it cleanly) and dissolves that
 * snapshot smoothly over the recomposed theme. Keying [Animatable] on [before] starts alpha at 1f on frame 0 before
 * [LaunchedEffect] runs, preventing the 1-frame new-old-new flash.
 */
@Composable internal fun Modifier.appearanceFade(reduced: Boolean): Modifier {
    val shot = rememberGraphicsLayer()
    DisposableEffect(shot) {
        Appearance.capture = { shot.toImageBitmap() }
        onDispose { Appearance.capture = null }
    }
    val before = Appearance.before
    val fade = remember(before) { Animatable(if (before != null) 1f else 0f) }
    LaunchedEffect(before, reduced) {
        if (before == null) { Appearance.overlayAlpha = 0f; return@LaunchedEffect }
        if (reduced) {
            Appearance.overlayAlpha = 0f
            if (Appearance.before === before) Appearance.before = null
            return@LaunchedEffect
        }
        // Let the new theme (and any UiModeManager config update on "Otomatis") finish layout/draw behind the opaque
        // snapshot before dissolving cleanly.
        withFrameNanos { }
        withFrameNanos { }
        fade.animateTo(0f, tween(380, easing = SmoothCrossfadeEasing)) {
            Appearance.overlayAlpha = value
        }
        Appearance.overlayAlpha = 0f
        if (Appearance.before === before) Appearance.before = null
    }
    return drawWithContent {
        shot.record { this@drawWithContent.drawContent() }
        drawLayer(shot)
        before?.let { img ->
            val a = fade.value.coerceIn(0f, 1f)
            if (a > 0.001f) {
                drawImage(
                    image = img,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(img.width, img.height),
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1)),
                    alpha = a,
                )
            }
        }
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
                val still = LocalReducedMotion.current
                val tick = animateFloatAsState(if (selected) 1f else 0f, if (still) snap() else Motion.element(), label = "Tema dipilih")
                val fill by animateColorAsState(if (selected) p.tint else Color.Transparent, if (still) snap() else tween(240), label = "radio")
                Box(Modifier.padding(top = 6.dp).size(22.dp).clip(CircleShape).background(fill)
                    .border(1.5.dp, if (selected) p.tint else p.tertiary, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(icon(PhosphorPaths.CheckBold), null, Modifier.size(13.dp).graphicsLayer {
                        alpha = tick.value
                        scaleX = .72f + .28f * tick.value
                        scaleY = scaleX
                    }, tint = p.onTint)
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = .28f), Color.Transparent, p.shadow.copy(alpha = .08f)))))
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
