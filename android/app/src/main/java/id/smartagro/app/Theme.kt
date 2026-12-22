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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
// Aliases kept so existing callers stay binary-compatible.
val General = Geist
val Fraunces = Geist
// Still read by the old illustrations; they leave with A4b.
val Moss = Color(0xFF2F5A3C)
val Sage = Color(0xFFC3DF95)
val Soil = Color(0xFFB99B87)
val Water = Color(0xFF4A7888)

/**
 * Semantic colors in the iOS sense: a grouped canvas, cells on it, and text in three emphasis levels.
 * Light is the Smart Agro "Sage and moss" palette (website brand). Dark (2026-12-05) is Radix olive, a grey with a
 * faint yellow-green cast, with a faded sage tint: the old moss dark read "too green". Contrast floors are pinned by
 * PaletteTest (ink 7:1, secondary/tint/warn 4.5:1 on cell). Tertiary is for glyphs and disabled states only.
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
     * green stays for actions and selection. Status inks are >= 4.5:1 on cell in both appearances. */
    val dryInk: Color, val okInk: Color, val wetInk: Color, val band: Color, val onTint2: Color,
    val pot: Color, val potRim: Color, val soilDry: Color, val soilWet: Color, val leaf: Color, val leaf2: Color, val fruit: Color,
)
internal val LightPalette = Palette(false,
    canvas = Color(0xFFD8E6D9), cell = Color(0xFFF4F8EF), raised = Color(0xFFFFFFFF),
    ink = Color(0xFF18211B), secondary = Color(0xFF55615A), tertiary = Color(0xFF8A948C),
    separator = Color(0x2418211B), fill = Color(0x1418211B), pressed = Color(0x0F18211B),
    tint = Color(0xFF2F5A3C), onTint = Color(0xFFF6F7F2), soft = Color(0xFFE3E8D8), onSoft = Color(0xFF1C2F12),
    warn = Color(0xFFB84A33), water = Color(0xFF2E6E84), sun = Color(0xFFB8860B),
    bar = Color(0xB8F4F8EF), barEdge = Color(0x66FFFFFF), shadow = Color(0x2E18211B),
    dryInk = Color(0xFF8A5A12), okInk = Color(0xFF5E4631), wetInk = Color(0xFF2E6E84), band = Color(0x212F5A3C), onTint2 = Color(0xD6F6F7F2),
    pot = Color(0xFFC4866A), potRim = Color(0xFFA86C52), soilDry = Color(0xFFDBC69E), soilWet = Color(0xFF4E3B2C),
    leaf = Color(0xFF4D7A3E), leaf2 = Color(0xFF6E9A52), fruit = Color(0xFFC2412F))
internal val DarkPalette = Palette(true,
    canvas = Color(0xFF0D211B), cell = Color(0xFF193229), raised = Color(0xFF254335),
    ink = Color(0xFFECEEEC), secondary = Color(0xFFAFB5AD), tertiary = Color(0xFF7A8177),
    separator = Color(0xFF395547), fill = Color(0x1FECEEEC), pressed = Color(0x14ECEEEC),
    tint = Color(0xFFC4DE9F), onTint = Color(0xFF151913), soft = Color(0xFF294936), onSoft = Color(0xFFDDE3D4),
    warn = Color(0xFFD8907A), water = Color(0xFF8FB3C0), sun = Color(0xFFD6BC82),
    bar = Color(0xB8193229), barEdge = Color(0x1AFFFFFF), shadow = Color(0x73000000),
    dryInk = Color(0xFFD6B07A), okInk = Color(0xFFC9A086), wetInk = Color(0xFF8FB3C0), band = Color(0x24C4DE9F), onTint2 = Color(0xD1151913),
    pot = Color(0xFF94695A), potRim = Color(0xFF775448), soilDry = Color(0xFFA0907A), soilWet = Color(0xFF382D25),
    leaf = Color(0xFF8FA582), leaf2 = Color(0xFFA9BC9C), fruit = Color(0xFFD27462))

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
    val largeTitle = g(34, 40, FontWeight.SemiBold, -0.025).copy(fontFamily = FontFamily.Serif)
    val title1 = g(28, 34, FontWeight.SemiBold, -0.02).copy(fontFamily = FontFamily.Serif)
    val title2 = g(22, 28, FontWeight.SemiBold, -0.015).copy(fontFamily = FontFamily.Serif)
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
    fun press() { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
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
@Composable fun AgroTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val p = if (darkTheme) DarkPalette else LightPalette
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
