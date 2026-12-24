package io.creies.keel.schedules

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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.Keel
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.Place
import io.creies.keel.api.ApiError
import io.creies.keel.api.Candidate
import io.creies.keel.api.FrequencyUnit
import io.creies.keel.api.SIMILAR
import io.creies.keel.api.Schedule
import io.creies.keel.api.TransactionKind
import io.creies.keel.jsonSaver
import io.creies.keel.shared.Action
import io.creies.keel.shared.AmountEntry
import io.creies.keel.shared.Check
import io.creies.keel.shared.DateEntry
import io.creies.keel.shared.Empty
import io.creies.keel.shared.FormPage
import io.creies.keel.shared.Header
import io.creies.keel.shared.Loading
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Option
import io.creies.keel.shared.Pick
import io.creies.keel.shared.Segment
import io.creies.keel.shared.Strong
import io.creies.keel.shared.TextEntry
import io.creies.keel.shared.parseAmount
import io.creies.keel.shared.said
import io.creies.keel.shared.shortDate
import io.creies.keel.shared.toInput
import io.creies.keel.shared.today
import io.creies.keel.transactions.categoryOptions
import kotlin.math.abs

/** What every form here does when saving: once at a time, telling why not, and leaving if it went well. */
private class Saving(private val keel: Keel, private val feel: (HapticFeedbackType) -> Unit) {
    var submitted by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun save(isReady: Boolean, then: () -> Unit, f: suspend () -> Unit) {
        submitted = true
        if (busy) return
        if (!isReady) return feel(HapticFeedbackType.Reject)
        busy = true
        error = null
        keel.act(done = { why ->
            busy = false
            error = why
            if (why == null) {
                feel(HapticFeedbackType.Confirm)
                then()
            }
        }, f)
    }

    fun said(e: String?) = e.takeIf { submitted }
}

@Composable
private fun rememberSaving(): Saving {
    val keel = LocalKeel.current
    val haptic = LocalHapticFeedback.current
    return remember { Saving(keel, haptic::performHapticFeedback) }
}

/** The one a form is about, or what to show meanwhile. */
@Composable
private fun scheduleOf(id: String, title: String): Schedule? {
    val navigator = LocalNavigator.current
    val list by LocalKeel.current.agenda.schedules.collectAsState()
    val s = list?.schedules?.find { it.id == id }
    if (s == null) Column {
        Header(title, onBack = navigator::back, close = true)
        if (list == null) Loading() else Empty("Ese programado no existe.")
    }
    return s
}

/** Records one date, with the amount and the day it really had. It also works without a connection. */
@Composable
fun ConfirmScreen(place: Place.Confirm) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val s = scheduleOf(place.schedule, "Registrar") ?: return
    val accounts by keel.accounts.collectAsState(null)
    val connection by keel.connection.collectAsState()
    val details by keel.agenda.details.collectAsState()
    val saving = rememberSaving()
    // One already confirmed here, to be corrected before it leaves.
    val waiting = remember { keel.outbox.list.value.find { q -> q.occurrence?.let { it.schedule == s.id && it.due == place.due } == true && !q.discarded } }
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
        "Registrar ${s.name}", if (candidate != null) "Registrar otro" else "Registrar", navigator::back,
        {
            saving.save(value != null, leave) {
                try {
                    confirm(keel, s, place.due, date, value!!, difference != 0L && update, listOfNotNull(candidate?.transactionId) + waiting?.occurrence?.others.orEmpty())
                } catch (e: ApiError) {
                    if (e.code == SIMILAR) keel.agenda.refreshDetail(s.id)
                    throw e
                }
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && value == null,
    ) {
        Muted("Del ${shortDate(place.due)}")
        if (candidate != null) Similar(candidate, s, enabled = !saving.busy && connection.online) {
            saving.save(isReady = true, leave) {
                answer(keel, s, place.due, linkTo(s, place.due, candidate))
                // If it was waiting here, it is that one.
                keel.outbox.list.value.find { it.id == waiting?.id }?.let { keel.outbox.keepTheirs(it) }
            }
        }
        AmountEntry(
            "Monto en ${s.currency.label.lowercase()}", amount, { amount = it }, "amount", large = true, error = saving.said("Escribe el monto.".takeIf { value == null }),
            help = if (difference != 0L) "Son ${said(abs(difference), s.currency)} ${if (difference > 0) "más" else "menos"} que lo previsto." else null,
        )
        if (difference != 0L) Check("Usar este monto de ahora en adelante", update, Modifier.testTag("update-price")) { update = it }
        DateEntry("Fecha", date, { date = it }, "date", help = closed?.let { "${it.name}: cuadrada hasta el ${shortDate(it.closedUntil!!)}. Guardar aquí puede cambiar ese saldo." })
        if (!connection.online) Muted("Sin conexión, queda en este celular y se envía una sola vez cuando vuelva.")
    }
}

@Composable
private fun ColumnScope.Similar(c: Candidate, s: Schedule, enabled: Boolean, onLink: () -> Unit) {
    Text("Ya hay un movimiento parecido", fontWeight = Strong)
    Muted("${c.description.ifEmpty { "Sin descripción" }}, ${said(c.amount, s.currency)}, del ${shortDate(c.date)}.")
    Action("Es ese mismo", Modifier.testTag("same"), enabled = enabled, onClick = onLink)
}

@Composable
fun NewPriceScreen(place: Place.NewPrice) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val s = scheduleOf(place.schedule, "Cambiar el monto") ?: return
    val connection by keel.connection.collectAsState()
    val saving = rememberSaving()
    var amount by rememberSaveable { mutableStateOf(toInput(s.amount)) }
    var from by rememberSaveable { mutableStateOf(s.pending.firstOrNull()?.date ?: s.next?.date ?: today()) }
    val value = parseAmount(amount)?.takeIf { it > 0 }
    FormPage(
        "Cambiar el monto", "Cambiar monto", navigator::back,
        {
            saving.save(value != null, { navigator.leave(place) }) {
                keel.agenda.saw(keel.client.changePrice(s, value!!, from))
                keel.notify("Monto cambiado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && value == null, isOffline = !connection.online,
    ) {
        AmountEntry("Nuevo monto en ${s.currency.label.lowercase()}", amount, { amount = it }, "amount", large = true, error = saving.said("Escribe el monto.".takeIf { value == null }))
        DateEntry("Desde", from, { from = it }, "from", help = "Lo que ya está registrado no cambia.")
    }
}

private val KINDS = listOf(TransactionKind.Expense to "Pago", TransactionKind.Income to "Ingreso", TransactionKind.Transfer to "Transferencia")

@Composable
fun EditScheduleScreen(place: Place.EditSchedule) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val s = if (place.isNew) null else scheduleOf(place.id, "Editar programado") ?: return
    val accounts by keel.accounts.collectAsState(null)
    val categories by keel.categories.collectAsState()
    val suggestions by keel.suggestions.collectAsState()
    val connection by keel.connection.collectAsState()
    val saving = rememberSaving()
    var form by rememberSaveable(stateSaver = jsonSaver(ScheduleForm.serializer())) { mutableStateOf(formOf(s, today())) }
    val all = accounts
    val read = remember(form, s, all, categories, suggestions) { ScheduleReading(form, s, all.orEmpty(), categories.orEmpty(), suggestions) }
    FormPage(
        if (s == null) "Programar" else "Editar programado", if (s == null) "Programar" else "Guardar cambios", navigator::back,
        {
            // Created, what follows is seeing it.
            saving.save(read.isReady, { if (s != null) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.SchedulePage(place.id)) }) {
                val data = read.data()
                keel.agenda.saw(if (s == null) keel.client.schedule(place.id, data, read.amount!!) else keel.client.reschedule(s.id, data, s.version))
                keel.notify(if (s == null) "${data.name} programado" else "Programado guardado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !read.isReady, isOffline = !connection.online,
    ) {
        if (all != null && read.account == null) Muted("Para programar un pago necesitas una cuenta. Por ahora se agregan en la web de Keel.")
        else ScheduleFields(form, { form = it(form) }, s, read, saving::said)
    }
}

/** Each change starts from what there is then: two fields filled at once do not undo each other. */
@Composable
private fun ColumnScope.ScheduleFields(form: ScheduleForm, onChange: ((ScheduleForm) -> ScheduleForm) -> Unit, s: Schedule?, read: ScheduleReading, said: (String?) -> String?) {
    val dates = form.dates
    fun change(f: (DatesForm) -> DatesForm) = onChange { it.copy(dates = f(it.dates)) }
    if (s == null) Segment(KINDS, form.kind, { v -> onChange { it.copy(kind = v, category = null) } })
    TextEntry(
        "Nombre", form.name, { v -> onChange { it.copy(name = v) } }, "name", help = "Como aparece en el banco, para reconocerlo.", error = said(read.nameError),
        limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences),
    )
    if (s == null) AmountEntry("Monto en ${read.currency.label.lowercase()}", form.amount, { v -> onChange { it.copy(amount = v) } }, "amount", large = true, error = said(read.amountError))
    Pick(if (read.isTransfer) "Desde" else "Cuenta", read.accounts.map { Option<String?>(it.id, it.name) }, read.account?.id, { v -> onChange { it.copy(account = v) } }, "account")
    if (read.isTransfer) {
        Pick("Hacia", read.targets.map { Option<String?>(it.id, it.name) }, read.target?.id, { v -> onChange { it.copy(target = v) } }, "target", error = read.targetError, enabled = read.target != null)
    } else {
        Pick("Categoría", listOf(Option<String?>(null, "Sin categoría")) + categoryOptions(read.categories), form.category, { v -> onChange { it.copy(category = v) } }, "category")
    }
    Pick("Se repite", FrequencyUnit.entries.map { Option(it, it.label) }, dates.unit, { v -> change { it.copy(unit = v, every = if (v == FrequencyUnit.Day) "30" else "1") } }, "unit")
    read.everyLabel?.let {
        TextEntry(
            it, dates.every, { v -> change { it.copy(every = v.filter(Char::isDigit)) } }, "every",
            error = said(read.everyError), limit = 3, keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }
    val next = when (form.kind) {
        TransactionKind.Income -> "Próximo ingreso"
        TransactionKind.Transfer -> "Próxima transferencia"
        else -> "Próximo pago"
    }
    DateEntry(next, dates.start, { v -> change { it.copy(start = v) } }, "start")
    read.question?.let { Check(it, dates.monthEnd) { on -> change { d -> d.copy(monthEnd = on) } } }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Muted("Cuando llegue la fecha")
        Segment(listOf(false to "Preguntarme", true to "Registrarlo solo"), form.automatic, { v -> onChange { it.copy(automatic = v) } })
    }
    if (form.kind == TransactionKind.Expense) Check("Es una suscripción", form.subscription, Modifier.testTag("subscription")) { v -> onChange { it.copy(subscription = v) } }
    if (read.paysGmf) Check("Sumar el 4x1000", read.gmf) { v -> onChange { it.copy(gmf = v) } }
    if (dates.unit != FrequencyUnit.Once) {
        DateEntry("Último día", dates.until, { v -> change { it.copy(until = v) } }, "until", help = said(read.untilError) ?: "Déjalo sin elegir si no termina.", onClear = { change { it.copy(until = null) } })
    }
}
