@file:OptIn(ExperimentalLayoutApi::class)

package io.creies.keel.transactions.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.categories.ui.categoryOptions
import io.creies.keel.categories.ui.marksOf
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Chip
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.format.format
import io.creies.keel.core.format.fromMain
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.listed
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.roundIn
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.taxName
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.toMain
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.ExchangeRate
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.CardNature
import io.creies.keel.transactions.domain.CardUse
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.Reading
import io.creies.keel.transactions.domain.SplitForm
import io.creies.keel.transactions.domain.Suggestions
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.domain.installmentsOf
import io.creies.keel.transactions.domain.isDeferrable
import io.creies.keel.transactions.domain.natureOf
import kotlin.math.abs

@Composable
internal fun ColumnScope.Fields(form: Form, onChange: (Form) -> Unit, read: Reading, suggestions: Suggestions?, rates: List<ExchangeRate>, submitted: Boolean, amount: FocusRequester, attachments: @Composable () -> Unit) {
    val kind = form.kind
    fun said(error: String?) = error.takeIf { submitted }
    if (!kind.isSigned) {
        Segment(listOf(TransactionKind.Expense, TransactionKind.Income, TransactionKind.Transfer).map { it to it.label }, kind, { onChange(form.ofKind(it)) })
    }
    AmountEntry(
        if (read.changesCurrency) tr("Sale en {currency}", "currency" to read.currency.inWords) else tr("Monto en {currency}", "currency" to read.currency.inWords), form.amount, { onChange(form.copy(amount = it)) }, "amount",
        field = Modifier.focusRequester(amount), error = said(read.amountError), signed = kind.isSigned, large = true,
        currency = read.currency,
    )
    if (read.isSplit) Splits(form.splits, { onChange(form.copy(splits = it)) }, read, said(read.splitsError))
    if (kind.hasCategory && !read.isSplit) {
        val marks = remember(read.categories) { marksOf(read.categories) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            read.quick.forEach { c -> Chip(c.name, form.category == c.id, soft = marks[c.id]?.soft) { onChange(form.copy(category = c.id.takeIf { it != form.category })) } }
        }
        Pick(tr("Categoría"), listOf(Option<String?>(null, tr("Sin categoría"))) + categoryOptions(read.categories), form.category, { onChange(form.copy(category = it)) }, "category")
    }
    val names = read.accounts.map { Option<String?>(it.id, it.name) }
    Pick(if (read.isTransfer) tr("Desde") else tr("Cuenta"), names, read.account?.id, { onChange(form.copy(account = it)) }, "account", enabled = kind != TransactionKind.Opening)
    if (read.isTransfer) {
        Pick(tr("Hacia"), read.targets.map { Option<String?>(it.id, it.name) }, read.target?.id, { onChange(form.copy(target = it)) }, "target", error = read.targetError, enabled = read.target != null)
    }
    if (read.changesCurrency) Arrival(form, onChange, read, rates, said(read.toAmountError))
    val use = read.cardUse
    if (use != null && isDeferrable(use, form.card)) Installments(form, onChange, use, said(read.installmentsError))
    val closed = read.closed.takeIf { it.isNotEmpty() }?.let { list ->
        tr("{names}: cuadrada hasta el {date}. Guardar aquí puede cambiar ese saldo.", "names" to list.map { it.name }.listed(), "date" to shortDate(list.first().closedUntil!!))
    }
    DateEntry(tr("Fecha"), form.date, { onChange(form.copy(date = it)) }, "date", help = closed)
    if (read.paysGmf) Check(tr("Sumar el {taxName}", "taxName" to taxName()), read.gmf) { onChange(form.copy(gmf = it)) }
    Description(form, onChange, suggestions)
    attachments()
    More(form, onChange, read, submitted)
}

/** Offers what was written before, as it is typed. */
@Composable
private fun Description(form: Form, onChange: (Form) -> Unit, suggestions: Suggestions?) {
    TextEntry(tr("Descripción"), form.description, { onChange(form.describedAs(it, suggestions)) }, "description", keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
    val typed = form.description.trim()
    val similar = remember(typed, form.kind, suggestions) {
        if (typed.isEmpty()) emptyList()
        else suggestions?.descriptions.orEmpty().filter { it.kind == form.kind && it.description.contains(typed, ignoreCase = true) && it.description != form.description }.take(4)
    }
    if (similar.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            similar.forEach { d -> Chip(d.description, false) { onChange(form.describedAs(d.description, suggestions)) } }
        }
    }
}

/** With the main currency on one side, the official rate suggests the other. What really arrived is typed. */
@Composable
private fun Arrival(form: Form, onChange: (Form) -> Unit, read: Reading, rates: List<ExchangeRate>, error: String?) {
    val target = read.target ?: return
    AmountEntry(tr("Llega en {currency}", "currency" to target.currency.inWords), form.toAmount, { onChange(form.copy(toAmount = it)) }, "to-amount", error = error, currency = target.currency)
    val mainLeaves = read.currency == mainCurrency()
    if (!mainLeaves && target.currency != mainCurrency()) return
    val official = rates.find { it.currency == if (mainLeaves) target.currency else read.currency } ?: return
    val value = read.value ?: return
    val suggested = if (mainLeaves) fromMain(value, official.rate) else toMain(value, official.rate)
    if (suggested > 0 && suggested != read.toValue) {
        Action(tr("Usar la tasa del {date}: {amount}", "date" to shortDate(official.date), "amount" to format(suggested, target.currency))) { onChange(form.copy(toAmount = toInput(roundIn(suggested, target.currency)))) }
    }
}

@Composable
private fun Installments(form: Form, onChange: (Form) -> Unit, use: CardUse, error: String?) {
    val d = form.card
    TextEntry(
        tr("Cuotas"), d.installments, { onChange(form.copy(card = d.copy(installments = it.filter(Char::isDigit)))) }, "installments",
        error = error, limit = 3, keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    if ((installmentsOf(d.installments) ?: 1) > 1 || natureOf(use, d) == CardNature.Advance) {
        Check(tr("Con interés"), d.withInterest) { onChange(form.copy(card = d.copy(withInterest = it))) }
    }
}

@Composable
private fun More(form: Form, onChange: (Form) -> Unit, read: Reading, submitted: Boolean) {
    val used = form.note.isNotEmpty() || form.tags.isNotEmpty() || form.toDate != null || form.refund || form.card.target != null || form.card.rate.isNotEmpty()
    var open by rememberSaveable { mutableStateOf(used) }
    if (!open) return Action(tr("Más detalles"), look = Look.Quiet) { open = true }
    val kind = form.kind
    if (kind.hasCategory && !read.isSplit) {
        Action(tr("Dividir entre categorías")) {
            onChange(form.copy(category = null, splits = listOf(SplitForm(newId(), form.category, form.amount), SplitForm(newId(), null, ""))))
        }
    }
    if (kind == TransactionKind.Expense || form.refund) Check(tr("Es una devolución"), form.refund) { onChange(form.copy(refund = it)) }
    read.cardUse?.let { CardExtras(form, onChange, read, it, submitted) }
    if (read.isTransfer) {
        DateEntry(tr("Llega otro día"), form.toDate, { onChange(form.copy(toDate = it)) }, "to-date", help = tr("Déjalo sin elegir si llega el mismo día.")) { onChange(form.copy(toDate = null)) }
    }
    TextEntry(tr("Nota"), form.note, { onChange(form.copy(note = it)) }, "note", lines = 2, limit = 2000, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
    TextEntry(tr("Etiquetas"), form.tags, { onChange(form.copy(tags = it)) }, "tags", help = tr("Sepáralas con comas."), limit = 800)
}

@Composable
private fun CardExtras(form: Form, onChange: (Form) -> Unit, read: Reading, use: CardUse, submitted: Boolean) {
    val session = LocalSession.current
    val d = form.card
    if (use == CardUse.Payment || use == CardUse.Refund) {
        val card = read.card?.id ?: return
        val views by session.agenda.views.collectAsState()
        val purchases = views[card]?.detail?.purchases.orEmpty()
        if (purchases.isEmpty() && d.target == null) return
        val none = if (use == CardUse.Refund) tr("Sin elegir") else tr("Lo que decida el banco")
        val chosen = if (d.target != null && purchases.none { it.transactionId == d.target }) listOf(Option<String?>(d.target, tr("La compra ya elegida"))) else emptyList()
        Pick(
            if (use == CardUse.Refund) tr("Compra que devuelves") else tr("Lo que sobre del mínimo abona a"),
            listOf(Option<String?>(null, none)) + chosen + purchases.map { Option(it.transactionId, "${it.description.ifEmpty { tr("Compra") }}, ${shortDate(it.date)}") },
            d.target, { onChange(form.copy(card = d.copy(target = it))) }, "purchase",
        )
        return
    }
    if (use == CardUse.Expense) {
        val natures = listOf(CardNature.Purchase, CardNature.Advance, CardNature.Fee, CardNature.Interest, CardNature.LateInterest)
        Pick(tr("En la tarjeta es"), natures.map { Option(it, it.label) }, natureOf(use, d), { onChange(form.copy(card = d.copy(nature = it))) }, "nature")
    }
    if (isDeferrable(use, d)) {
        TextEntry(
            tr("Tasa de esta compra, % EA"), d.rate, { onChange(form.copy(card = d.copy(rate = it))) }, "rate", help = tr("Vacía usa la de la tarjeta en esa fecha."),
            error = read.rateError.takeIf { submitted }, limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }
}

@Composable
private fun Splits(splits: List<SplitForm>, onChange: (List<SplitForm>) -> Unit, read: Reading, error: String?) {
    fun update(key: String, f: (SplitForm) -> SplitForm) = onChange(splits.map { if (it.key == key) f(it) else it })
    val options = listOf(Option<String?>(null, tr("Sin categoría"))) + categoryOptions(read.categories)
    splits.forEachIndexed { i, s ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
            Pick(tr("Parte {value}", "value" to i + 1), options, s.category, { c -> update(s.key) { it.copy(category = c) } }, "split-category-$i", Modifier.weight(1.2f))
            AmountEntry(tr("Monto"), s.amount, { a -> update(s.key) { it.copy(amount = a) } }, "split-amount-$i", Modifier.weight(1f), signed = true, currency = read.currency)
        }
        // With a single part there is no split anymore.
        Action(tr("Quitar la parte {value}", "value" to i + 1), look = Look.Quiet) { onChange(if (splits.size > 2) splits.filter { it.key != s.key } else emptyList()) }
    }
    if (error != null) Problem(error)
    else if (read.remaining != 0L) Muted(format(abs(read.remaining), read.currency).let { if (read.remaining > 0) tr("Faltan {amount} por repartir.", "amount" to it) else tr("Sobran {amount} por repartir.", "amount" to it) })
    else Muted(tr("Las partes suman el total."))
    Action(tr("Agregar parte")) { onChange(splits + SplitForm(newId(), null, if (read.remaining > 0) toInput(read.remaining) else "")) }
}
