package io.creies.keel.investments.ui.cdt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Chip
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.Payout
import io.creies.keel.investments.domain.find
import io.creies.keel.investments.ui.HolderFields
import io.creies.keel.investments.ui.MissingForm
import io.creies.keel.investments.ui.MoneyAccount
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

@Composable
fun EditCdtScreen(place: Place.EditCdt) {
    val navigator = LocalNavigator.current
    val portfolio by LocalSession.current.investments.portfolio.collectAsState()
    val renewing = place.isRenewal
    val title = if (place.before == null) tr("Agregar CDT") else if (renewing) tr("Renovar CDT") else tr("Editar CDT")
    val c = place.before?.let { portfolio?.find(it)?.second ?: return MissingForm(title, portfolio != null) }
    val model = screenModel { draft -> EditCdtViewModel(place, investments.portfolio, accounts, tools, draft, investments::save) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { if (place.before == place.id) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.CdtPage(place.id)) }
    var showsMore by rememberSaveable { mutableStateOf(false) }
    val form = state.form
    val read = state.read.read
    val holder = state.read.holder
    val currency = place.before?.let { portfolio?.find(it)?.first?.currency } ?: holder.currency
    FormPage(
        title, if (renewing) tr("Renovar") else tr("Guardar CDT"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        if (renewing) AmountEntry(
            tr("Recibiste, con el capital"), form.received, { v -> model.edit { copy(received = v) } }, "received", large = true,
            help = tr("Lo que dice el banco, ya descontada la retención."), error = state.said(read.receivedError),
            currency = currency,
        )
        TextEntry(tr("Nombre"), form.name, { v -> model.edit { copy(name = v) } }, "name", error = state.said(read.nameError), placeholder = tr("CDT 180 días"), limit = 80, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        if (c == null) HolderFields(holder, { v -> model.edit { copy(holder = v) } }, state.said(holder.error))
        AmountEntry(if (renewing) tr("Capital del nuevo") else tr("Capital"), form.principal, { v -> model.edit { copy(principal = v) } }, "amount", error = state.said(read.capitalError), currency = currency)
        TextEntry(tr("Tasa E.A. (%)"), form.annual, { v -> model.edit { copy(annual = v) } }, "rate", error = state.said(read.annualError), placeholder = localDecimals("9.5"), limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        DateEntry(if (renewing) tr("Renovado el") else tr("Abierto el"), form.opened, { v -> model.edit { copy(opened = v) } }, "opened", last = today())
        DateEntry(tr("Vence el"), form.maturity, { v -> model.edit { copy(maturity = v) } }, "maturity", help = if (read.days > 0) pluralize(read.days, "día") else null, error = state.said(read.maturityError))
        if (form.maturity == null) Chips { listOf(90, 180, 360).forEach { n -> Chip(tr("{day_count} días", "day_count" to n), on = false, Modifier.testTag("days-$n")) { model.edit { copy(maturity = addDays(opened, n.toLong())) } } } }
        Pick(tr("Paga los intereses"), Payout.entries.map { Option(it, it.label) }, form.payout, { v -> model.edit { copy(payout = v) } }, "payout")
        if (c == null) MoneyAccount(tr("El dinero salió de"), tr("Ya está en la cuenta de inversión"), holder.currency, state.read.source?.id) { v -> model.edit { copy(hasSource = true, source = v) } }
        // Something wrong in there has to be seen.
        val isOpen = showsMore || (state.attempt.submitted && read.withholdingError != null)
        Action(if (isOpen) tr("Menos detalles") else tr("Más detalles"), look = Look.Quiet) { showsMore = !isOpen }
        if (isOpen) {
            Pick(tr("Año de"), listOf("365", "360").map { Option(it, tr("{day_count} días", "day_count" to it)) }, form.dayCount, { v -> model.edit { copy(dayCount = v) } }, "day-count", help = tr("Lo dice el certificado."))
            TextEntry(tr("Retención (%)"), form.withholding, { v -> model.edit { copy(withholding = v) } }, "withholding", error = state.said(read.withholdingError), limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
