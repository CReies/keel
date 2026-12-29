package io.creies.keel.bank.ui

import android.os.SystemClock
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.domain.Account
import io.creies.keel.bank.Listener
import io.creies.keel.bank.domain.Desk
import io.creies.keel.bank.domain.Memory
import io.creies.keel.bank.domain.Movement
import io.creies.keel.bank.domain.Notice
import io.creies.keel.bank.domain.Told
import io.creies.keel.bank.domain.about
import io.creies.keel.bank.domain.asked
import io.creies.keel.bank.domain.formOf
import io.creies.keel.bank.domain.names
import io.creies.keel.bank.domain.said
import io.creies.keel.bank.domain.similarTo
import io.creies.keel.bank.domain.tidyPlace
import io.creies.keel.bank.untell
import io.creies.keel.banker.ui.Fact
import io.creies.keel.companion.ui.bankerName
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Amount
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.OnCard
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.card
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.dayName
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.format
import io.creies.keel.core.format.here
import io.creies.keel.core.format.inWords
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.timeOf
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.settings.domain.SettingsPart
import io.creies.keel.transactions.domain.Reading
import io.creies.keel.transactions.domain.asTransaction

private fun Desk?.open() = this?.notices.orEmpty().filter { !it.done }.sortedByDescending { it.at }.map { it to it.read() }

/** On the first screen, only when there is something. */
@Composable
fun NoticesLine(modifier: Modifier = Modifier) {
    val navigator = LocalNavigator.current
    val desk by LocalSession.current.inbox.desk.collectAsState()
    val open = remember(desk, here) { desk.open() }
    if (open.isEmpty()) return
    val clear = open.count { it.second is Told.Moved }
    Row(
        modifier.padding(horizontal = Edge).fillMaxWidth().card(2)
            .clickable(role = Role.Button) { navigator.open(Place.Notices) }.padding(14.dp).testTag("notices"),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Badge(Pictures.Receipt, palette.spend)
        Column(Modifier.weight(1f)) {
            Text(if (clear > 0) tr("{count} por revisar", "count" to clear) else tr("{count} sin entender", "count" to pluralize(open.size, "aviso")), fontWeight = Strong)
            Muted(tr("De los avisos de tus bancos"))
        }
        Icon(Pictures.Next, null, Modifier.size(20.dp), palette.muted)
    }
}

/** What the banks notified and Keel does not know yet, or has doubts about. */
@Composable
fun NoticesScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val model = noticesModel()
    val desk by model.desk.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val reads by session.device.reads.collectAsState()
    val banks by session.device.banks.collectAsState()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(model) { model.tasks.ends.collect { if (it.isDone) haptic.performHapticFeedback(HapticFeedbackType.Confirm) } }
    Header(tr("Por revisar"), onBack = navigator::back) {
        if (desk?.memory?.concepts.orEmpty().isNotEmpty()) Action(tr("Lo aprendido"), look = Look.Quiet) { navigator.open(Place.Learned) }
    }
    val all = accounts
    val now = desk
    if (all == null || now == null) return Loading()
    val open = remember(now, here) { now.open() }
    // Seen here, their notifications are no longer needed.
    LaunchedEffect(open) { open.forEach { untell(context, it.first.id) } }
    val (clear, unclear) = open.partition { it.second is Told.Moved }
    Page(Modifier.fillMaxSize(), 24.dp, sides = Edge, gap = 12.dp) {
        if (open.isEmpty()) {
            item("empty") {
                if (reads && Listener.isAllowed(context)) Muted(tr("No hay nada por revisar. Las compras que te avisen aparecerán aquí."))
                else Empty(tr("Keel puede leer los avisos de {value} para registrar tus pagos.", "value" to banks.names()), action = tr("Activar en Ajustes")) { navigator.open(Place.SettingsPage(SettingsPart.Alerts)) }
            }
        }
        items(clear, { it.first.id }) { (n, told) -> Clear(n, (told as Told.Moved).movement, all, now.memory, Modifier.animateItem()) }
        if (unclear.isNotEmpty()) {
            item("unclear") { Title(tr("Sin entender"), Modifier.padding(top = 16.dp)) }
            items(unclear, { it.first.id }) { (n, _) -> Unclear(n, all, now.memory, Modifier.animateItem()) }
        }
    }
}

@Composable
internal fun Card(modifier: Modifier, tag: String = "notice", content: @Composable () -> Unit) =
    Column(modifier.fillMaxWidth().card(2).then(if (finish.cards != Cards.Plain && finish.cards != Cards.Line) Modifier else Modifier.border(finish.border, palette.border, finish.card)).padding(14.dp).testTag(tag), Arrangement.spacedBy(6.dp)) { OnCard(2) { content() } }

@Composable
private fun Clear(n: Notice, m: Movement, accounts: List<Account>, memory: Memory, modifier: Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val model = noticesModel()
    val categories by session.categories.all.collectAsState()
    val suggestions by session.suggestions.collectAsState()
    val recent by session.recent.collectAsState()
    val queued by session.outbox.list.collectAsState()
    val state by model.state.collectAsState()
    val busy = n.id in state.busy
    val form = remember(n, accounts, memory, suggestions, here) { formOf(n, accounts, memory, suggestions) }
    val read = remember(form, categories) { Reading(form, accounts, categories.orEmpty(), suggestions) }
    val account = accounts.find { it.id == form.account }
    val category = categories?.find { it.id == form.category }
    val same = remember(account, recent, queued, m) {
        if (account == null) emptyList() else similarTo(n.transaction, account.id, m.amount, form.date, recent.orEmpty() + queued.filter { !it.discarded }.map { asTransaction(it.input) })
    }
    Card(modifier) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text(m.said, fontWeight = Strong)
            Amount(m.amount, m.currency, style = MaterialTheme.typography.titleLarge)
        }
        if (form.description.isNotEmpty()) Fact(tr("Descripción"), form.description)
        Fact(tr("Cuenta"), account?.name ?: tr("Elígela en «Revisar»"))
        Fact(tr("Categoría"), category?.name ?: tr("Sin categoría"))
        Fact(tr("Aviso"), tr("{source}, {date} a las {value}", "source" to m.source, "date" to dayName(form.date).replaceFirstChar(Char::lowercase), "value" to timeOf(n.at / 1000)))
        if (account != null && account.currency != m.currency) Muted(tr("El aviso está en {inWords} y la cuenta en {inWords2}. Escribe lo que te cobraron.", "inWords" to m.currency.inWords, "inWords2" to account.currency.inWords))
        if (same.isNotEmpty()) {
            Text(tr("Puede estar repetido. Mismo monto y misma cuenta:"), Modifier.padding(top = 6.dp), fontWeight = Strong)
            same.take(3).forEach { Muted("${it.description.ifEmpty { tr("Sin descripción") }}, ${shortDate(it.date)}") }
        }
        Buttons {
            val known = memory.of(m) != null
            val sure = account != null && read.isReady
            if (!known) Action(tr("Explicar {value}", "value" to bankerName().to), Modifier.testTag("explain"), Look.Strong, !busy) { navigator.open(Place.Banker(n.conversation, n.id)) }
            if (sure) {
                Action(if (busy) tr("Guardando…") else tr("Confirmar"), Modifier.testTag("confirm"), if (known) Look.Strong else Look.Plain, !busy) {
                    model.confirm(read.input(), n.id)
                }
            }
            Action(tr("Revisar"), Modifier.testTag("review"), if (sure || !known) Look.Plain else Look.Strong, !busy) { navigator.open(Place.Record(form, SystemClock.elapsedRealtime())) }
            Dismiss(n, !busy)
        }
    }
}

/** With the words of the bank, so nothing is lost. */
@Composable
private fun Unclear(n: Notice, accounts: List<Account>, memory: Memory, modifier: Modifier) {
    val navigator = LocalNavigator.current
    val hidden = LocalHidden.current
    Card(modifier) {
        Text(n.title.ifEmpty { n.app.label }, fontWeight = Strong)
        if (hidden) Muted(tr("Texto oculto, como los montos")) else Text(n.text)
        Muted(tr("{label}, {date} a las {value}", "label" to n.app.label, "date" to dayName(dayOf(n.at / 1000)).replaceFirstChar(Char::lowercase), "value" to timeOf(n.at / 1000)))
        Buttons {
            Action(tr("Explicar {value}", "value" to bankerName().to)) { navigator.open(Place.Banker(n.conversation, n.id)) }
            Action(tr("Registrar")) { navigator.open(Place.Record(formOf(n, accounts, memory, null), SystemClock.elapsedRealtime())) }
            Dismiss(n, true)
        }
    }
}

@Composable
private fun Dismiss(n: Notice, enabled: Boolean) {
    val model = noticesModel()
    Action(tr("Descartar"), Modifier.testTag("dismiss"), Look.Quiet, enabled) { model.dismiss(n.id) }
}

/** Over the box of the Banker: what is being explained. */
@Composable
fun ToExplain(n: Notice) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val hidden = LocalHidden.current
    val accounts by session.accounts.collectAsState(null)
    val model = noticesModel()
    val desk by model.desk.collectAsState()
    val m = n.movement
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("to-explain"), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(m?.asked?.let { tr("¿Qué fue {name}?", "name" to it) } ?: tr("¿Qué fue esto?"), fontWeight = Strong)
            if (m == null) Muted("${n.app.label}${if (hidden) "" else ": ${n.text}"}")
            else Muted(listOfNotNull(tidyPlace(m.place).ifEmpty { null }, if (hidden) null else format(m.amount, m.currency), m.source).joinToString(", "))
        }
        val all = accounts
        if (all != null) Action(tr("Llenar a mano"), look = Look.Quiet) { navigator.open(Place.Record(formOf(n, all, desk?.memory ?: Memory(), session.suggestions.value), SystemClock.elapsedRealtime())) }
    }
}

/** What was explained once. From here it is corrected by explaining it again, or stops being automatic. */
@Composable
fun LearnedScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val model = noticesModel()
    val desk by model.desk.collectAsState()
    val categories by session.categories.all.collectAsState()
    Header(tr("Lo aprendido"), onBack = navigator::back)
    val list = desk?.memory?.concepts.orEmpty().sortedBy { it.place }
    Page(Modifier.fillMaxSize(), 24.dp, sides = Edge, gap = 12.dp) {
        item("why") {
            Muted(
                if (list.isEmpty()) tr("Todavía nada. Cuando expliques un pago, Keel recordará qué es ese comercio.")
                else tr("Los que digan «Guardar solo» se registran al llegar el aviso, y Keel te cuenta. Si olvidas uno, vuelve a preguntarte."),
            )
        }
        items(list, { "${it.kind} ${it.place}" }) { c ->
            Card(Modifier.animateItem(), "concept") {
                Text(tidyPlace(c.place), fontWeight = Strong)
                Fact(tr("Es"), c.description.ifEmpty { tr("Sin descripción") })
                Fact(tr("Categoría"), categories?.find { it.id == c.category }?.name ?: tr("Sin categoría"))
                Check(tr("Guardar solo"), c.automatic) { on -> model.setAutomatic(c, on) }
                Action(tr("Olvidar"), look = Look.Quiet) {
                    model.forget(c)
                }
            }
        }
    }
}

/** On top of the form: what the bank said, to compare. */
@Composable
fun NoticeText(id: String, isAccountKnown: Boolean) {
    val desk by LocalSession.current.inbox.desk.collectAsState()
    val n = desk?.notices?.find { it.id == id } ?: return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!LocalHidden.current) Muted("${n.app.label}: ${n.text}")
        if (!isAccountKnown) Text(tr("Revisa la cuenta. Keel la recordará para los próximos avisos como este."), fontWeight = Strong)
    }
}
