// Made by web/scripts/themes.ts from themes/. Change it there.
package io.creies.keel.shared

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The first one is the one of whoever has not chosen. */
val THEMES = listOf(
    Theme(
        id = "keel", name = "Keel",
        light = Palette(
            paper = Color(0xffedf2ec),
            sheet = Color(0xfff8faf7),
            ink = Color(0xff13241d),
            muted = Color(0xff4c5e55),
            rule = Color(0xffc2cfc5),
            border = Color(0xff74877c),
            track = Color(0xffd6e0d8),
            accent = Color(0xff3a3ca6),
            onAccent = Color(0xffffffff),
            alert = Color(0xffa3261b),
            inflow = Color(0xff1f6446),
            bar = Color(0xff2f6b52),
            line = Color(0xff13241d),
            income = Color(0xff1c7a52),
            spend = Color(0xffbb6f12),
            hues = listOf(Color(0xff257de0), Color(0xffd9561a), Color(0xff00937a), Color(0xffa87400), Color(0xffd9518b), Color(0xff008a17), Color(0xff6a4ce2), Color(0xffd93a3c)),
            onHue = Color(0xffffffff),
        ),
        dark = Palette(
            paper = Color(0xff1c2f28),
            sheet = Color(0xff243a32),
            ink = Color(0xffeff4eb),
            muted = Color(0xffafc0b6),
            rule = Color(0xff3b5348),
            border = Color(0xff7f978a),
            track = Color(0xff2d443b),
            accent = Color(0xffc2c5ff),
            onAccent = Color(0xff171a4d),
            alert = Color(0xffffb3a6),
            inflow = Color(0xff9fd4bb),
            bar = Color(0xff8fc1a9),
            line = Color(0xffeff4eb),
            income = Color(0xff36a378),
            spend = Color(0xffc9822a),
            hues = listOf(Color(0xff338ced), Color(0xffe76624), Color(0xff00a888), Color(0xffd28e05), Color(0xffe24d8b), Color(0xff0aac23), Color(0xff9887ef), Color(0xffeb6263)),
            onHue = Color(0xff13241d),
        ),
        style = Style(
            corners = Corners(small = 3.dp, control = 6.dp, bubble = 10.dp, card = 12.dp, sheet = 14.dp),
            border = 1.dp,
            shadow = 0.dp,
            surface = 1f,
            blur = 0.dp,
            glow = 0.dp,
            pace = 1f,
            figures = Figures.Sans,
            chart = ChartStyle(stroke = 2.dp, corner = 3.dp),
        ),
    ),
)

val SUGGESTIONS = Suggestions(
    accent = listOf(
        Suggestion("blue", "Azul", Color(0xff1f5a96), Color(0xffa3cdfa)),
        Suggestion("teal", "Petróleo", Color(0xff0f5f6e), Color(0xff8fd6e4)),
        Suggestion("plum", "Ciruela", Color(0xff86306f), Color(0xffe8b3ee)),
        Suggestion("graphite", "Grafito", Color(0xff3d4a45), Color(0xffd3ddd7)),
    ),
    paper = listOf(
        Suggestion("mist", "Niebla", Color(0xffeef1f6), Color(0xff1d2733)),
        Suggestion("sand", "Arena", Color(0xfff5efe4), Color(0xff2e271d)),
        Suggestion("rose", "Rosa", Color(0xfff7ecef), Color(0xff33212a)),
        Suggestion("plain", "Neutro", Color(0xfffafafa), Color(0xff000000)),
    ),
    chart = listOf(
        Suggestion("blue", "Azul", Color(0xff2a66a8), Color(0xff7fb6f0)),
        Suggestion("plum", "Ciruela", Color(0xff93407d), Color(0xffdd97c6)),
        Suggestion("copper", "Cobre", Color(0xff8f5526), Color(0xffdba878)),
        Suggestion("graphite", "Grafito", Color(0xff56645e), Color(0xffb9c6bf)),
    ),
)
