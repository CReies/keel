package io.creies.keel.login.ui

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.language.tr

/** The same as in the server. */
const val MIN_PASSWORD = 10

/** A new one says how long it has to be, and why not once it was tried. */
@Composable
fun PasswordEntry(label: String, value: String, onChange: (String) -> Unit, tag: String, visible: Boolean, isNew: Boolean = false, tried: Boolean = false, error: String? = null, onGo: (() -> Unit)? = null) = TextEntry(
    label, value, onChange, tag,
    help = if (isNew) tr("Mínimo {MIN_PASSWORD} caracteres.", "MIN_PASSWORD" to MIN_PASSWORD) else null,
    error = error ?: if (isNew && tried && value.length < MIN_PASSWORD) tr("Le faltan caracteres: mínimo {MIN_PASSWORD}.", "MIN_PASSWORD" to MIN_PASSWORD) else null,
    keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = if (onGo == null) ImeAction.Next else ImeAction.Go, autoCorrectEnabled = false),
    actions = if (onGo == null) KeyboardActions.Default else KeyboardActions(onGo = { onGo() }),
    look = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
    fill = if (isNew) ContentType.NewPassword else ContentType.Password,
)
