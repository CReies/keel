package io.creies.keel.cards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.domain.DueRule
import io.creies.keel.cards.domain.RateForm
import io.creies.keel.cards.domain.SettingsForm
import io.creies.keel.cards.domain.SettingsReading
import io.creies.keel.cards.domain.formOf
import io.creies.keel.cards.domain.rateToAdd
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession

private val NUMBER = KeyboardOptions(keyboardType = KeyboardType.Number)

@Composable
fun ConfigureScreen(place: Place.Configure) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val haptic = LocalHapticFeedback.current
    val views by session.agenda.views.collectAsState()
    val connection by session.connection.state.collectAsState()
    val view = views[place.card] ?: return Loading()
    // The ones that were read when it opened: if they change meanwhile, Keel says so when saving.
    val before = remember { view.settings }
    var form by rememberSaveable(stateSaver = jsonSaver(SettingsForm.serializer())) { mutableStateOf(formOf(before)) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val read = remember(form, before) { SettingsReading(form, before) }
    fun said(e: String?) = e.takeIf { submitted }
    fun save() {
        submitted = true
        if (!read.isReady || saving) return haptic.performHapticFeedback(HapticFeedbackType.Reject)
        saving = true
        session.writer.act(done = { why ->
            saving = false
            error = why
            if (why == null) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                navigator.leave(place)
            }
        }) {
            session.agenda.saw(session.client.cards.configure(place.card, read.input()))
            session.notices.say("Tarjeta guardada")
        }
    }
    FormPage("Configurar tarjeta", "Guardar tarjeta", navigator::back, ::save, saving, error, isIncomplete = submitted && !read.isReady, isOffline = !connection.online) {
        AmountEntry("Cupo en ${view.summary.currency.label.lowercase()}", form.limit, { form = form.copy(limit = it) }, "limit", error = said(read.limitError))
        TextEntry("Últimos 4 dígitos", form.last4, { form = form.copy(last4 = it.filter(Char::isDigit)) }, "last4", error = said(read.last4Error), limit = 4, keyboard = NUMBER)
        TextEntry("Día de corte", form.cutoff, { form = form.copy(cutoff = it.filter(Char::isDigit)) }, "cutoff-day", error = said(read.cutoffError), limit = 2, keyboard = NUMBER)
        Pick(
            "El pago vence", listOf(Option(DueRule.DayOfMonth, "Un día fijo del mes"), Option(DueRule.DaysAfter, "Días después del corte")),
            form.rule, { form = form.copy(rule = it) }, "due-rule",
        )
        TextEntry(
            if (form.rule == DueRule.DayOfMonth) "Día de pago" else "Cuántos días", form.payment, { form = form.copy(payment = it.filter(Char::isDigit)) }, "payment-day",
            error = said(read.paymentError), limit = 2, keyboard = NUMBER,
        )
        AmountEntry("Cuota de manejo mensual", form.fee, { form = form.copy(fee = it) }, "fee", help = "Vacía si no cobra.")
        Rates("Tasa de compras", form.purchase, { form = form.copy(purchase = it) }, "purchase-rate") { said(read.rateError(it)) }
        Rates("Tasa de mora", form.late, { form = form.copy(late = it) }, "late-rate") { said(read.rateError(it)) }
        Muted("Las demás reglas del banco se cambian en la web. Aquí se conservan.")
    }
}

/** Each rate applies from its date on. A purchase keeps the one of its day. */
@Composable
private fun Rates(name: String, list: List<RateForm>, onChange: (List<RateForm>) -> Unit, tag: String, errorOf: @Composable (RateForm) -> String?) {
    fun update(key: String, f: (RateForm) -> RateForm) = onChange(list.map { if (it.key == key) f(it) else it })
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$name, % efectivo anual", fontWeight = Strong)
        list.forEachIndexed { i, r ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                TextEntry(
                    "Tasa ${i + 1}", r.annual, { v -> update(r.key) { it.copy(annual = v) } }, "$tag-$i", Modifier.weight(1f),
                    error = errorOf(r), placeholder = "25,5", limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                DateEntry("Desde", r.from, { v -> update(r.key) { it.copy(from = v) } }, "$tag-from-$i", Modifier.weight(1.3f))
                IconAction(Icons.Close, "Quitar ${name.lowercase()} ${i + 1}") { onChange(list - r) }
            }
        }
        Action(if (list.isEmpty()) "Agregar ${name.lowercase()}" else "Agregar un cambio de tasa") { onChange(list + rateToAdd(list, today())) }
    }
}
