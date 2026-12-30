package io.creies.keel.cards.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.creies.keel.cards.domain.StatementInput
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.toInput
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

/** What the bank charged in a cutoff, typed by hand. It rules over what Keel calculates. */
@Composable
fun StatementScreen(place: Place.Statement) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val views by session.agenda.views.collectAsState()
    val connection by session.connection.state.collectAsState()
    val model = screenModel { StatementViewModel(tools) { agenda.statement(place.card, place.cutoff, it) } }
    val saving by model.submit.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val card = views[place.card]?.summary
    val c = remember { views[place.card]?.detail?.closed?.find { it.bill.cutoff == place.cutoff } }
    if (card == null || c == null) {
        Header(tr("Valores del extracto"), onBack = navigator::back, close = true)
        return Empty(tr("Ese corte no existe."))
    }
    val real = c.real
    var due by rememberSaveable { mutableStateOf(real?.due ?: c.bill.due) }
    var minimum by rememberSaveable { mutableStateOf(real?.let { toInput(it.minimum) }.orEmpty()) }
    var total by rememberSaveable { mutableStateOf(real?.let { toInput(it.total) }.orEmpty()) }
    var interest by rememberSaveable { mutableStateOf(real?.let { toInput(it.interest) }.orEmpty()) }
    var late by rememberSaveable { mutableStateOf(real?.lateInterest?.takeIf { it != 0L }?.let(::toInput).orEmpty()) }
    // Empty is zero, but what cannot be read is not.
    val costs = listOf(interest, late).map { if (it.isEmpty()) 0L else parseAmount(it) }
    val isReady = parseAmount(minimum) != null && parseAmount(total) != null && costs.none { it == null }
    fun wrong(text: String) = tr("Escribe el monto.").takeIf { parseAmount(text) == null }
    FormPage(
        tr("Extracto del {date}", "date" to shortDate(place.cutoff)), tr("Guardar valores"), navigator::back,
        {
            model.save(if (isReady) StatementInput(due, parseAmount(minimum)!!, parseAmount(total)!!, costs[0]!!, costs[1]!!) else null)
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        AmountEntry(tr("Pago mínimo"), minimum, { minimum = it }, "minimum", large = true, error = saving.said(wrong(minimum)), currency = card.currency)
        AmountEntry(tr("Pago total"), total, { total = it }, "total", help = tr("Con signo menos si es saldo a favor."), signed = true, error = saving.said(wrong(total)), currency = card.currency)
        DateEntry(tr("Fecha límite de pago"), due, { due = it }, "due")
        AmountEntry(tr("Intereses corrientes"), interest, { interest = it }, "interest", error = wrong(interest).takeIf { interest.isNotEmpty() }, currency = card.currency)
        AmountEntry(tr("Intereses de mora"), late, { late = it }, "late", error = wrong(late).takeIf { late.isNotEmpty() }, currency = card.currency)
        if (real != null && !real.imported) Action(tr("Quitar estos valores"), Modifier.testTag("remove-statement"), Look.Danger, !saving.busy && connection.online) {
            model.remove()
        }
    }
}
