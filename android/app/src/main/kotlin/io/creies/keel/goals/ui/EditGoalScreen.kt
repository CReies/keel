package io.creies.keel.goals.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Labelled
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.label
import io.creies.keel.core.format.pluralize
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalKind
import io.creies.keel.goals.domain.find
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.WhenSaved
import io.creies.keel.session.screenModel

/** The one a form is about, or what to show meanwhile. */
@Composable
internal fun goalOf(id: String, title: String): Goal? {
    val navigator = LocalNavigator.current
    val list by LocalSession.current.goals.all.collectAsState()
    val g = list?.find(id)
    if (g == null) Column {
        Header(title, onBack = navigator::back, close = true)
        if (list == null) Loading() else Empty("Ese objetivo no existe.")
    }
    return g
}

private const val MAX_STAGES = 12
private val MONTHS = listOf(1, 2, 3, 4, 5, 6, 9, 12)

@Composable
fun EditGoalScreen(place: Place.EditGoal) {
    val navigator = LocalNavigator.current
    if (!place.isNew) goalOf(place.id, "Editar objetivo") ?: return
    val model = screenModel { draft -> EditGoalViewModel(place, goals.all, accounts, tools, draft, goals::save) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { if (!place.isNew) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.GoalPage(place.id)) }
    val form = state.form
    val read = state.read.read
    val expenses = state.read.expenses
    FormPage(
        if (place.isNew) "Agregar objetivo" else "Editar objetivo", "Guardar objetivo", navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        Segment(GoalKind.entries.map { it to it.label }, form.kind, { v -> model.edit { copy(kind = v) } })
        TextEntry("Nombre", read.name, { v -> model.edit { copy(name = v) } }, "name", error = state.said(read.nameError), limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        val currencies = state.read.currencies
        if (place.isNew && currencies.size > 1) Pick("Moneda", currencies.map { Option(it, it.label) }, form.currency, { v -> model.edit { copy(currency = v) } }, "currency")
        if (read.isEmergency) Pick(
            "Meses de gastos que cubre", (MONTHS + form.months).distinct().map { Option(it, pluralize(it, "mes", "meses")) }, form.months,
            { v -> model.edit { copy(months = v, target = target.takeIf { expenses == null }) } }, "months",
            help = expenses?.let { "Gastas en promedio ${said(it, form.currency)} al mes." } ?: "Todavía no hay un mes completo de gastos para calcularlo.",
        )
        AmountEntry("Necesito", read.target, { v -> model.edit { copy(target = v) } }, "amount", large = true, error = state.said(read.targetError), currency = form.currency)
        DateEntry("Para el", form.deadline, { v -> model.edit { copy(deadline = v) } }, "deadline", help = "Déjalo sin elegir si no hay prisa.", onClear = { model.edit { copy(deadline = null) } })
        if (read.isEmergency) {
            if (form.months > 1) MonthStages(form.months, form.stops) { v -> model.edit { copy(stops = v, stagesChanged = true) } }
        } else AmountStages(form.amounts, form.currency, state.said(read.stagesError)) { v -> model.edit { copy(amounts = v, stagesChanged = true) } }
    }
}

@Composable
private fun MonthStages(before: Int, chosen: List<Int>, onChange: (List<Int>) -> Unit) {
    Labelled("Etapas para llegar a ${pluralize(before, "mes", "meses")} (opcional)") {
        (MONTHS + chosen).distinct().filter { it < before }.sorted().forEach { month ->
            Check(pluralize(month, "mes", "meses"), month in chosen, Modifier.testTag("stage-month-$month")) { checked ->
                onChange(if (checked) chosen + month else chosen - month)
            }
        }
    }
}

@Composable
private fun AmountStages(texts: List<String>, currency: Currency, error: String?, onChange: (List<String>) -> Unit) {
    Labelled("Etapas (opcional)", error = error) {
        texts.forEachIndexed { i, text ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                AmountEntry("Etapa ${i + 1}", text, { v -> onChange(texts.toMutableList().apply { this[i] = v }) }, "stage-$i", Modifier.weight(1f), currency = currency)
                IconAction(Icons.Close, "Quitar la etapa ${i + 1}") { onChange(texts.toMutableList().apply { removeAt(i) }) }
            }
        }
        if (texts.size < MAX_STAGES) Action("Agregar etapa", Modifier.testTag("add-stage")) { onChange(texts + "") }
    }
}
