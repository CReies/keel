package io.creies.keel.cards.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.cards.domain.DueRule
import io.creies.keel.cards.domain.RateForm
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
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.inside
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

private val NUMBER = KeyboardOptions(keyboardType = KeyboardType.Number)

@Composable
fun ConfigureScreen(place: Place.Configure) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val views by session.agenda.views.collectAsState()
    val view = views[place.card] ?: return Loading()
    // The ones that were read when it opened: if they change meanwhile, Keel says so when saving.
    val model = screenModel { draft -> ConfigureViewModel(view.settings, tools, draft) { agenda.configure(place.card, it) } }
    val state by model.state.collectAsState()
    val (form, read, attempt) = state
    WhenSaved(model.submit) { navigator.leave(place) }
    FormPage(tr("Configurar tarjeta"), tr("Guardar tarjeta"), navigator::back, model::save, attempt.busy, attempt.error, isIncomplete = attempt.submitted && !read.isReady, isOffline = !state.isOnline) {
        AmountEntry(tr("Cupo en {currency}", "currency" to view.summary.currency.inWords), form.limit, { value -> model.edit { copy(limit = value) } }, "limit", error = state.said(read.limitError), currency = view.summary.currency)
        TextEntry(tr("Últimos 4 dígitos"), form.last4, { value -> model.edit { copy(last4 = value.filter(Char::isDigit)) } }, "last4", error = state.said(read.last4Error), limit = 4, keyboard = NUMBER)
        TextEntry(tr("Día de corte"), form.cutoff, { value -> model.edit { copy(cutoff = value.filter(Char::isDigit)) } }, "cutoff-day", error = state.said(read.cutoffError), limit = 2, keyboard = NUMBER)
        Pick(
            tr("El pago vence"), listOf(Option(DueRule.DayOfMonth, tr("Un día fijo del mes")), Option(DueRule.DaysAfter, tr("Días después del corte"))),
            form.rule, { value -> model.edit { copy(rule = value) } }, "due-rule",
        )
        TextEntry(
            if (form.rule == DueRule.DayOfMonth) tr("Día de pago") else tr("Cuántos días"), form.payment, { value -> model.edit { copy(payment = value.filter(Char::isDigit)) } }, "payment-day",
            error = state.said(read.paymentError), limit = 2, keyboard = NUMBER,
        )
        AmountEntry(tr("Cuota de manejo mensual"), form.fee, { value -> model.edit { copy(fee = value) } }, "fee", help = tr("Vacía si no cobra."), currency = view.summary.currency)
        Rates(tr("Tasa de compras"), form.purchase, { value -> model.edit { copy(purchase = value) } }, "purchase-rate") { state.said(read.rateError(it)) }
        Rates(tr("Tasa de mora"), form.late, { value -> model.edit { copy(late = value) } }, "late-rate") { state.said(read.rateError(it)) }
        Muted(tr("Las demás reglas del banco se cambian en la web. Aquí se conservan."))
    }
}

/** Each rate applies from its date on. A purchase keeps the one of its day. */
@Composable
private fun Rates(name: String, list: List<RateForm>, onChange: (List<RateForm>) -> Unit, tag: String, errorOf: @Composable (RateForm) -> String?) {
    fun update(key: String, f: (RateForm) -> RateForm) = onChange(list.map { if (it.key == key) f(it) else it })
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("{name}, % efectivo anual", "name" to name), fontWeight = Strong)
        list.forEachIndexed { i, r ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                TextEntry(
                    tr("Tasa {value}", "value" to i + 1), r.annual, { v -> update(r.key) { it.copy(annual = v) } }, "$tag-$i", Modifier.weight(1f),
                    error = errorOf(r), placeholder = localDecimals("25.5"), limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                DateEntry(tr("Desde"), r.from, { v -> update(r.key) { it.copy(from = v) } }, "$tag-from-$i", Modifier.weight(1.3f))
                IconAction(Icons.Close, tr("Quitar {name} {place}", "name" to name.inside(), "place" to i + 1)) { onChange(list - r) }
            }
        }
        Action(if (list.isEmpty()) tr("Agregar {name}", "name" to name.inside()) else tr("Agregar un cambio de tasa")) { onChange(list + rateToAdd(list, today())) }
    }
}
