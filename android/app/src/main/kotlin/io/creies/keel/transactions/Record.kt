@file:OptIn(ExperimentalLayoutApi::class)

package io.creies.keel.transactions

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.Keel
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.Place
import io.creies.keel.api.AccountKind
import io.creies.keel.api.CardNature
import io.creies.keel.api.Currency
import io.creies.keel.api.ExchangeRate
import io.creies.keel.api.Suggestions
import io.creies.keel.api.Transaction
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.TransactionKind
import io.creies.keel.bank.NoticeText
import io.creies.keel.jsonSaver
import io.creies.keel.offline.NewFile
import io.creies.keel.shared.Action
import io.creies.keel.shared.AmountEntry
import io.creies.keel.shared.Check
import io.creies.keel.shared.Chip
import io.creies.keel.shared.DateEntry
import io.creies.keel.shared.Edge
import io.creies.keel.shared.Empty
import io.creies.keel.shared.Header
import io.creies.keel.shared.Loading
import io.creies.keel.shared.Look
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Option
import io.creies.keel.shared.Pick
import io.creies.keel.shared.Problem
import io.creies.keel.shared.Rule
import io.creies.keel.shared.Segment
import io.creies.keel.shared.TextEntry
import io.creies.keel.shared.clearOldFiles
import io.creies.keel.shared.format
import io.creies.keel.shared.fromPesos
import io.creies.keel.shared.marksOf
import io.creies.keel.shared.newId
import io.creies.keel.shared.shortDate
import io.creies.keel.shared.toInput
import io.creies.keel.shared.toPesos
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer

private val SAVED = mapOf(
    TransactionKind.Expense to "Gasto guardado",
    TransactionKind.Income to "Ingreso guardado",
    TransactionKind.Transfer to "Transferencia guardada",
    TransactionKind.Adjustment to "Ajuste guardado",
    TransactionKind.Opening to "Saldo inicial guardado",
)

const val HERE = "Guardado en este celular. Se envía cuando haya conexión"

/** Records a new transaction, edits one or, if it comes from the assistant, confirms it. */
@Composable
fun RecordScreen(first: Form, openedAt: Long) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val accounts by keel.accounts.collectAsState(null)
    val categories by keel.categories.collectAsState()
    val suggestions by keel.suggestions.collectAsState()
    var form by rememberSaveable(stateSaver = jsonSaver(Form.serializer())) { mutableStateOf(first) }
    var submitted by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val queued by keel.files.list.collectAsState()
    var added by rememberSaveable(stateSaver = jsonSaver(ListSerializer(NewFile.serializer()))) { mutableStateOf(emptyList()) }
    var removed by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var reading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val amount = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current

    Header(
        if (form.proposal) "Revisar propuesta" else if (form.notice != null) "Revisar aviso" else if (form.isNew) "Registrar" else "Editar ${form.kind.label.lowercase()}",
        onBack = navigator::back, close = true,
    ) {
        if (form.isNew && form.notice == null) Action("Al Banker", look = Look.Quiet) { navigator.tab(Place.Banker()) }
    }
    val all = accounts ?: return Loading()
    val read = remember(form, all, categories, suggestions) { Reading(form, all, categories.orEmpty(), suggestions) }
    if (read.account == null) return Empty("Para registrar un movimiento necesitas una cuenta.", action = "Agregar cuenta", look = Look.Strong) {
        navigator.replace(Place.EditAccount(newId(), isNew = true, AccountKind.Bank, SystemClock.elapsedRealtime()))
    }

    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { clearOldFiles(context) } }
    LaunchedEffect(Unit) {
        // From a notification the amount is already there.
        if (!form.isNew || form.amount.isNotEmpty()) return@LaunchedEffect
        // Once it is on the screen: before that there is nothing to focus.
        withFrameNanos {}
        amount.requestFocus()
        keyboard?.show()
    }

    fun leave() {
        // Only if it is still open: saving may end after going back.
        if ((navigator.here as? Place.Record)?.form?.id == first.id) navigator.back()
    }

    fun save() {
        submitted = true
        if (read.amountError != null) amount.requestFocus()
        if (!read.isReady || saving || reading) return
        val input = read.input()
        if (form.isNew && form.notice == null && form.kind == TransactionKind.Expense) keel.device.setRecordedIn(SystemClock.elapsedRealtime() - openedAt)
        saving = true
        error = null
        keel.act(done = { why ->
            saving = false
            error = why
            if (why == null) {
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                leave()
            }
        }) { send(keel, form, input, added, removed) }
    }

    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 6.dp), Arrangement.spacedBy(16.dp)) {
            if (form.original?.assistant == true) Muted("Lo propuso el Banker y tú lo confirmaste.")
            first.notice?.let { NoticeText(it, isAccountKnown = first.account != null) }
            Fields(form, { form = it }, read, suggestions, submitted, amount) {
                val toSend = queued.filter { it.transaction == form.id }.map { it.view }
                Attachments(
                    filesOf(form.original?.files.orEmpty(), toSend, added.map { it.view }, removed),
                    local = { id -> added.find { it.view.id == id }?.let { File(it.path) } ?: keel.files.contentOf(id).takeIf { toSend.any { f -> f.id == id } } },
                    reading, onReading = { reading = it },
                    onAdd = { added = added + it },
                    onRemove = { id -> if (added.any { it.view.id == id }) added = added.filter { it.view.id != id } else removed = ArrayList(removed + id) },
                )
            }
        }
        Rule()
        Column(Modifier.padding(horizontal = Edge, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
            error?.let { Problem(it, Modifier.testTag("error")) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Action(
                    if (saving) "Guardando…" else "${if (form.proposal) "Confirmar" else "Guardar"} ${form.kind.label.lowercase()}",
                    Modifier.weight(1f).testTag("save"), Look.Strong, !saving && !reading, ::save,
                )
                if (!form.isNew && !form.proposal && form.kind != TransactionKind.Opening) {
                    Action(if (form.isWaiting) "Descartar" else "Eliminar", look = Look.Danger, enabled = !saving) {
                        saving = true
                        keel.act(done = { why ->
                            saving = false
                            if (why == null) leave()
                        }) { remove(keel, form.original!!, form.isWaiting) }
                    }
                }
            }
        }
    }
}

private suspend fun send(keel: Keel, form: Form, input: TransactionInput, added: List<NewFile>, removed: List<String>) {
    val said = SAVED.getValue(input.kind)
    val original = form.original
    var id = input.id
    if (original == null || form.proposal || form.isWaiting) keel.files.hold(id, added)
    when {
        form.proposal -> {
            // A correction of the Banker is saved in the transaction it corrects.
            id = keel.client.confirm(input.id, input).id
            keel.notify(said)
        }
        form.isWaiting -> {
            keel.outbox.rewrite(input)
            keel.notify(HERE)
        }
        original != null -> {
            keel.client.replace(input, original.version)
            keel.notify(said)
        }
        else -> record(keel, input, form.notice)
    }
    keel.changeFiles(id, added, removed)
}

/** A new one, that can be undone. If it comes from a notification of the bank, undoing it leaves it to be reviewed again. */
suspend fun record(keel: Keel, input: TransactionInput, notice: String? = null) {
    val saved = keel.outbox.record(input)
    val next = notice?.let { keel.settle(it, input) }
    keel.notify(listOfNotNull(if (saved != null) SAVED.getValue(input.kind) else HERE, next).joinToString(". ")) {
        if (saved != null) keel.client.delete(saved.id, saved.version) else keel.outbox.takeBack(input)
        if (notice != null) keel.inbox.reopen(notice)
        keel.notify("${input.kind.label} sin guardar")
    }
}

private suspend fun remove(keel: Keel, m: Transaction, waiting: Boolean) {
    if (waiting) {
        keel.outbox.discard(m.id)
        keel.notify("Movimiento descartado")
        return
    }
    keel.client.delete(m.id, m.version)
    keel.notify("Movimiento eliminado") {
        keel.client.restore(m.id)
        keel.notify("Movimiento recuperado")
    }
}

@Composable
private fun ColumnScope.Fields(
    form: Form, onChange: (Form) -> Unit, read: Reading, suggestions: Suggestions?, submitted: Boolean, amount: FocusRequester, attachments: @Composable () -> Unit,
) {
    val kind = form.kind
    fun said(error: String?) = error.takeIf { submitted }
    if (!kind.isSigned) {
        Segment(listOf(TransactionKind.Expense, TransactionKind.Income, TransactionKind.Transfer).map { it to it.label }, kind, { onChange(form.ofKind(it)) })
    }
    AmountEntry(
        "${if (read.changesCurrency) "Sale" else "Monto"} en ${read.currency.label.lowercase()}", form.amount, { onChange(form.copy(amount = it)) }, "amount",
        field = Modifier.focusRequester(amount), error = said(read.amountError), signed = kind.isSigned, large = true,
    )
    if (read.isSplit) Splits(form.splits, { onChange(form.copy(splits = it)) }, read, said(read.splitsError))
    if (kind.hasCategory && !read.isSplit) {
        val marks = remember(read.categories) { marksOf(read.categories) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            read.quick.forEach { c -> Chip(c.name, form.category == c.id, soft = marks[c.id]?.soft) { onChange(form.copy(category = c.id.takeIf { it != form.category })) } }
        }
        Pick("Categoría", listOf(Option<String?>(null, "Sin categoría")) + categoryOptions(read.categories), form.category, { onChange(form.copy(category = it)) }, "category")
    }
    val names = read.accounts.map { Option<String?>(it.id, it.name) }
    Pick(if (read.isTransfer) "Desde" else "Cuenta", names, read.account?.id, { onChange(form.copy(account = it)) }, "account", enabled = kind != TransactionKind.Opening)
    if (read.isTransfer) {
        Pick("Hacia", read.targets.map { Option<String?>(it.id, it.name) }, read.target?.id, { onChange(form.copy(target = it)) }, "target", error = read.targetError, enabled = read.target != null)
    }
    if (read.changesCurrency) Arrival(form, onChange, read, said(read.toAmountError))
    val use = read.cardUse
    if (use != null && isDeferrable(use, form.card)) Installments(form, onChange, use, said(read.installmentsError))
    val closed = read.closed.takeIf { it.isNotEmpty() }?.let { list ->
        "${list.joinToString(" y ") { it.name }}: cuadrada hasta el ${shortDate(list.first().closedUntil!!)}. Guardar aquí puede cambiar ese saldo."
    }
    DateEntry("Fecha", form.date, { onChange(form.copy(date = it)) }, "date", help = closed)
    if (read.paysGmf) Check("Sumar el 4x1000", read.gmf) { onChange(form.copy(gmf = it)) }
    Description(form, onChange, suggestions)
    attachments()
    More(form, onChange, read, submitted)
}

/** Offers what was written before, as it is typed. */
@Composable
private fun Description(form: Form, onChange: (Form) -> Unit, suggestions: Suggestions?) {
    TextEntry("Descripción", form.description, { onChange(form.describedAs(it, suggestions)) }, "description", keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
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

/** With pesos on one side, the official rate suggests the other. What really arrived is typed. */
@Composable
private fun Arrival(form: Form, onChange: (Form) -> Unit, read: Reading, error: String?) {
    val keel = LocalKeel.current
    val target = read.target ?: return
    val rates by produceState(emptyList<ExchangeRate>(), form.date) { value = runCatching { keel.client.rates(form.date) }.getOrDefault(emptyList()) }
    AmountEntry("Llega en ${target.currency.label.lowercase()}", form.toAmount, { onChange(form.copy(toAmount = it)) }, "to-amount", error = error)
    val pesosLeave = read.currency == Currency.COP
    if (!pesosLeave && target.currency != Currency.COP) return
    val official = rates.find { it.currency == if (pesosLeave) target.currency else read.currency } ?: return
    val value = read.value ?: return
    val suggested = if (pesosLeave) fromPesos(value, official.rate) else toPesos(value, official.rate)
    if (suggested > 0 && suggested != read.toValue) {
        Action("Usar la tasa del ${shortDate(official.date)}: ${format(suggested, target.currency)}") { onChange(form.copy(toAmount = toInput(suggested))) }
    }
}

@Composable
private fun Installments(form: Form, onChange: (Form) -> Unit, use: CardUse, error: String?) {
    val d = form.card
    TextEntry(
        "Cuotas", d.installments, { onChange(form.copy(card = d.copy(installments = it.filter(Char::isDigit)))) }, "installments",
        error = error, limit = 3, keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    if ((installmentsOf(d.installments) ?: 1) > 1 || natureOf(use, d) == CardNature.Advance) {
        Check("Con interés", d.withInterest) { onChange(form.copy(card = d.copy(withInterest = it))) }
    }
}

@Composable
private fun More(form: Form, onChange: (Form) -> Unit, read: Reading, submitted: Boolean) {
    val used = form.note.isNotEmpty() || form.tags.isNotEmpty() || form.toDate != null || form.refund || form.card.target != null || form.card.rate.isNotEmpty()
    var open by rememberSaveable { mutableStateOf(used) }
    if (!open) return Action("Más detalles", look = Look.Quiet) { open = true }
    val kind = form.kind
    if (kind.hasCategory && !read.isSplit) {
        Action("Dividir entre categorías") {
            onChange(form.copy(category = null, splits = listOf(SplitForm(newId(), form.category, form.amount), SplitForm(newId(), null, ""))))
        }
    }
    if (kind == TransactionKind.Expense || form.refund) Check("Es una devolución", form.refund) { onChange(form.copy(refund = it)) }
    read.cardUse?.let { CardExtras(form, onChange, read, it, submitted) }
    if (read.isTransfer) {
        DateEntry("Llega otro día", form.toDate, { onChange(form.copy(toDate = it)) }, "to-date", help = "Déjalo sin elegir si llega el mismo día.") { onChange(form.copy(toDate = null)) }
    }
    TextEntry("Nota", form.note, { onChange(form.copy(note = it)) }, "note", lines = 2, limit = 2000, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
    TextEntry("Etiquetas", form.tags, { onChange(form.copy(tags = it)) }, "tags", help = "Sepáralas con comas.", limit = 800)
}

@Composable
private fun CardExtras(form: Form, onChange: (Form) -> Unit, read: Reading, use: CardUse, submitted: Boolean) {
    val keel = LocalKeel.current
    val d = form.card
    if (use == CardUse.Payment || use == CardUse.Refund) {
        val card = read.card?.id ?: return
        val views by keel.agenda.views.collectAsState()
        val purchases = views[card]?.detail?.purchases.orEmpty()
        if (purchases.isEmpty() && d.target == null) return
        val none = if (use == CardUse.Refund) "Sin elegir" else "Lo que decida el banco"
        val chosen = if (d.target != null && purchases.none { it.transactionId == d.target }) listOf(Option<String?>(d.target, "La compra ya elegida")) else emptyList()
        Pick(
            if (use == CardUse.Refund) "Compra que devuelves" else "Lo que sobre del mínimo abona a",
            listOf(Option<String?>(null, none)) + chosen + purchases.map { Option(it.transactionId, "${it.description.ifEmpty { "Compra" }}, ${shortDate(it.date)}") },
            d.target, { onChange(form.copy(card = d.copy(target = it))) }, "purchase",
        )
        return
    }
    if (use == CardUse.Expense) {
        val natures = listOf(CardNature.Purchase, CardNature.Advance, CardNature.Fee, CardNature.Interest, CardNature.LateInterest)
        Pick("En la tarjeta es", natures.map { Option(it, it.label) }, natureOf(use, d), { onChange(form.copy(card = d.copy(nature = it))) }, "nature")
    }
    if (isDeferrable(use, d)) {
        TextEntry(
            "Tasa de esta compra, % EA", d.rate, { onChange(form.copy(card = d.copy(rate = it))) }, "rate", help = "Vacía usa la de la tarjeta en esa fecha.",
            error = read.rateError.takeIf { submitted }, limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }
}

@Composable
private fun Splits(splits: List<SplitForm>, onChange: (List<SplitForm>) -> Unit, read: Reading, error: String?) {
    fun update(key: String, f: (SplitForm) -> SplitForm) = onChange(splits.map { if (it.key == key) f(it) else it })
    val options = listOf(Option<String?>(null, "Sin categoría")) + categoryOptions(read.categories)
    splits.forEachIndexed { i, s ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.Bottom) {
            Pick("Parte ${i + 1}", options, s.category, { c -> update(s.key) { it.copy(category = c) } }, "split-category-$i", Modifier.weight(1.2f))
            AmountEntry("Monto", s.amount, { a -> update(s.key) { it.copy(amount = a) } }, "split-amount-$i", Modifier.weight(1f), signed = true)
        }
        // With a single part there is no split anymore.
        Action("Quitar la parte ${i + 1}", look = Look.Quiet) { onChange(if (splits.size > 2) splits.filter { it.key != s.key } else emptyList()) }
    }
    if (error != null) Problem(error)
    else if (read.remaining != 0L) Muted("${if (read.remaining > 0) "Faltan" else "Sobran"} ${format(abs(read.remaining), read.currency)} por repartir.")
    else Muted("Las partes suman el total.")
    Action("Agregar parte") { onChange(splits + SplitForm(newId(), null, if (read.remaining > 0) toInput(read.remaining) else "")) }
}
