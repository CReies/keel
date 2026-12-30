package io.creies.keel.schedules.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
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
import io.creies.keel.categories.ui.categoryOptions
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.taxName
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.SIMILAR
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.schedules.data.answer
import io.creies.keel.schedules.data.confirm
import io.creies.keel.schedules.data.linkTo
import io.creies.keel.schedules.domain.Candidate
import io.creies.keel.schedules.domain.DatesForm
import io.creies.keel.schedules.domain.FrequencyUnit
import io.creies.keel.schedules.domain.Schedule
import io.creies.keel.schedules.domain.ScheduleForm
import io.creies.keel.schedules.domain.ScheduleReading
import io.creies.keel.schedules.domain.everyLabel
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.form.rememberSaving
import io.creies.keel.session.screen.screenModel
import io.creies.keel.transactions.domain.TransactionKind
import kotlin.math.abs

/** The one a form is about, or what to show meanwhile. */
@Composable
private fun scheduleOf(id: String, title: String): Schedule? {
    val navigator = LocalNavigator.current
    val list by LocalSession.current.agenda.schedules.collectAsState()
    val s = list?.schedules?.find { it.id == id }
    if (s == null) Column {
        Header(title, onBack = navigator::back, close = true)
        if (list == null) Loading() else Empty(tr("Ese programado no existe."))
    }
    return s
}

/** Records one date, with the amount and the day it really had. It also works without a connection. */
@Composable
fun ConfirmScreen(place: Place.Confirm) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val s = scheduleOf(place.schedule, tr("Registrar")) ?: return
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val details by session.agenda.details.collectAsState()
    val saving = rememberSaving()
    // One already confirmed here, to be corrected before it leaves.
    val waiting = remember { session.outbox.list.value.find { q -> q.occurrence?.let { it.schedule == s.id && it.due == place.due } == true && !q.discarded } }
    val expected = remember { s.pending.find { it.date == place.due }?.amount ?: s.next?.takeIf { it.date == place.due }?.amount ?: s.amount }
    var amount by rememberSaveable { mutableStateOf(toInput(waiting?.input?.amount ?: expected)) }
    var date by rememberSaveable { mutableStateOf(waiting?.input?.date ?: minOf(place.due, today())) }
    // In a subscription another amount is a new price. In a bill, just that month's.
    var update by rememberSaveable { mutableStateOf(waiting?.occurrence?.updatePrice?.takeIf { it } ?: s.subscription) }
    // One that appeared while it was open is in the detail, which is asked again when Keel says so.
    val candidate = (s.pending + details[s.id]?.schedule?.pending.orEmpty()).firstNotNullOfOrNull { o -> o.candidate.takeIf { o.date == place.due } }
    val value = parseAmount(amount)?.takeIf { it > 0 }
    val difference = (value ?: expected) - expected
    val closed = accounts?.find { (it.id == s.accountId || it.id == s.toAccountId) && it.closedUntil != null && date <= it.closedUntil }
    val leave = { navigator.leave(place) }
    FormPage(
        tr("Registrar {name}", "name" to s.name), if (candidate != null) tr("Registrar otro") else tr("Registrar"), navigator::back,
        {
            saving.save(value != null, leave) {
                try {
                    confirm(session, s, place.due, date, value!!, difference != 0L && update, listOfNotNull(candidate?.transactionId) + waiting?.occurrence?.others.orEmpty())
                } catch (e: ApiError) {
                    if (e.code == SIMILAR) session.agenda.refreshDetail(s.id)
                    throw e
                }
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && value == null,
    ) {
        Muted(tr("Del {date}", "date" to shortDate(place.due)))
        if (candidate != null) Similar(candidate, s, enabled = !saving.busy && connection.online) {
            saving.save(isReady = true, leave) {
                answer(session, s, place.due, linkTo(s, place.due, candidate))
                // If it was waiting here, it is that one.
                session.outbox.list.value.find { it.id == waiting?.id }?.let { session.outbox.keepTheirs(it) }
            }
        }
        AmountEntry(
            tr("Monto en {currency}", "currency" to s.currency.inWords), amount, { amount = it }, "amount", large = true, error = saving.said(tr("Escribe el monto.").takeIf { value == null }),
            help = said(abs(difference), s.currency).let { if (difference == 0L) null else if (difference > 0) tr("Son {amount} más que lo previsto.", "amount" to it) else tr("Son {amount} menos que lo previsto.", "amount" to it) },
            currency = s.currency,
        )
        if (difference != 0L) Check(tr("Usar este monto de ahora en adelante"), update, Modifier.testTag("update-price")) { update = it }
        DateEntry(tr("Fecha"), date, { date = it }, "date", help = closed?.let { tr("{names}: cuadrada hasta el {date}. Guardar aquí puede cambiar ese saldo.", "names" to it.name, "date" to shortDate(it.closedUntil!!)) })
        if (!connection.online) Muted(tr("Sin conexión, queda en este celular y se envía una sola vez cuando vuelva."))
    }
}

@Composable
private fun ColumnScope.Similar(c: Candidate, s: Schedule, enabled: Boolean, onLink: () -> Unit) {
    Text(tr("Ya hay un movimiento parecido"), fontWeight = Strong)
    Muted(tr("{name}, {amount}, del {date}.", "name" to c.description.ifEmpty { tr("Sin descripción") }, "amount" to said(c.amount, s.currency), "date" to shortDate(c.date)))
    Action(tr("Es ese mismo"), Modifier.testTag("same"), enabled = enabled, onClick = onLink)
}

@Composable
fun NewPriceScreen(place: Place.NewPrice) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val s = scheduleOf(place.schedule, tr("Cambiar el monto")) ?: return
    val connection by session.connection.state.collectAsState()
    val model = screenModel { PriceViewModel(tools, agenda::changePrice) }
    val saving by model.submit.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    var amount by rememberSaveable { mutableStateOf(toInput(s.amount)) }
    var from by rememberSaveable { mutableStateOf(s.pending.firstOrNull()?.date ?: s.next?.date ?: today()) }
    val value = parseAmount(amount)?.takeIf { it > 0 }
    FormPage(
        tr("Cambiar el monto"), tr("Cambiar monto"), navigator::back,
        { model.save(s, value, from) },
        saving.busy, saving.error, isIncomplete = saving.submitted && value == null, isOffline = !connection.online,
    ) {
        AmountEntry(tr("Nuevo monto en {currency}", "currency" to s.currency.inWords), amount, { amount = it }, "amount", large = true, error = saving.said(tr("Escribe el monto.").takeIf { value == null }), currency = s.currency)
        DateEntry(tr("Desde"), from, { from = it }, "from", help = tr("Lo que ya está registrado no cambia."))
    }
}

private val KINDS = listOf(TransactionKind.Expense to tr("Pago"), TransactionKind.Income to tr("Ingreso"), TransactionKind.Transfer to tr("Transferencia"))

@Composable
fun EditScheduleScreen(place: Place.EditSchedule) {
    val navigator = LocalNavigator.current
    if (!place.isNew) scheduleOf(place.id, tr("Editar programado")) ?: return
    val model = screenModel { draft -> EditScheduleViewModel(place, agenda.schedules, accounts, categories.all, suggestions, tools, draft, agenda::save) }
    val state by model.state.collectAsState()
    val s = state.read.schedule
    val read = state.read.details
    val saving = state.attempt
    WhenSaved(model.submit) {
        // Created, what follows is seeing it.
        if (s != null) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.SchedulePage(place.id))
    }
    FormPage(
        if (s == null) tr("Programar") else tr("Editar programado"), if (s == null) tr("Programar") else tr("Guardar cambios"), navigator::back,
        model::save,
        saving.busy, saving.error, isIncomplete = saving.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        if (state.read.loaded && read.account == null) Muted(tr("Para programar un pago necesitas una cuenta. Se agrega desde Cuentas."))
        else ScheduleFields(state.form, { change -> model.edit { change(this) } }, s, read, saving::said)
    }
}

/** Each change starts from what there is then: two fields filled at once do not undo each other. */
@Composable
private fun ColumnScope.ScheduleFields(form: ScheduleForm, onChange: ((ScheduleForm) -> ScheduleForm) -> Unit, s: Schedule?, read: ScheduleReading, said: (String?) -> String?) {
    val dates = form.dates
    fun change(f: (DatesForm) -> DatesForm) = onChange { it.copy(dates = f(it.dates)) }
    if (s == null) Segment(KINDS, form.kind, { v -> onChange { it.copy(kind = v, category = null) } })
    TextEntry(
        tr("Nombre"), form.name, { v -> onChange { it.copy(name = v) } }, "name", help = tr("Como aparece en el banco, para reconocerlo."), error = said(read.nameError),
        limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    if (s == null) AmountEntry(tr("Monto en {currency}", "currency" to read.currency.inWords), form.amount, { v -> onChange { it.copy(amount = v) } }, "amount", large = true, error = said(read.amountError), currency = read.currency)
    Pick(if (read.isTransfer) tr("Desde") else tr("Cuenta"), read.accounts.map { Option<String?>(it.id, it.name) }, read.account?.id, { v -> onChange { it.copy(account = v) } }, "account")
    if (read.isTransfer) {
        Pick(tr("Hacia"), read.targets.map { Option<String?>(it.id, it.name) }, read.target?.id, { v -> onChange { it.copy(target = v) } }, "target", error = read.targetError, enabled = read.target != null)
    } else {
        Pick(tr("Categoría"), listOf(Option<String?>(null, tr("Sin categoría"))) + categoryOptions(read.categories), form.category, { v -> onChange { it.copy(category = v) } }, "category")
    }
    Pick(tr("Se repite"), FrequencyUnit.entries.map { Option(it, it.label) }, dates.unit, { v -> change { it.copy(unit = v, every = if (v == FrequencyUnit.Day) "30" else "1") } }, "unit")
    read.everyLabel?.let {
        TextEntry(
            it, dates.every, { v -> change { it.copy(every = v.filter(Char::isDigit)) } }, "every",
            error = said(read.everyError), limit = 3, keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
    val next = when (form.kind) {
        TransactionKind.Income -> tr("Próximo ingreso")
        TransactionKind.Transfer -> tr("Próxima transferencia")
        else -> tr("Próximo pago")
    }
    DateEntry(next, dates.start, { v -> change { it.copy(start = v) } }, "start")
    read.question?.let { Check(it, dates.monthEnd) { on -> change { d -> d.copy(monthEnd = on) } } }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Muted(tr("Cuando llegue la fecha"))
        Segment(listOf(false to tr("Preguntarme"), true to tr("Registrarlo solo")), form.automatic, { v -> onChange { it.copy(automatic = v) } })
    }
    if (form.kind == TransactionKind.Expense) Check(tr("Es una suscripción"), form.subscription, Modifier.testTag("subscription")) { v -> onChange { it.copy(subscription = v) } }
    if (read.paysGmf) Check(tr("Sumar el {taxName}", "taxName" to taxName()), read.gmf) { v -> onChange { it.copy(gmf = v) } }
    if (dates.unit != FrequencyUnit.Once) {
        DateEntry(tr("Último día"), dates.until, { v -> change { it.copy(until = v) } }, "until", help = said(read.untilError) ?: tr("Déjalo sin elegir si no termina."), onClear = { change { it.copy(until = null) } })
    }
}
