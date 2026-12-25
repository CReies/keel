package io.creies.keel.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.creies.keel.R
import kotlin.math.roundToInt

/** A look for Keel. The values are in `Themes.kt`, made from `themes/`, which the web shares. */
@Immutable
class Theme(val id: String, val name: String, val light: Palette, val dark: Palette, val style: Style)

@Immutable
data class Palette(
    val paper: Color, val sheet: Color, val ink: Color, val muted: Color, val rule: Color, val border: Color, val track: Color,
    val accent: Color, val onAccent: Color, val alert: Color, val inflow: Color,
    /** For the charts: they stay apart with any color vision. */
    val bar: Color, val line: Color, val income: Color, val spend: Color, val hues: List<Color>, val onHue: Color,
    /** Whether whoever uses it chose the color of the charts. */
    val hasOwnChart: Boolean = false,
) {
    /** The main color of a chart, with the one it has if nobody chose another. */
    fun chart(own: Color = accent) = if (hasOwnChart) bar else own
}

@Immutable
class Corners(val small: Dp, val control: Dp, val bubble: Dp, val card: Dp, val sheet: Dp)

@Immutable
class ChartStyle(val stroke: Dp, val corner: Dp)

enum class Figures { Sans }

/** What a theme changes besides the colors. */
@Immutable
class Style(
    val corners: Corners, val border: Dp, val shadow: Dp, /** How opaque the cards are. */ val surface: Float, val blur: Dp, val glow: Dp,
    /** How long everything that moves takes, against the first theme. */ val pace: Float, val figures: Figures, val chart: ChartStyle,
) {
    val control = RoundedCornerShape(corners.control)
    val bubble = RoundedCornerShape(corners.bubble)
    val card = RoundedCornerShape(corners.card)
    fun time(millis: Int) = (millis * pace).roundToInt()
}

/** One of the colors that are proposed, with its version for each mode. */
@Immutable
class Suggestion(val id: String, val name: String, val light: Color, val dark: Color)
class Suggestions(val accent: List<Suggestion>, val paper: List<Suggestion>, val chart: List<Suggestion>)

private val LocalPalette = staticCompositionLocalOf { THEMES.first().light }
private val LocalDark = staticCompositionLocalOf { false }
private val LocalStyle = staticCompositionLocalOf { THEMES.first().style }
val palette: Palette @Composable get() = LocalPalette.current
val isDark: Boolean @Composable get() = LocalDark.current
val finish: Style @Composable get() = LocalStyle.current

/** Things that go together, apart from the page. */
@Composable
fun Modifier.card(): Modifier {
    val f = finish
    return shadow(f.shadow, f.card).clip(f.card).background(palette.sheet.copy(alpha = f.surface))
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun face(weight: Int) = Font(R.font.keel_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
private val KeelSans = FontFamily(listOf(400, 550, 600, 700).map(::face))

val figures: FontFamily @Composable get() = when (finish.figures) {
    Figures.Sans -> KeelSans
}

val Medium = FontWeight(550)
val Strong = FontWeight(600)

/** Digits of the same width, so the amounts line up. */
private fun style(size: Double, weight: FontWeight = FontWeight.Normal, height: Double = 1.4) =
    TextStyle(fontFamily = KeelSans, fontSize = size.sp, fontWeight = weight, lineHeight = height.em, fontFeatureSettings = "tnum, lnum")

private val BODY = style(17.0)
private val SMALL = style(15.0)
private val TYPE = Typography(
    displayLarge = style(44.0, Strong, 1.05),
    headlineSmall = style(22.0, FontWeight(650), 1.25),
    titleLarge = style(19.0, FontWeight(650), 1.25),
    titleMedium = style(17.0, Strong, 1.25),
    titleSmall = SMALL,
    bodyLarge = BODY,
    bodyMedium = SMALL,
    bodySmall = SMALL,
    labelLarge = style(17.0, Medium, 1.2),
    labelMedium = style(14.0, height = 1.2),
    labelSmall = style(14.0, height = 1.2),
)

@Composable
fun KeelTheme(theme: Theme, chosen: Colors, dark: Boolean, content: @Composable () -> Unit) {
    val p = remember(theme, chosen, dark) { theme.palette(chosen, dark) }
    val opposite = remember(theme, chosen, dark) { theme.palette(chosen, !dark).accent }
    val f = theme.style
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.track, onPrimaryContainer = p.ink,
        secondary = p.ink, onSecondary = p.paper, secondaryContainer = p.track, onSecondaryContainer = p.ink,
        tertiary = p.inflow, onTertiary = p.paper,
        background = p.paper, onBackground = p.ink, surface = p.paper, onSurface = p.ink,
        surfaceVariant = p.track, onSurfaceVariant = p.muted, surfaceTint = Color.Transparent,
        surfaceContainerLowest = p.sheet, surfaceContainerLow = p.sheet, surfaceContainer = p.sheet, surfaceContainerHigh = p.sheet, surfaceContainerHighest = p.track,
        inverseSurface = p.ink, inverseOnSurface = p.paper, inversePrimary = opposite,
        error = p.alert, onError = p.paper, outline = p.border, outlineVariant = p.rule,
    )
    CompositionLocalProvider(LocalPalette provides p, LocalStyle provides f, LocalDark provides dark) {
        MaterialTheme(colors, Shapes(f.control, f.control, f.control, f.bubble, f.card), TYPE, content)
    }
}
