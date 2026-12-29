package io.creies.keel.core.design.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.core.design.effects.halo
import io.creies.keel.core.design.effects.haloAlpha
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.leading
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.formatInput
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.parsePasted
import io.creies.keel.core.format.placesOf

/** A label, what it names and, under it, its error or its help. */
@Composable
fun Labelled(label: String?, modifier: Modifier = Modifier, help: String? = null, error: String? = null, content: @Composable () -> Unit) {
    Column(modifier, Arrangement.spacedBy(5.dp)) {
        if (label != null) Muted(label)
        content()
        if (error != null) Problem(error) else if (help != null) Muted(help)
    }
}

@Composable
internal fun Modifier.boxed(focused: Boolean, error: Boolean, minHeight: Dp = 50.dp): Modifier {
    val p = palette
    val strong = focused || error
    val light = if (focused && !error) Modifier.halo(p.accent.copy(alpha = haloAlpha), finish.glow * 0.7f, finish.corners.control) else Modifier
    return fillMaxWidth().heightIn(min = minHeight).then(light).clip(finish.control).background(p.sheet.copy(alpha = finish.surface))
        .border(if (strong) 2.dp else finish.border, if (error) p.alert else if (focused) p.accent else p.border, finish.control)
        .padding(horizontal = if (finish.corners.control > 12.dp) 16.dp else 12.dp, vertical = 10.dp)
}

@Composable
fun TextEntry(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    help: String? = null,
    error: String? = null,
    placeholder: String = "",
    lines: Int = 1,
    grows: Int = if (lines == 1) 1 else 10,
    showsLabel: Boolean = true,
    limit: Int = 200,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
    look: VisualTransformation = VisualTransformation.None,
    fill: ContentType? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Labelled(label.takeIf { showsLabel }, modifier, help, error) {
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(limit)) },
            modifier = Modifier.boxed(focused, error != null).testTag(tag).semantics {
                contentDescription = label
                if (error != null) error(error)
                if (fill != null) contentType = fill
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
            keyboardOptions = keyboard,
            keyboardActions = actions,
            singleLine = grows == 1,
            minLines = lines,
            maxLines = grows,
            visualTransformation = look,
            interactionSource = source,
            cursorBrush = SolidColor(palette.accent),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Crossfade(placeholder, animationSpec = tween(400), label = "placeholder") { Text(it, color = palette.muted) }; inner() } },
        )
    }
}

/** An amount, with cents only if its currency has them. */
@Composable
fun AmountEntry(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    field: Modifier = Modifier,
    help: String? = null,
    error: String? = null,
    signed: Boolean = false,
    large: Boolean = false,
    currency: Currency,
) = NumberEntry(label, value, onChange, tag, modifier, field, help, error, signed, large, placesOf(currency))

/** A number that groups its thousands while it is typed. The cursor is kept by counting from the end. */
@Composable
fun NumberEntry(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    field: Modifier = Modifier,
    help: String? = null,
    error: String? = null,
    signed: Boolean = false,
    large: Boolean = false,
    places: Int = 2,
    actions: KeyboardActions = KeyboardActions.Default,
) {
    var state by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (state.text != value) state = TextFieldValue(value, TextRange(value.length))
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val base = if (large) MaterialTheme.typography.displayLarge.copy(fontSize = 38.sp).leading() else MaterialTheme.typography.bodyLarge
    Labelled(label, modifier, help, error) {
        BasicTextField(
            value = state,
            onValueChange = { next ->
                val typed = next.text
                val cursor = next.selection.end
                val text = when {
                    typed == state.text -> typed
                    // Some keyboards only offer the point as decimal separator.
                    typed.length == state.text.length + 1 && cursor > 0 && typed[cursor - 1] == '.' -> typed.replaceRange(cursor - 1, cursor, localDecimals("."))
                    typed.length > state.text.length + 1 -> parsePasted(typed, places)
                    else -> typed
                }
                val tidy = formatInput(text, signed, places)
                val place = if (tidy == typed) next.selection else TextRange((tidy.length - (typed.length - cursor)).coerceIn(0, tidy.length))
                state = TextFieldValue(tidy, place)
                if (tidy != value) onChange(tidy)
            },
            modifier = field.boxed(focused, error != null, if (large) 68.dp else 50.dp).testTag(tag).semantics {
                contentDescription = label
                if (error != null) error(error)
            },
            textStyle = base.copy(color = palette.ink),
            keyboardOptions = KeyboardOptions(keyboardType = if (signed) KeyboardType.Text else if (places > 0) KeyboardType.Decimal else KeyboardType.Number),
            keyboardActions = actions,
            singleLine = true,
            interactionSource = source,
            cursorBrush = SolidColor(palette.accent),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (value.isEmpty()) Text("0", style = base, color = palette.muted); inner() } },
        )
    }
}
