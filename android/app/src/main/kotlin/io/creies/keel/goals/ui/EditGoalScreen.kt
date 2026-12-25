package io.creies.keel.goals.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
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
        AmountEntry("Necesito", read.target, { v -> model.edit { copy(target = v) } }, "amount", large = true, error = state.said(read.targetError))
        DateEntry("Para el", form.deadline, { v -> model.edit { copy(deadline = v) } }, "deadline", help = "Déjalo sin elegir si no hay prisa.", onClear = { model.edit { copy(deadline = null) } })
    }
}
