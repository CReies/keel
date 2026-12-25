package io.creies.keel.goals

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.currenciesOf
import io.creies.keel.api.AccountKind
import io.creies.keel.api.Goal
import io.creies.keel.api.GoalKind
import io.creies.keel.api.Purchase
import io.creies.keel.api.TransactionInput
import io.creies.keel.api.TransactionKind
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.domain.inOrder
import io.creies.keel.core.design.components.AmountEntry
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Labelled
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving
import io.creies.keel.transactions.MovementPicker
import io.creies.keel.transactions.categoryOptions
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** The one a form is about, or what to show meanwhile. */
@Composable
private fun goalOf(id: String, title: String): Goal? {
    val navigator = LocalNavigator.current
    val list by LocalSession.current.plans.goals.collectAsState()
    val g = list?.run { goals + closed }?.find { it.id == id }
    if (g == null) Column {
        Header(title, onBack = navigator::back, close = true)
        if (list == null) Loading() else Empty("Ese objetivo no existe.")
    }
    return g
}

private val MONTHS = listOf(1, 2, 3, 4, 5, 6, 9, 12)

@Composable
fun EditGoalScreen(place: Place.EditGoal) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val g = if (place.isNew) null else goalOf(place.id, "Editar objetivo") ?: return
    val list by session.plans.goals.collectAsState()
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
                session.plans.saw(if (g == null) session.client.goals.addGoal(place.id, form.currency, read.data()) else session.client.goals.changeGoal(g, read.data()))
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
    }
}

private val DRAFTS = MapSerializer(String.serializer(), ShareDraft.serializer())

@Composable
fun ShareGoalScreen(place: Place.ShareGoal) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val g = goalOf(place.id, "Dinero del objetivo") ?: return
    val list by session.plans.goals.collectAsState()
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val accounts = list?.accounts.orEmpty().filter { it.currency == g.currency }
    var drafts by rememberSaveable(stateSaver = jsonSaver(DRAFTS)) { mutableStateOf(accounts.associate { a -> a.accountId to draftOf(g.places.find { it.accountId == a.accountId }?.share) }) }
    val shares = remember(drafts) { readShares(drafts) }
    FormPage(
        "Dinero del objetivo", "Guardar reparto", navigator::back,
        {
            saving.save(shares != null, { navigator.leave(place) }) {
                session.plans.saw(session.client.goals.shareGoal(g, shares!!))
                session.notices.say("Reparto guardado")
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && shares == null, isOffline = !connection.online,
    ) {
        Muted("El dinero se queda en su cuenta. Con un porcentaje, el objetivo crece con ella.")
        accounts.forEachIndexed { i, a ->
            val d = drafts[a.accountId] ?: ShareDraft()
            val own = g.places.find { it.accountId == a.accountId }?.covered ?: 0
            fun change(to: ShareDraft) {
                drafts = drafts + (a.accountId to to)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val help = "Puedes asignar hasta ${said(a.free + own, a.currency)}."
                if (d.byPart) TextEntry(
                    a.name, d.text, { change(d.copy(text = it)) }, "share-$i", Modifier.weight(1.6f), help, "Escribe un porcentaje hasta 100.".takeIf { saving.submitted && !readShare(d).isReadable },
                    placeholder = "0", limit = 8, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                ) else AmountEntry(a.name, d.text, { change(d.copy(text = it)) }, "share-$i", Modifier.weight(1.6f), help = help, error = "Ese monto no se puede leer.".takeIf { saving.submitted && !readShare(d).isReadable })
                Labelled("Cómo", Modifier.weight(1f)) { Segment(listOf(false to "$", true to "%"), d.byPart, { if (it != d.byPart) change(ShareDraft(byPart = it)) }) }
            }
        }
    }
}

private enum class How(val label: String) { New("Registrar la compra"), Existing("Ya la registré"), None("Sin compra") }

/** Ends a goal, with what was bought or without buying anything. */
@Composable
fun CloseGoalScreen(place: Place.CloseGoal) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val g = goalOf(place.id, "Terminar objetivo") ?: return
    val accounts by session.accounts.collectAsState(null)
    val categories by session.categories.all.collectAsState()
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    // Repeating it does not record the purchase twice.
    val id = rememberSaveable { newId() }
    var how by rememberSaveable { mutableStateOf(How.New) }
    var amount by rememberSaveable { mutableStateOf(toInput(g.saved)) }
    var date by rememberSaveable { mutableStateOf(today()) }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var movement by rememberSaveable { mutableStateOf<String?>(null) }
    val payable = accounts.orEmpty().filter { !it.archived && it.currency == g.currency && it.kind != AccountKind.Loan && it.kind != AccountKind.Investment }
    val from = payable.find { it.id == (chosen ?: g.places.firstOrNull()?.accountId) } ?: payable.firstOrNull()
    val value = parseAmount(amount)?.takeIf { it > 0 }
    val isReady = when (how) {
        How.New -> value != null && from != null
        How.Existing -> movement != null
        How.None -> true
    }
    FormPage(
        "Terminar ${g.name}", "Terminar objetivo", navigator::back,
        {
            saving.save(isReady, { navigator.leave(place) }) {
                val purchase = when (how) {
                    How.None -> null
                    How.Existing -> Purchase.Existing(movement!!)
                    How.New -> Purchase.New(TransactionInput(id, date, TransactionKind.Expense, from!!.id, amount = value!!, categoryId = category, description = g.name, chargesGmf = from.chargesGmf))
                }
                session.plans.saw(session.client.goals.closeGoal(g.id, date, purchase))
                session.notices.say("${g.name} terminado") {
                    session.plans.saw(session.client.goals.reopenGoal(g.id))
                    session.notices.say("Objetivo abierto de nuevo")
                }
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        Pick("¿Compraste algo con este ahorro?", How.entries.map { Option(it, it.label) }, how, { how = it }, "how")
        if (how == How.Existing) MovementPicker(TransactionKind.Expense, g.currency, movement, { movement = it.id }, saving.said("Elige la compra.".takeIf { movement == null }), cards = true)
        if (how == How.New) {
            AmountEntry("Costó", amount, { amount = it }, "amount", large = true, error = saving.said("Escribe cuánto costó.".takeIf { value == null }))
            Pick("Pagaste con", payable.map { Option<String?>(it.id, it.name) }, from?.id, { chosen = it }, "account", error = saving.said("Necesitas una cuenta en ${g.currency.label.lowercase()}.".takeIf { from == null }))
            val spending = inOrder(categories.orEmpty().filter { it.kind == CategoryKind.Expense && !it.system && !it.archived })
            Pick("Categoría", listOf(Option<String?>(null, "Sin categoría")) + categoryOptions(spending), category, { category = it }, "category")
        }
        if (how != How.Existing) DateEntry("Fecha", date, { date = it }, "date", last = today())
        Muted("Los ${said(g.saved, g.currency)} que tenía asignados quedan sin objetivo.")
    }
}
