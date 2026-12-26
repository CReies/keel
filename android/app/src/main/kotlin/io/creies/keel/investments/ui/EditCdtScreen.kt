package io.creies.keel.investments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.cashAccounts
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
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.today
import io.creies.keel.investments.domain.CdtForm
import io.creies.keel.investments.domain.CdtReading
import io.creies.keel.investments.domain.Funding
import io.creies.keel.investments.domain.HolderReading
import io.creies.keel.investments.domain.Payout
import io.creies.keel.investments.domain.find
import io.creies.keel.investments.domain.formOf
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

@Composable
fun EditCdtScreen(place: Place.EditCdt) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val portfolio by session.investments.portfolio.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val renewing = place.before != null && place.before != place.id
    val title = if (place.before == null) "Agregar CDT" else if (renewing) "Renovar CDT" else "Editar CDT"
    val c = place.before?.let { portfolio?.find(it)?.second ?: return MissingForm(title, portfolio != null) }
    val transaction = rememberSaveable { newId() }
    var showsMore by rememberSaveable { mutableStateOf(false) }
    var form by rememberSaveable(stateSaver = jsonSaver(CdtForm.serializer())) { mutableStateOf(formOf(c, renewing, place.account, today())) }
    val holder = remember(form.holder, accounts) { HolderReading(form.holder, accounts.orEmpty()) }
    val read = remember(form, holder) { CdtReading(form, isNew = c == null, renewing, holder) }
    // What was imported is already inside; for a new account, the money comes from a bank.
    val sources = cashAccounts(accounts.orEmpty(), holder.currency)
    val source = if (form.hasSource) sources.find { it.id == form.source } else if (holder.chosen != null) null else sources.firstOrNull()
    FormPage(
        title, if (renewing) "Renovar" else "Guardar CDT", navigator::back,
        {
            saving.save(read.isReady, { if (place.before == place.id) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.CdtPage(place.id)) }) {
                val name = form.name.trim()
                session.investments.saw(
                    when {
                        c == null -> session.client.investments.addCdt(place.id, holder.holder(), name, read.terms(), source?.let { Funding(transaction, it.id, it.chargesGmf) })
                        renewing -> session.client.investments.renewCdt(c, place.id, form.opened, read.got!!, name, read.terms())
                        else -> session.client.investments.changeCdt(c, name, read.terms())
                    },
                )
                session.notices.say(if (c == null) "CDT agregado" else if (renewing) "CDT renovado" else "CDT guardado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !read.isReady, isOffline = !connection.online,
    ) {
        if (renewing) AmountEntry(
            "Recibiste, con el capital", form.received, { form = form.copy(received = it) }, "received", large = true,
            help = "Lo que dice el banco, ya descontada la retención.", error = saving.said(read.receivedError),
        )
        TextEntry("Nombre", form.name, { form = form.copy(name = it) }, "name", error = saving.said(read.nameError), placeholder = "CDT 180 días", limit = 80, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        if (c == null) HolderFields(holder, { form = form.copy(holder = it) }, saving.said(holder.error))
        AmountEntry(if (renewing) "Capital del nuevo" else "Capital", form.principal, { form = form.copy(principal = it) }, "amount", error = saving.said(read.capitalError))
        TextEntry("Tasa E.A. (%)", form.annual, { form = form.copy(annual = it) }, "rate", error = saving.said(read.annualError), placeholder = "9,5", limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        DateEntry(if (renewing) "Renovado el" else "Abierto el", form.opened, { form = form.copy(opened = it) }, "opened", last = today())
        DateEntry("Vence el", form.maturity, { form = form.copy(maturity = it) }, "maturity", help = if (read.days > 0) pluralize(read.days, "día") else null, error = saving.said(read.maturityError))
        if (form.maturity == null) Chips { listOf(90, 180, 360).forEach { n -> Chip("$n días", on = false, Modifier.testTag("days-$n")) { form = form.copy(maturity = addDays(form.opened, n.toLong())) } } }
        Pick("Paga los intereses", Payout.entries.map { Option(it, it.label) }, form.payout, { form = form.copy(payout = it) }, "payout")
        if (c == null) MoneyAccount("El dinero salió de", "Ya está en la cuenta de inversión", holder.currency, source?.id) { form = form.copy(hasSource = true, source = it) }
        // Something wrong in there has to be seen.
        val isOpen = showsMore || (saving.submitted && read.withholdingError != null)
        Action(if (isOpen) "Menos detalles" else "Más detalles", look = Look.Quiet) { showsMore = !isOpen }
        if (isOpen) {
            Pick("Año de", listOf("365", "360").map { Option(it, "$it días") }, form.dayCount, { form = form.copy(dayCount = it) }, "day-count", help = "Lo dice el certificado.")
            TextEntry("Retención (%)", form.withholding, { form = form.copy(withholding = it) }, "withholding", error = saving.said(read.withholdingError), limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
