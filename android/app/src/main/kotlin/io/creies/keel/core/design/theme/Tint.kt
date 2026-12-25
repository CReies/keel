package io.creies.keel.core.design.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** What a person chose for a theme: the name of a suggestion or `#rrggbb`. */
@Immutable
data class Colors(val accent: String? = null, val paper: String? = null, val chart: String? = null)

/**
 * The colors a person chooses for a theme, made to be readable in each mode. The web does the same in `tint.ts`:
 * both are checked against `themes/vectors.json`.
 */
data class Lch(val lightness: Double, val chroma: Double, val hue: Double)

private class Rgb(val r: Double, val g: Double, val b: Double) {
    val fits get() = listOf(r, g, b).all { it > -0.0005 && it < 1.0005 }
}

private fun toLinear(v: Double) = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
private fun toGamma(v: Double) = if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055
private fun linearOf(c: Color): Rgb {
    val argb = c.toArgb()
    fun part(shift: Int) = toLinear((argb shr shift and 0xff) / 255.0)
    return Rgb(part(16), part(8), part(0))
}

private val HEX = Regex("#[0-9a-f]{6}")
fun isHex(text: String) = HEX.matches(text)
fun colorOf(hex: String) = Color(0xff000000 or hex.drop(1).toLong(16))
fun Color.hex() = "#%06x".format(toArgb() and 0xffffff)

/** OKLCH: the same lightness looks the same in any hue. */
fun lchOf(color: Color): Lch {
    val c = linearOf(color)
    val l = cbrt(0.4122214708 * c.r + 0.5363325363 * c.g + 0.0514459929 * c.b)
    val m = cbrt(0.2119034982 * c.r + 0.6806995451 * c.g + 0.1073969566 * c.b)
    val s = cbrt(0.0883024619 * c.r + 0.2817188376 * c.g + 0.6299787005 * c.b)
    val a = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s
    val y = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s
    val hue = atan2(y, a) * 180 / PI
    return Lch(0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s, hypot(a, y), if (hue < 0) hue + 360 else hue)
}

private fun rgbOf(lightness: Double, chroma: Double, hue: Double): Rgb {
    val a = chroma * cos(hue * PI / 180)
    val y = chroma * sin(hue * PI / 180)
    val l = (lightness + 0.3963377774 * a + 0.2158037573 * y).pow(3)
    val m = (lightness - 0.1055613458 * a - 0.0638541728 * y).pow(3)
    val s = (lightness - 0.0894841775 * a - 1.291485548 * y).pow(3)
    return Rgb(
        4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
        -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
        -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s,
    )
}

/** With less chroma if the screen cannot show it: the hue and the lightness stay. */
fun colorOf(lch: Lch): Color {
    val l = lch.lightness.coerceIn(0.0, 1.0)
    var c = rgbOf(l, lch.chroma, lch.hue)
    if (!c.fits) {
        var low = 0.0
        var high = lch.chroma
        repeat(16) {
            val middle = (low + high) / 2
            if (rgbOf(l, middle, lch.hue).fits) low = middle else high = middle
        }
        c = rgbOf(l, low, lch.hue)
    }
    fun part(v: Double) = floor(toGamma(v.coerceIn(0.0, 1.0)) * 255 + 0.5).toInt()
    return Color(part(c.r), part(c.g), part(c.b))
}

private fun luminance(color: Color) = linearOf(color).let { 0.2126 * it.r + 0.7152 * it.g + 0.0722 * it.b }

/** Of WCAG, from 1 to 21. */
fun contrast(a: Color, b: Color): Double {
    val x = luminance(a)
    val y = luminance(b)
    return (max(x, y) + 0.05) / (min(x, y) + 0.05)
}

private const val STEP = 0.005
private const val TEXT = 4.5
private const val MARK = 3.0

/** The same color, darker by day and lighter by night until it is read on all of them. */
private fun readable(color: Color, on: List<Color>, least: Double, dark: Boolean): Color {
    fun enough(c: Color) = on.all { contrast(c, it) >= least }
    if (enough(color)) return color
    val from = lchOf(color)
    for (i in 1..200) {
        val l = if (dark) from.lightness + i * STEP else from.lightness - i * STEP
        val c = colorOf(from.copy(lightness = l))
        if (enough(c)) return c
        if (l <= 0 || l >= 1) break
    }
    return if (dark) Color.White else Color.Black
}

/** How light the background may be. Outside of these, a text would not be read, or it would no longer be day or night. */
private class Room(val min: Double, val max: Double, val chroma: Double)
private val DAY = Room(0.935, 1.0, 0.04)
private val NIGHT = Room(0.0, 0.29, 0.05)

private fun Palette.on(chosen: Color, dark: Boolean): Palette {
    val room = if (dark) NIGHT else DAY
    val to = lchOf(chosen)
    val from = lchOf(paper)
    val l = to.lightness.coerceIn(room.min, room.max)
    val c = min(to.chroma, room.chroma)
    // More color in the background, more in the rest; but the texts stay almost neutral.
    val strength = c / max(from.chroma, 0.001)
    fun moved(color: Color, most: Double) = lchOf(color).let { colorOf(Lch(it.lightness, it.chroma * min(strength, most), to.hue)) }
    // By night it is at least this light: it has to be told apart from black.
    fun lightnessOf(x: Double, least: Double) = max(l + x - from.lightness, if (dark) least else 0.0)
    // On a gray theme there is no color to make stronger: it takes the one of the background.
    fun surface(color: Color, least: Double) = lchOf(color).let { colorOf(Lch(lightnessOf(it.lightness, least), if (from.chroma < 0.002) c else it.chroma * min(strength, 2.0), to.hue)) }
    val newPaper = colorOf(Lch(l, c, to.hue))
    val newSheet = surface(sheet, 0.18)
    val newTrack = surface(track, 0.25)
    val newSoft = soft.map { s -> lchOf(s).let { colorOf(it.copy(lightness = lightnessOf(it.lightness, 0.26))) } }
    val pages = listOf(newPaper, newSheet) + newSoft
    val everywhere = pages + newTrack
    return copy(
        paper = newPaper, sheet = newSheet, track = newTrack, soft = newSoft, rule = surface(rule, 0.34),
        ink = moved(ink, 1.0), line = readable(moved(line, 1.0), everywhere, MARK, dark),
        border = readable(moved(border, 1.5), listOf(newPaper, newSheet), MARK, dark),
        muted = readable(moved(muted, 1.5), everywhere, TEXT, dark),
        alert = readable(alert, everywhere, TEXT, dark),
        inflow = readable(inflow, everywhere, TEXT, dark),
        bar = readable(bar, everywhere, MARK, dark),
        income = readable(income, pages, MARK, dark),
        spend = readable(spend, pages, MARK, dark),
        hues = hues.map { readable(it, pages, MARK, dark) },
        // Titles are written with them.
        tubes = tubes.map { readable(it, everywhere, TEXT, dark) },
    )
}

/** One that this version does not know is the one of the theme. */
private fun pick(value: String?, list: List<Suggestion>, dark: Boolean): Color? = when {
    value == null -> null
    isHex(value) -> colorOf(value)
    else -> list.find { it.id == value }?.let { if (dark) it.dark else it.light }
}

/** With the colors chosen for it. Without any, it is the one of the theme. */
fun Theme.palette(chosen: Colors, dark: Boolean): Palette {
    val base = if (dark) this.dark else light
    val paper = pick(chosen.paper, SUGGESTIONS.paper, dark)
    val accent = pick(chosen.accent, SUGGESTIONS.accent, dark)
    val chart = pick(chosen.chart, SUGGESTIONS.chart, dark)
    if (paper == null && accent == null && chart == null) return base
    var p = if (paper != null) base.on(paper, dark) else base
    val everywhere = listOf(p.paper, p.sheet) + p.soft + p.track
    if (accent != null || paper != null) {
        val used = readable(accent ?: base.accent, everywhere, TEXT, dark)
        fun textOn(own: Color, on: Color) = listOf(own, Color.White, Color(0xff101614)).maxBy { contrast(it, on) }
        val stays = accent == null && contrast(base.onAccent, used) >= TEXT
        val onUsed = if (stays) base.onAccent else textOn(base.onAccent, used)
        p = p.copy(accent = used, onAccent = onUsed, hues = p.hues.mapIndexed { i, h -> if (base.hues[i] == base.accent) used else h }, tubes = p.tubes.mapIndexed { i, t -> if (base.tubes[i] == base.accent) used else t })
        // The buttons have the accent or, if the theme makes them softer, its hue.
        if (base.fill == base.accent) p = p.copy(fill = used, onFill = onUsed)
        else if (accent != null) {
            val own = lchOf(base.fill)
            val to = lchOf(used)
            val fill = colorOf(Lch(own.lightness, min(own.chroma, to.chroma), to.hue))
            p = p.copy(fill = fill, onFill = if (contrast(base.onFill, fill) >= TEXT) base.onFill else textOn(base.onFill, fill))
        }
    }
    return if (chart == null) p else readable(chart, everywhere, MARK, dark).let { p.copy(bar = it, line = it, hasOwnChart = true) }
}

private fun mix(a: Color, b: Color, part: Double): Color {
    val from = a.toArgb()
    val to = b.toArgb()
    fun channel(shift: Int) = floor((from shr shift and 0xff) * (1 - part) + (to shr shift and 0xff) * part + 0.5).toInt()
    return Color(channel(16), channel(8), channel(0))
}

/** What passes behind a text, as close to the background as it takes to read everything over it. */
fun Palette.behind(color: Color): Color {
    val texts = listOf(ink, muted, accent, alert, inflow) + tubes
    val marks = listOf(bar, line, income, spend) + hues
    for (i in 20 downTo 1) {
        val c = mix(paper, color, i / 20.0)
        if (texts.all { contrast(it, c) >= TEXT } && marks.all { contrast(it, c) >= MARK }) return c
    }
    return paper
}

/** What was chosen could not be used as it is in this mode. A suggestion already has one for each. */
fun wasAdjusted(chosen: String?, used: Color): Boolean {
    if (chosen == null || !isHex(chosen)) return false
    val a = lchOf(colorOf(chosen))
    val b = lchOf(used)
    fun Lch.x() = chroma * cos(hue * PI / 180)
    fun Lch.y() = chroma * sin(hue * PI / 180)
    return hypot(a.lightness - b.lightness, hypot(a.x() - b.x(), a.y() - b.y())) > 0.02
}

/** Red enough to be taken for an alert, however dark or light it is. */
fun Palette.looksLikeAlert(): Boolean {
    val a = lchOf(accent)
    val b = lchOf(alert)
    val turn = abs(a.hue - b.hue)
    return min(turn, 360 - turn) < 20 && a.chroma > b.chroma / 2
}
