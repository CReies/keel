package io.creies.keel.shared

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.creies.keel.R

/** The colors of `web/src/styles.css`, with the same names. */
@Immutable
class Palette(
    val paper: Color, val sheet: Color, val ink: Color, val muted: Color, val rule: Color, val border: Color,
    val accent: Color, val onAccent: Color, val alert: Color, val inflow: Color, val track: Color,
    /** For the charts: they stay apart with any color vision. */
    val income: Color, val spend: Color, val hues: List<Color>, val onHue: Color,
)

private val LIGHT = Palette(
    paper = Color(0xffedf2ec), sheet = Color(0xfff8faf7), ink = Color(0xff13241d), muted = Color(0xff4c5e55),
    rule = Color(0xffc2cfc5), border = Color(0xff74877c), accent = Color(0xff3a3ca6), onAccent = Color(0xffffffff),
    alert = Color(0xffa3261b), inflow = Color(0xff1f6446), track = Color(0xffd6e0d8),
    income = Color(0xff1c7a52), spend = Color(0xffbb6f12),
    hues = listOf(0xff257de0, 0xffd9561a, 0xff00937a, 0xffa87400, 0xffd9518b, 0xff008a17, 0xff6a4ce2, 0xffd93a3c).map(::Color),
    onHue = Color.White,
)
private val DARK = Palette(
    paper = Color(0xff1c2f28), sheet = Color(0xff243a32), ink = Color(0xffeff4eb), muted = Color(0xffafc0b6),
    rule = Color(0xff3b5348), border = Color(0xff7f978a), accent = Color(0xffc2c5ff), onAccent = Color(0xff171a4d),
    alert = Color(0xffffb3a6), inflow = Color(0xff9fd4bb), track = Color(0xff2d443b),
    income = Color(0xff36a378), spend = Color(0xffc9822a),
    hues = listOf(0xff338ced, 0xffe76624, 0xff00a888, 0xffd28e05, 0xffe24d8b, 0xff0aac23, 0xff9887ef, 0xffeb6263).map(::Color),
    onHue = Color(0xff13241d),
)

private val LocalPalette = staticCompositionLocalOf { LIGHT }
val palette: Palette @Composable get() = LocalPalette.current

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun face(weight: Int) = Font(R.font.keel_sans, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
private val KeelSans = FontFamily(listOf(400, 550, 600, 700).map(::face))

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
fun KeelTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) DARK else LIGHT
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val colors = base.copy(
        primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.track, onPrimaryContainer = p.ink,
        secondary = p.ink, onSecondary = p.paper, secondaryContainer = p.track, onSecondaryContainer = p.ink,
        tertiary = p.inflow, onTertiary = p.paper,
        background = p.paper, onBackground = p.ink, surface = p.paper, onSurface = p.ink,
        surfaceVariant = p.track, onSurfaceVariant = p.muted, surfaceTint = Color.Transparent,
        surfaceContainerLowest = p.sheet, surfaceContainerLow = p.sheet, surfaceContainer = p.sheet, surfaceContainerHigh = p.sheet, surfaceContainerHighest = p.track,
        inverseSurface = p.ink, inverseOnSurface = p.paper, inversePrimary = if (dark) LIGHT.accent else DARK.accent,
        error = p.alert, onError = p.paper, outline = p.border, outlineVariant = p.rule,
    )
    val corner = RoundedCornerShape(6.dp)
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colors, Shapes(corner, corner, corner, RoundedCornerShape(10.dp), RoundedCornerShape(12.dp)), TYPE, content)
    }
}
