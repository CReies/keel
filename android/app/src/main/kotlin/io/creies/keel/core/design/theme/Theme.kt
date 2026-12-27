package io.creies.keel.core.design.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.creies.keel.R
import io.creies.keel.core.design.effects.LocalEdge
import io.creies.keel.core.design.effects.Solid
import io.creies.keel.core.design.effects.halo
import io.creies.keel.core.design.effects.haloAlpha
import io.creies.keel.core.design.effects.shine
import io.creies.keel.core.design.effects.solid
import kotlin.math.roundToInt

/** A look for Keel. The values are in `Themes.kt`, made from `themes/`, which the web shares. */
@Immutable
class Theme(
    val id: String, val name: String, val light: Palette, val dark: Palette, val style: Style, val adornments: Both<Adornments>,
    /** Only the one that changes with the date. */ val season: Season? = null,
)

@Immutable
class Both<T>(val light: T, val dark: T) {
    fun of(isDark: Boolean) = if (isDark) dark else light
}

/** The colors of the adornments. What is `soft` may pass behind a text; the rest is only where there is none. */
@Immutable
class Adornments(val soft: List<Color>, val strong: List<Color>, val wood: Color, val flame: Color)

@Immutable
data class Palette(
    val paper: Color, val sheet: Color, val ink: Color, val muted: Color, val rule: Color, val border: Color, val track: Color,
    val accent: Color, val onAccent: Color,
    /** Of the buttons that matter most. */ val fill: Color, val onFill: Color,
    val alert: Color, val inflow: Color,
    /** For the charts: they stay apart with any color vision. */
    val bar: Color, val line: Color, val income: Color, val spend: Color, val hues: List<Color>, val onHue: Color,
    /** For the cards of the theme that gives each one its color, or what is behind the glass. */ val soft: List<Color>,
    /** For the edges and titles of the theme that is lit. */ val tubes: List<Color>,
    /** Whether whoever uses it chose the color of the charts. */
    val hasOwnChart: Boolean = false,
) {
    /** The main color of a chart, with the one it has if nobody chose another. */
    fun chart(own: Color = accent) = if (hasOwnChart) bar else own
}

@Immutable
class Corners(
    val small: Dp, val control: Dp, val button: Dp, val segment: Dp, val chip: Dp, val badge: Dp,
    val bubble: Dp, val card: Dp, val sheet: Dp, /** Of the bar at the bottom. */ val bar: Dp,
)

enum class ChartKind { Bars, Round, Dots, Lit, Glass }

@Immutable
class ChartStyle(val kind: ChartKind, val stroke: Dp, val corner: Dp)

/** How it moves and how it vibrates. */
enum class Feel { Calm, Bouncy, Dry, Spark, Smooth }
enum class Figures { Sans, Dots }
/** What is chosen is filled with the ink, as the strong buttons or with the color of a tube. */
enum class Chosen { Ink, Fill, Tube }
enum class Controls { Line, Soft, Glass }
/** `Plain` only sets apart a few things. The others have a card for each chart and each thing with its own progress. */
enum class Cards { Plain, Line, Soft, Lit, Glass }

/** What a theme changes besides the colors. */
@Immutable
class Style(
    val corners: Corners, val border: Dp, val shadow: Dp, /** How opaque the cards are. */ val surface: Float, val blur: Dp, val glow: Dp,
    /** How long everything that moves takes, against the first theme. */ val pace: Float, val feel: Feel, val figures: Figures,
    val chosen: Chosen, val controls: Controls, val cards: Cards, /** Between the dots of the page, if it has them. */ val grid: Dp, val chart: ChartStyle,
) {
    val control = RoundedCornerShape(corners.control)
    val button = RoundedCornerShape(corners.button)
    val segment = RoundedCornerShape(corners.segment)
    val chip = RoundedCornerShape(corners.chip)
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

private val LocalOnCard = staticCompositionLocalOf { false }

/** What is behind something in a card. Each `soft` has its color, in the theme that has them. */
@Composable
fun cardColor(soft: Int = 0): Color {
    val p = palette
    return if (finish.cards == Cards.Soft && !LocalOnCard.current) p.soft[soft % p.soft.size] else p.sheet
}

/** In a list, the colors that go one after the other are far from each other. */
private val TURNS = listOf(3, 1, 5, 0, 2, 4)
fun turnOf(index: Int) = TURNS[index % TURNS.size]

/** The color around a card that is lit. */
@Composable
fun edgeOf(soft: Int): Color = palette.tubes.let { if (it.isEmpty()) palette.accent else it[soft % it.size] }

/** Things that go together, apart from the page. */
@Composable
fun Modifier.card(soft: Int = 0): Modifier {
    val f = finish
    val p = palette
    val under = when (f.cards) {
        Cards.Lit -> halo(edgeOf(soft).copy(alpha = haloAlpha), f.glow * 0.6f, f.corners.card)
        Cards.Glass -> halo(p.ink.copy(alpha = if (isDark) 0f else 0.1f), 10.dp, f.corners.card, 5.dp)
        else -> shadow(f.shadow, f.card)
    }
    val piece = under.clip(f.card).background(cardColor(soft).copy(alpha = f.surface)).solid(Solid.Card)
    return when (f.cards) {
        Cards.Line -> piece.border(1.dp, p.rule, f.card)
        Cards.Lit -> piece.border(f.border, edgeOf(soft), f.card)
        Cards.Glass -> piece.border(1.dp, shine, f.card)
        else -> piece
    }
}

/** On a color, what separates things and what is behind them are a little of the ink. In what is lit, its titles have the color of its edge. */
@Composable
fun OnCard(soft: Int = 0, content: @Composable () -> Unit) {
    val cards = finish.cards
    if (cards == Cards.Lit) return CompositionLocalProvider(LocalEdge provides edgeOf(soft), content = content)
    if (cards != Cards.Soft && cards != Cards.Glass) return content()
    val p = palette
    val own = remember(p) { p.copy(rule = p.ink.copy(alpha = 0.14f), track = p.ink.copy(alpha = 0.1f)) }
    CompositionLocalProvider(LocalPalette provides own, LocalOnCard provides true, content = content)
}

/** What a gauge has still to fill. */
val groove: Color @Composable get() = when {
    finish.cards == Cards.Soft || finish.cards == Cards.Glass -> palette.ink.copy(alpha = 0.14f)
    finish.chart.kind == ChartKind.Dots -> palette.rule
    else -> palette.track
}

val chosenColor: Color @Composable get() = when (finish.chosen) {
    Chosen.Ink -> palette.ink
    Chosen.Fill -> palette.fill
    Chosen.Tube -> edgeOf(1)
}
val onChosen: Color @Composable get() = if (finish.chosen == Chosen.Fill) palette.onFill else palette.paper

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun face(weight: Int) = Font(R.font.keel_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
private val KeelSans = FontFamily(listOf(400, 550, 600, 700).map(::face))

/** Its weight goes from a trace of dots to full ones. */
private val ASSEMBLY = listOf(100, 300, 500, 700, 900)
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val KeelDots = FontFamily(ASSEMBLY.map { Font(R.font.keel_dots, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it))) })

/** Only for the leading figures. `progress` is how much of it is already there. */
@Composable
fun TextStyle.leading(progress: Float = 1f): TextStyle = when (finish.figures) {
    Figures.Sans -> this
    Figures.Dots -> copy(fontFamily = KeelDots, fontWeight = FontWeight(ASSEMBLY[(progress * ASSEMBLY.lastIndex).toInt().coerceIn(0, ASSEMBLY.lastIndex)]))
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
    CompositionLocalProvider(LocalPalette provides p, LocalStyle provides f, LocalDark provides dark, LocalOnCard provides false, LocalEdge provides Color.Unspecified) {
        MaterialTheme(colors, Shapes(RoundedCornerShape(minOf(f.corners.control, 16.dp)), f.control, f.control, f.bubble, f.card), TYPE, content)
    }
}
