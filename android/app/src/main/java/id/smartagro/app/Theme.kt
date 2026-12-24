package id.smartagro.app

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

val Geist = FontFamily(
    Font(R.font.geist_regular),
    Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semibold, FontWeight.SemiBold),
    Font(R.font.geist_bold, FontWeight.Bold),
)
val Fraunces = Geist
// Still read by the old illustrations; they leave with A4b.
val Moss = Color(0xFF2F5A3C)
val Sage = Color(0xFFC3DF95)
val Soil = Color(0xFFB99B87)
val Water = Color(0xFF4A7888)

/**
 * Semantic colors in the iOS sense: a ground, cells on it, and text in three emphasis levels. Since 2026-12-23 the whole
 * app is one warm ink on the colour of the pot last looked at ([page], PotLens.kt): actions, icons and selection are that
 * ink. Green is left to leaves and to Nagi. Contrast floors are pinned by PaletteTest (ink 7:1, secondary/tint/warn 4.5:1
 * on cell). Tertiary is for glyphs and disabled states only.
 */
@Immutable data class Palette(
    val dark: Boolean,
    val canvas: Color, val cell: Color, val raised: Color,
    val ink: Color, val secondary: Color, val tertiary: Color,
    val separator: Color, val fill: Color, val pressed: Color,
    val tint: Color, val onTint: Color, val soft: Color, val onSoft: Color,
    val warn: Color, val water: Color, val sun: Color,
    val bar: Color, val barEdge: Color, val shadow: Color,
    /* Measuring language ("garis ukur"): one color per meaning. Ochre = dry or hot, earth = within range, blue = wet or cold;
     * the ink itself is for actions and selection. Status inks are >= 4.5:1 on cell in both appearances. */
    val dryInk: Color, val okInk: Color, val wetInk: Color, val band: Color, val onTint2: Color,
    val pot: Color, val potRim: Color, val soilDry: Color, val soilWet: Color, val leaf: Color, val leaf2: Color, val fruit: Color,
    val page: Ground = Ground.Terakota, val sheet: Boolean = false,
)
internal val LightPalette = Palette(false,
    canvas = Color(0xFFF0CBB1), cell = Color(0xFFFBF5EC), raised = Color(0xFFFFFFFF),
    ink = Color(0xFF26140B), secondary = Color(0xFF4D3122), tertiary = Color(0xFF8A6E5C),
    separator = Color(0x2126140B), fill = Color(0x1726140B), pressed = Color(0x1226140B),
    tint = Color(0xFF26140B), onTint = Color(0xFFFFF6EA), soft = Color(0xFFEEDFCF), onSoft = Color(0xFF26140B),
    warn = Color(0xFFA83A22), water = Color(0xFF2C6F8A), sun = Color(0xFFB8860B),
    bar = Color(0xB8FBF5EC), barEdge = Color(0x66FFFFFF), shadow = Color(0x2E26140B),
    dryInk = Color(0xFF8A5A12), okInk = Color(0xFF4F3A2A), wetInk = Color(0xFF2C6F8A), band = Color(0x1A26140B), onTint2 = Color(0xD6FFF6EA),
    pot = Color(0xFFC4866A), potRim = Color(0xFFA86C52), soilDry = Color(0xFFDBC69E), soilWet = Color(0xFF4E3B2C),
    leaf = Color(0xFF4D7A3E), leaf2 = Color(0xFF6E9A52), fruit = Color(0xFFC2412F))
internal val DarkPalette = Palette(true,
    canvas = Color(0xFF2B1711), cell = Color(0xFF241A14), raised = Color(0xFF33271E),
    ink = Color(0xFFFBF1E4), secondary = Color(0xFFCCB8A5), tertiary = Color(0xFF97826F),
    separator = Color(0x26FBF1E4), fill = Color(0x1FFBF1E4), pressed = Color(0x14FBF1E4),
    tint = Color(0xFFFBEEDB), onTint = Color(0xFF26140B), soft = Color(0xFF3B2D23), onSoft = Color(0xFFFBF1E4),
    warn = Color(0xFFE59A82), water = Color(0xFF8CC6DC), sun = Color(0xFFD6BC82),
    bar = Color(0xB8241A14), barEdge = Color(0x1AFFFFFF), shadow = Color(0x73000000),
    dryInk = Color(0xFFE0B878), okInk = Color(0xFFD9C7B2), wetInk = Color(0xFF8CC6DC), band = Color(0x24FBF1E4), onTint2 = Color(0xD126140B),
    pot = Color(0xFF94695A), potRim = Color(0xFF775448), soilDry = Color(0xFFA0907A), soilWet = Color(0xFF382D25),
    leaf = Color(0xFF8FA582), leaf2 = Color(0xFFA9BC9C), fruit = Color(0xFFD27462))

/** The same ink on another pot's colour. */
internal fun Palette.on(ground: Ground): Palette = copy(page = ground,
    canvas = if (dark) lerp(ground.darkTop, ground.darkBottom, .5f) else lerp(ground.top, ground.bottom, .4f))
internal val Palette.pageBottom: Color get() = if (dark) page.darkBottom else page.bottom

/** A sheet is paper laid over the page: its cells are a shade lighter than the paper. */
internal val Palette.paper: Palette get() = copy(canvas = cell, cell = raised, sheet = true)

/** The page itself, the same light on every screen, so moving between tabs never changes the ground under them. */
internal fun Modifier.page(p: Palette): Modifier =
    drawBehind { drawGround(if (p.dark) p.page.darkTop else p.page.top, p.pageBottom, if (p.dark) 1f else 0f) }

/** WCAG contrast ratio between two opaque colors (1 to 21). */
internal fun contrast(a: Color, b: Color): Double {
    val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (hi + .05) / (lo + .05)
}

/** Full Geist typography (Apple Swiss): clean neo-grotesk across titles, UI copy, and tabular numerals. */
object T {
    private val trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
    private fun g(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, track: Double = 0.0, features: String? = null) =
        TextStyle(fontFamily = Geist, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
            letterSpacing = track.em, fontFeatureSettings = features, lineHeightStyle = trim)
    val largeTitle = g(34, 40, FontWeight.SemiBold, -0.025)
    val title1 = g(28, 34, FontWeight.SemiBold, -0.02)
    val title2 = g(22, 28, FontWeight.SemiBold, -0.015)
    val title3 = g(20, 25, FontWeight.SemiBold, -0.01)
    val headline = g(17, 22, FontWeight.SemiBold, -0.005)
    val body = g(17, 22)
    val callout = g(16, 21)
    val subhead = g(15, 20)
    val footnote = g(13, 18)
    val caption = g(12, 16, FontWeight.Medium)
    /** Big finance-grade readings (moisture, temperature, Sinar balance): tabular numerals that never jitter. */
    val figure = g(44, 48, FontWeight.Medium, -0.035, features = "tnum")
}

/** Older names for the [Motion] springs; all critically damped, so nothing overshoots. */
object Springs {
    fun <V> snappy(): SpringSpec<V> = Motion.element()
    fun <V> smooth(): SpringSpec<V> = Motion.screen()
    fun <V> bouncy(): SpringSpec<V> = Motion.element()
}

/** Haptics that mirror iOS feedback: a tick for selection, confirm/reject for outcomes. Silent when the system turns them off. */
class Haptics(private val view: View) {
    fun tick() { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun success() { view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY) }
    fun reject() { view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS) }
}
@Composable fun rememberHaptics(): Haptics { val view = LocalView.current; return remember(view) { Haptics(view) } }

internal val LocalPalette = staticCompositionLocalOf { LightPalette }
val palette: Palette @Composable @ReadOnlyComposable get() = LocalPalette.current

/** Phosphor path data as a vector; the tint comes from [androidx.compose.material3.Icon]. */
private val iconCache = HashMap<String, ImageVector>()
fun icon(path: String): ImageVector = iconCache.getOrPut(path) {
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 256f, viewportHeight = 256f)
        .addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black)).build()
}

/** Appearance follows the system, as HIG asks; there is no app-level light/dark switch. */
@Composable fun AgroTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) = AgroTheme(darkTheme, Ground.Terakota, content)
@Composable internal fun AgroTheme(darkTheme: Boolean, page: Ground, content: @Composable () -> Unit) {
    val p = remember(darkTheme, page) { (if (darkTheme) DarkPalette else LightPalette).on(page) }
    val scheme = if (darkTheme) darkColorScheme(
        primary = p.tint, onPrimary = p.onTint, primaryContainer = p.soft, onPrimaryContainer = p.onSoft,
        secondary = p.secondary, secondaryContainer = p.raised, onSecondaryContainer = p.ink,
        background = p.canvas, onBackground = p.ink, surface = p.cell, onSurface = p.ink,
        surfaceVariant = p.raised, onSurfaceVariant = p.secondary, surfaceContainer = p.cell, surfaceContainerLow = p.cell,
        surfaceContainerHigh = p.raised, surfaceContainerHighest = p.raised, outline = p.tertiary, outlineVariant = p.separator,
        error = p.warn, tertiary = p.water)
    else lightColorScheme(
        primary = p.tint, onPrimary = p.onTint, primaryContainer = p.soft, onPrimaryContainer = p.onSoft,
        secondary = p.secondary, secondaryContainer = p.canvas, onSecondaryContainer = p.ink,
        background = p.canvas, onBackground = p.ink, surface = p.cell, onSurface = p.ink,
        surfaceVariant = p.canvas, onSurfaceVariant = p.secondary, surfaceContainer = p.cell, surfaceContainerLow = p.cell,
        surfaceContainerHigh = p.raised, surfaceContainerHighest = p.raised, outline = p.tertiary, outlineVariant = p.separator,
        error = p.warn, tertiary = p.water)
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = Typography(
            displayLarge = T.largeTitle, displayMedium = T.largeTitle, displaySmall = T.largeTitle,
            headlineLarge = T.largeTitle, headlineMedium = T.title1, headlineSmall = T.title2,
            titleLarge = T.title3, titleMedium = T.headline, titleSmall = T.subhead.copy(fontWeight = FontWeight.SemiBold),
            bodyLarge = T.body, bodyMedium = T.subhead, bodySmall = T.footnote,
            labelLarge = T.headline, labelMedium = T.footnote.copy(fontWeight = FontWeight.Medium), labelSmall = T.caption,
        ), content = content)
    }
}

/** Light through water: what the Siram button gives off when it is pressed, and the wave it sends over the page. */
/** Water at work: lapis, deep enough to stand on a pale page, and the light in it. */
internal val Lapis = Color(0xFF1B4A9C)
internal val LapisLight = Color(0xFF2E7DD8)
/** Lapis on a dark page, where the deep one would sink. */
internal val LapisNight = Color(0xFF3672D6)

/** The Sinar card and its pocket: terracotta, cream print, the shadow they throw. The same by day and by night, as a real card is. */
internal object CardTone {
    val lit = Color(0xFFD96A37)
    val deep = Color(0xFFB24A1D)
    val ink = Color(0xFFFFF6EA)
    val shade = Color(0xFF1E0E07)
}
