@file:OptIn(ExperimentalMaterial3Api::class)

package io.creies.keel.core.design.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import java.time.LocalDate

private const val DAY_MILLIS = 86_400_000L

private data class Until(val last: String?) : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long) = last == null || utcTimeMillis <= LocalDate.parse(last).toEpochDay() * DAY_MILLIS
}

/** With `onClear` the date can be left empty. `last` is the last one that can be chosen. */
@Composable
fun DateEntry(label: String, value: String?, onChange: (String) -> Unit, tag: String, modifier: Modifier = Modifier, help: String? = null, error: String? = null, last: String? = null, onClear: (() -> Unit)? = null) {
    var open by rememberSaveable { mutableStateOf(false) }
    val name = value?.let { if (it == today()) tr("Hoy, {date}", "date" to shortDate(it)) else shortDate(it) } ?: tr("Sin elegir")
    Labelled(label, modifier, help, error) {
        Box(
            Modifier.clip(finish.control).clickable(onClickLabel = tr("Elegir"), role = Role.Button) { open = true }.boxed(open, error != null).testTag(tag)
                .semantics { contentDescription = "$label: $name" },
            Alignment.CenterStart,
        ) { Text(name, color = if (value == null) palette.muted else palette.ink, maxLines = 1) }
    }
    if (!open) return
    val state = rememberDatePickerState(LocalDate.parse(value ?: today()).toEpochDay() * DAY_MILLIS, yearRange = 1990..2100, selectableDates = Until(last))
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            Action(tr("Elegir"), look = Look.Strong) {
                state.selectedDateMillis?.let { onChange(LocalDate.ofEpochDay(it / DAY_MILLIS).toString()) }
                open = false
            }
        },
        dismissButton = {
            if (onClear != null && value != null) {
                Action(tr("Quitar"), look = Look.Quiet) {
                    onClear()
                    open = false
                }
            }
            Action(tr("Cancelar"), look = Look.Quiet) { open = false }
        },
    ) { DatePicker(state, title = null, showModeToggle = false) }
}
