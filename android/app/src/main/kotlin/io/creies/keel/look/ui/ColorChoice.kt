package io.creies.keel.look.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.theme.Lch
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.Suggestion
import io.creies.keel.core.design.theme.colorOf
import io.creies.keel.core.design.theme.hex
import io.creies.keel.core.design.theme.isDark
import io.creies.keel.core.design.theme.isHex
import io.creies.keel.core.design.theme.lchOf
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.inside
import io.creies.keel.core.language.tr

/** One of the colors of a theme: its own, one of those suggested, or any. `used` is the one it ends up being. */
@Composable
fun ColorChoice(label: String, tag: String, value: String?, own: Color, used: Color, suggestions: List<Suggestion>, note: String, onChange: (String?) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val dark = isDark
    val free = value != null && isHex(value)
    val name = if (free) tr("Otro color") else suggestions.find { it.id == value }?.name?.let { tr(it) } ?: tr("Del tema")
    fun choose(v: String?) {
        haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
        onChange(v)
    }
    Column(Modifier.animateContentSize(), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, Modifier.alignByBaseline(), fontWeight = Strong)
            Muted(name, Modifier.alignByBaseline())
        }
        FlowRow(Modifier.selectableGroup(), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
            Swatch(tr("{label}: del tema", "label" to label), "$tag-own", own, name == tr("Del tema")) { choose(null) }
            suggestions.forEach { s -> Swatch("$label: ${tr(s.name).inside()}", "$tag-${s.id}", if (dark) s.dark else s.light, value == s.id) { choose(s.id) } }
            Swatch(tr("{label}: otro color", "label" to label), "$tag-any", if (free) colorOf(value) else palette.paper, free, isAny = true) { if (!free) choose(used.hex()) }
        }
        if (free) AnyColor(label.inside(), tag, value, onChange)
        if (note.isNotEmpty()) Muted(note, Modifier.testTag("$tag-note"))
    }
}

@Composable
private fun Swatch(label: String, tag: String, color: Color, on: Boolean, isAny: Boolean = false, onChoose: () -> Unit) {
    val p = palette
    Box(
        Modifier.size(48.dp).clip(CircleShape).selectable(on, role = Role.RadioButton, onClick = onChoose).semantics { contentDescription = label }.testTag(tag)
            .border(2.dp, if (on) p.ink else Color.Transparent, CircleShape).padding(5.dp).background(color, CircleShape).border(1.dp, p.border, CircleShape),
        Alignment.Center,
    ) {
        if (isAny) Box(Modifier.size(24.dp).background(p.paper, CircleShape), Alignment.Center) { Icon(Pictures.Pencil, null, Modifier.size(15.dp), p.ink) }
    }
}

private const val MOST = 0.3
private val HUES = List(13) { colorOf(Lch(0.68, 0.17, it * 30.0)) }

/** By how it is seen, and not by what the screen mixes: moving one does not change the others. */
@Composable
private fun AnyColor(label: String, tag: String, value: String, onChange: (String) -> Unit) {
    // Gray has no hue: it is remembered here, for when the color comes back.
    var at by remember { mutableStateOf(lchOf(colorOf(value))) }
    var code by remember { mutableStateOf(value) }
    fun move(next: Lch) {
        at = next
        code = colorOf(next).hex()
        onChange(code)
    }
    Column(Modifier.fillMaxWidth()) {
        Level(tr("Tono"), label, at.hue / 360, HUES) { move(at.copy(hue = it * 360)) }
        Level(tr("Intensidad"), label, at.chroma / MOST, remember(at) { listOf(0.0, 0.5, 1.0).map { colorOf(at.copy(chroma = it * MOST)) } }) { move(at.copy(chroma = it * MOST)) }
        Level(tr("Claridad"), label, at.lightness, remember(at) { List(5) { colorOf(at.copy(lightness = it / 4.0)) } }) { move(at.copy(lightness = it)) }
        TextEntry(
            tr("Código"), code,
            {
                code = it
                val hex = "#" + it.trim().removePrefix("#").lowercase()
                if (isHex(hex)) {
                    at = lchOf(colorOf(hex))
                    onChange(hex)
                }
            },
            "$tag-code", Modifier.widthIn(max = 160.dp), limit = 7, keyboard = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false),
        )
    }
}

@Composable
private fun Level(name: String, of: String, value: Double, colors: List<Color>, onChange: (Double) -> Unit) {
    val p = palette
    val state = remember { SliderState() }
    state.value = value.toFloat().coerceIn(0f, 1f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Muted(name, Modifier.width(92.dp))
        Slider(
            state, { onChange(it.toDouble()) }, Modifier.weight(1f).semantics { contentDescription = tr("{value} de {name}", "value" to name, "name" to of) },
            thumb = { Box(Modifier.size(26.dp).background(p.paper, CircleShape).border(3.dp, p.ink, CircleShape)) },
            track = { Box(Modifier.fillMaxWidth().height(14.dp).background(Brush.horizontalGradient(colors), CircleShape)) },
        )
    }
}
