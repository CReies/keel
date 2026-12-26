package io.creies.keel.goals.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.currenciesOf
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
import io.creies.keel.core.format.pluralize
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalForm
import io.creies.keel.goals.domain.GoalKind
import io.creies.keel.goals.domain.GoalReading
import io.creies.keel.goals.domain.formOf
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

/** The one a form is about, or what to show meanwhile. */
@Composable
internal fun goalOf(id: String, title: String): Goal? {
    val navigator = LocalNavigator.current
    val list by LocalSession.current.goals.all.collectAsState()
    val g = list?.run { goals + closed }?.find { it.id == id }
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
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val g = if (place.isNew) null else goalOf(place.id, "Editar objetivo") ?: return
    val list by session.goals.all.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    var form by rememberSaveable(stateSaver = jsonSaver(GoalForm.serializer())) { mutableStateOf(formOf(g)) }
    val expenses = list?.totals?.find { it.currency == form.currency }?.monthlyExpenses?.takeIf { it > 0 }
    val read = remember(form, expenses) { GoalReading(form, expenses) }
    FormPage(
        if (g == null) "Agregar objetivo" else "Editar objetivo", "Guardar objetivo", navigator::back,
        {
            saving.save(read.isReady, { if (g != null) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.GoalPage(place.id)) }) {
                session.goals.saw(if (g == null) session.client.goals.addGoal(place.id, form.currency, read.data()) else session.client.goals.changeGoal(g, read.data(editing = true)))
                session.notices.say("Objetivo guardado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !read.isReady, isOffline = !connection.online,
    ) {
        Segment(GoalKind.entries.map { it to it.label }, form.kind, { v -> form = form.copy(kind = v) })
        TextEntry("Nombre", read.name, { v -> form = form.copy(name = v) }, "name", error = saving.said(read.nameError), limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        val currencies = currenciesOf(accounts.orEmpty(), form.currency)
        if (g == null && currencies.size > 1) Pick("Moneda", currencies.map { Option(it, it.label) }, form.currency, { v -> form = form.copy(currency = v) }, "currency")
        if (read.isEmergency) Pick(
            "Meses de gastos que cubre", (MONTHS + form.months).distinct().map { Option(it, pluralize(it, "mes", "meses")) }, form.months,
            { v -> form = form.copy(months = v, target = form.target.takeIf { expenses == null }) }, "months",
            help = expenses?.let { "Gastas en promedio ${said(it, form.currency)} al mes." } ?: "Todavía no hay un mes completo de gastos para calcularlo.",
        )
        AmountEntry("Necesito", read.target, { v -> form = form.copy(target = v) }, "amount", large = true, error = saving.said(read.targetError))
        DateEntry("Para el", form.deadline, { v -> form = form.copy(deadline = v) }, "deadline", help = "Déjalo sin elegir si no hay prisa.", onClear = { form = form.copy(deadline = null) })
        if (read.isEmergency) {
            if (form.months > 1) MonthStages(form.months, form.stops) { form = form.copy(stops = it, stagesChanged = true) }
        } else AmountStages(form.amounts, saving.said(read.stagesError)) { form = form.copy(amounts = it, stagesChanged = true) }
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
private fun AmountStages(texts: List<String>, error: String?, onChange: (List<String>) -> Unit) {
    Labelled("Etapas (opcional)", error = error) {
        texts.forEachIndexed { i, text ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                AmountEntry("Etapa ${i + 1}", text, { v -> onChange(texts.toMutableList().apply { this[i] = v }) }, "stage-$i", Modifier.weight(1f))
                IconAction(Icons.Close, "Quitar la etapa ${i + 1}") { onChange(texts.toMutableList().apply { removeAt(i) }) }
            }
        }
        if (texts.size < MAX_STAGES) Action("Agregar etapa", Modifier.testTag("add-stage")) { onChange(texts + "") }
    }
}
