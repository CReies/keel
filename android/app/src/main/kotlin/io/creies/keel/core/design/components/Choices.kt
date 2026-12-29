package io.creies.keel.core.design.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.effects.shine
import io.creies.keel.core.design.effects.springy
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.Controls
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.cardColor
import io.creies.keel.core.design.theme.chosenColor
import io.creies.keel.core.design.theme.edgeOf
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.onChosen
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.language
import io.creies.keel.core.language.tr
import java.text.Collator

/** An option of a list. The indented ones belong to the one above. */
data class Option<out T>(val value: T, val name: String, val indent: Boolean = false)

/** As a dictionary would, accents aside. */
fun <T> List<Option<T>>.byName(): List<Option<T>> {
    val order = Collator.getInstance(language.locale)
    return sortedWith { a, b -> order.compare(a.name, b.name) }
}

/** What is chosen, to touch it and choose another. */
@Composable
internal fun PickBox(label: String, name: String, open: Boolean, tag: String, enabled: Boolean = true, isWrong: Boolean = false, onOpen: () -> Unit) = Row(
    Modifier.clip(finish.control).clickable(enabled, onClickLabel = tr("Elegir"), role = Role.DropdownList, onClick = onOpen)
        .boxed(open, isWrong).testTag(tag).semantics { contentDescription = "$label: $name" },
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(name, Modifier.weight(1f), color = if (enabled) palette.ink else palette.muted, maxLines = 2)
    Icon(Icons.Down, null, tint = palette.muted)
}

@Composable
fun <T> Pick(label: String, options: List<Option<T>>, chosen: T, onPick: (T) -> Unit, tag: String, modifier: Modifier = Modifier, help: String? = null, error: String? = null, enabled: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    val name = options.firstOrNull { it.value == chosen }?.name.orEmpty()
    Labelled(label, modifier, help, error) {
        Box {
            PickBox(label, name, open, tag, enabled, error != null) { open = true }
            DropdownMenu(open, { open = false }, Modifier.heightIn(max = 420.dp), containerColor = palette.sheet) {
                options.forEach { o ->
                    DropdownMenuItem(
                        text = { Text(o.name, fontWeight = if (o.value == chosen) Strong else FontWeight.Normal, style = MaterialTheme.typography.bodyLarge) },
                        onClick = {
                            open = false
                            onPick(o.value)
                        },
                        trailingIcon = if (o.value == chosen) ({ Icon(Icons.Check, tr("Elegida")) }) else null,
                        contentPadding = PaddingValues(start = if (o.indent) 32.dp else 14.dp, end = 14.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun <T> Segment(options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val f = finish
    val glass = f.controls == Controls.Glass
    val soft = f.controls == Controls.Soft || glass
    // The rounder ones have the chosen option as another piece inside.
    val inside = if (f.cards == Cards.Plain) RectangleShape else if (soft) RoundedCornerShape((f.corners.segment - 4.dp).coerceAtLeast(0.dp)) else f.segment
    val around = if (glass) Modifier.background(p.sheet.copy(alpha = f.surface)).border(1.dp, shine, f.segment).padding(4.dp) else if (soft) Modifier.background(p.track).padding(4.dp) else Modifier.border(f.border, p.border, f.segment)
    Row(modifier.fillMaxWidth().clip(f.segment).then(around).selectableGroup()) {
        options.forEach { (value, name) ->
            val on = value == chosen
            Box(
                Modifier.weight(if (name.length > 10) 1.4f else 1f).clip(inside).background(if (on) chosenColor else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onChoose(value) }.heightIn(min = if (soft) 44.dp else 48.dp).padding(horizontal = 4.dp),
                Alignment.Center,
            ) { Text(name, color = if (on) onChosen else p.ink, fontWeight = if (on) Strong else FontWeight.Normal, maxLines = 1) }
        }
    }
}

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, /** Its color, in the theme that has them. */ soft: Int? = null, onClick: () -> Unit) {
    val p = palette
    val f = finish
    val isSoft = f.controls == Controls.Soft
    val edge = if (on) chosenColor else if (f.controls == Controls.Glass) shine else if (f.cards == Cards.Lit && soft != null) edgeOf(soft) else p.border
    val back = if (on) chosenColor else if (f.controls == Controls.Glass) p.sheet.copy(alpha = f.surface) else if (!isSoft) Color.Transparent else if (soft != null) cardColor(soft) else p.track
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.springy(source).clip(f.chip).background(back).then(if (isSoft) Modifier else Modifier.border(f.border, edge, f.chip))
            .toggleable(on, source, LocalIndication.current, role = Role.Checkbox) { onClick() }.heightIn(min = 48.dp).padding(horizontal = 15.dp),
        Alignment.Center,
    ) { Text(text, color = if (on) onChosen else p.ink) }
}

@Composable
fun Check(text: String, on: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth().clip(finish.control).toggleable(on, role = Role.Checkbox, onValueChange = onChange).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, null)
        Spacer(Modifier.width(12.dp))
        Text(text, Modifier.weight(1f))
    }
}
