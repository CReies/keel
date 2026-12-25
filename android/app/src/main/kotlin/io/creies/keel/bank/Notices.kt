package io.creies.keel.bank

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.mutableStateOf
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
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.creies.keel.accounts.domain.Account
import io.creies.keel.app.LocalGate
import io.creies.keel.banker.Fact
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
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.timeOf
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.settings.SettingsPart
import io.creies.keel.transactions.data.record
import io.creies.keel.transactions.domain.Reading
import io.creies.keel.transactions.domain.asTransaction
import kotlinx.coroutines.launch

private fun Desk?.open() = this?.notices.orEmpty().filter { !it.done }.sortedByDescending { it.at }.map { it to it.read() }

/** On the first screen, only when there is something. */
@Composable
fun NoticesLine(modifier: Modifier = Modifier) {
    val navigator = LocalNavigator.current
    val desk by LocalSession.current.inbox.desk.collectAsState()
    val open = remember(desk) { desk.open() }
    if (open.isEmpty()) return
    val clear = open.count { it.second is Told.Moved }
    Row(
        modifier.padding(horizontal = Edge).fillMaxWidth().card(2)
            .clickable(role = Role.Button) { navigator.open(Place.Notices) }.padding(14.dp).testTag("notices"),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Badge(Pictures.Receipt, palette.spend)
        Column(Modifier.weight(1f)) {
            Text(if (clear > 0) "$clear por revisar" else "${pluralize(open.size, "aviso")} sin entender", fontWeight = Strong)
            Muted("De los avisos de tus bancos")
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
    val desk by session.inbox.desk.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val reads by session.device.reads.collectAsState()
    Header("Por revisar", onBack = navigator::back) {
        if (desk?.memory?.concepts.orEmpty().isNotEmpty()) Action("Lo aprendido", look = Look.Quiet) { navigator.open(Place.Learned) }
    }
    val all = accounts
    val now = desk
    if (all == null || now == null) return Loading()
    val open = remember(now) { now.open() }
    // Seen here, their notifications are no longer needed.
    LaunchedEffect(open) { open.forEach { untell(context, it.first.id) } }
    val (clear, unclear) = open.partition { it.second is Told.Moved }
    Page(Modifier.fillMaxSize(), 24.dp, sides = Edge, gap = 12.dp) {
        if (open.isEmpty()) {
            item("empty") {
                if (reads && Listener.isAllowed(context)) Muted("No hay nada por revisar. Cuando ${BANKS} te avise de una compra, aparecerá aquí.")
                else Empty("Keel puede leer los avisos de $BANKS para registrar tus pagos.", action = "Activar en Ajustes") { navigator.open(Place.SettingsPage(SettingsPart.Alerts)) }
            }
        }
        items(clear, { it.first.id }) { (n, told) -> Clear(n, (told as Told.Moved).movement, all, now.memory, Modifier.animateItem()) }
        if (unclear.isNotEmpty()) {
            item("unclear") { Title("Sin entender", Modifier.padding(top = 16.dp)) }
            items(unclear, { it.first.id }) { (n, _) -> Unclear(n, all, now.memory, Modifier.animateItem()) }
        }
    }
}

private val BANKS = BankApp.entries.joinToString(" o ") { it.label }

@Composable
private fun Card(modifier: Modifier, tag: String = "notice", content: @Composable () -> Unit) =
    Column(modifier.fillMaxWidth().card(2).then(if (finish.cards != Cards.Plain && finish.cards != Cards.Line) Modifier else Modifier.border(finish.border, palette.border, finish.card)).padding(14.dp).testTag(tag), Arrangement.spacedBy(6.dp)) { OnCard(2) { content() } }

@Composable
private fun Clear(n: Notice, m: Movement, accounts: List<Account>, memory: Memory, modifier: Modifier) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val haptic = LocalHapticFeedback.current
    val categories by session.categories.all.collectAsState()
    val suggestions by session.suggestions.collectAsState()
    val recent by session.recent.collectAsState()
    val queued by session.outbox.list.collectAsState()
    var busy by remember { mutableStateOf(false) }
    val form = remember(n, accounts, memory, suggestions) { formOf(n, accounts, memory, suggestions) }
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
        if (form.description.isNotEmpty()) Fact("Descripción", form.description)
        Fact("Cuenta", account?.name ?: "Elígela en «Revisar»")
        Fact("Categoría", category?.name ?: "Sin categoría")
        Fact("Aviso", "${m.source}, ${dayName(form.date).replaceFirstChar(Char::lowercase)} a las ${timeOf(n.at / 1000)}")
        if (account != null && account.currency != m.currency) Muted("El aviso está en ${m.currency.label.lowercase()} y la cuenta en ${account.currency.label.lowercase()}. Escribe lo que te cobraron.")
        if (same.isNotEmpty()) {
            Text("Puede estar repetido. Mismo monto y misma cuenta:", Modifier.padding(top = 6.dp), fontWeight = Strong)
            same.take(3).forEach { Muted("${it.description.ifEmpty { "Sin descripción" }}, ${shortDate(it.date)}") }
        }
        Buttons {
            val known = memory.of(m) != null
            val sure = account != null && read.isReady
            if (!known) Action("Explicar al Banker", Modifier.testTag("explain"), Look.Strong, !busy) { navigator.open(Place.Banker(n.conversation, n.id)) }
            if (sure) {
                Action(if (busy) "Guardando…" else "Confirmar", Modifier.testTag("confirm"), if (known) Look.Strong else Look.Plain, !busy) {
                    busy = true
                    session.writer.act(done = { why ->
                        busy = false
                        if (why == null) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    }) { record(session, read.input(), n.id) }
                }
            }
            Action("Revisar", Modifier.testTag("review"), if (sure || !known) Look.Plain else Look.Strong, !busy) { navigator.open(Place.Record(form, SystemClock.elapsedRealtime())) }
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
        if (hidden) Muted("Texto oculto, como los montos") else Text(n.text)
        Muted("${n.app.label}, ${dayName(dayOf(n.at / 1000)).replaceFirstChar(Char::lowercase)} a las ${timeOf(n.at / 1000)}")
        Buttons {
            Action("Explicar al Banker") { navigator.open(Place.Banker(n.conversation, n.id)) }
            Action("Registrar") { navigator.open(Place.Record(formOf(n, accounts, memory, null), SystemClock.elapsedRealtime())) }
            Dismiss(n, true)
        }
    }
}

@Composable
private fun Dismiss(n: Notice, enabled: Boolean) {
    val session = LocalSession.current
    Action("Descartar", Modifier.testTag("dismiss"), Look.Quiet, enabled) {
        session.writer.act {
            session.inbox.dismiss(n.id)
            session.notices.say("Aviso descartado") { session.inbox.reopen(n.id) }
        }
    }
}

/** Over the box of the Banker: what is being explained. */
@Composable
fun ToExplain(n: Notice) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val hidden = LocalHidden.current
    val accounts by session.accounts.collectAsState(null)
    val desk by session.inbox.desk.collectAsState()
    val m = n.movement
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("to-explain"), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("¿Qué fue ${m?.asked ?: "esto"}?", fontWeight = Strong)
            if (m == null) Muted("${n.app.label}${if (hidden) "" else ": ${n.text}"}")
            else Muted(listOfNotNull(tidyPlace(m.place).ifEmpty { null }, if (hidden) null else format(m.amount, m.currency), m.source).joinToString(", "))
        }
        val all = accounts
        if (all != null) Action("Llenar a mano", look = Look.Quiet) { navigator.open(Place.Record(formOf(n, all, desk?.memory ?: Memory(), session.suggestions.value), SystemClock.elapsedRealtime())) }
    }
}

/** What was explained once. From here it is corrected by explaining it again, or stops being automatic. */
@Composable
fun LearnedScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val desk by session.inbox.desk.collectAsState()
    val categories by session.categories.all.collectAsState()
    Header("Lo aprendido", onBack = navigator::back)
    val list = desk?.memory?.concepts.orEmpty().sortedBy { it.place }
    Page(Modifier.fillMaxSize(), 24.dp, sides = Edge, gap = 12.dp) {
        item("why") {
            Muted(
                if (list.isEmpty()) "Todavía nada. Cuando expliques un pago, Keel recordará qué es ese comercio."
                else "Los que digan «Guardar solo» se registran al llegar el aviso, y Keel te cuenta. Si olvidas uno, vuelve a preguntarte.",
            )
        }
        items(list, { "${it.kind} ${it.place}" }) { c ->
            Card(Modifier.animateItem(), "concept") {
                Text(tidyPlace(c.place), fontWeight = Strong)
                Fact("Es", c.description.ifEmpty { "Sin descripción" })
                Fact("Categoría", categories?.find { it.id == c.category }?.name ?: "Sin categoría")
                Check("Guardar solo", c.automatic) { on -> session.writer.act { session.inbox.setAutomatic(c, on) } }
                Action("Olvidar", look = Look.Quiet) {
                    session.writer.act {
                        session.inbox.forget(c)
                        session.notices.say("Olvidado. La próxima vez te pregunta")
                    }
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
        if (!isAccountKnown) Text("Revisa la cuenta. Keel la recordará para los próximos avisos como este.", fontWeight = Strong)
    }
}

private fun Context.open(intent: Intent) = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}

/** The permission belongs to Android: here it is explained and opened. */
@Composable
fun BankSettings() {
    val session = LocalSession.current
    val gate = LocalGate.current
    val context = LocalContext.current
    val navigator = LocalNavigator.current
    fun tells() = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    // Android gives the permission to the app. Reading for who is in is up to them.
    val reads by session.device.reads.collectAsState()
    var allowed by remember { mutableStateOf(Listener.isAllowed(context)) }
    var told by remember { mutableStateOf(tells()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = Listener.isAllowed(context)
        told = tells()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        told = yes
        if (!yes) session.notices.say("Android no lo permitió. Actívalo en los ajustes de la app.")
    }
    fun leave(intent: Intent) {
        gate.isOutOnPurpose = true
        if (!context.open(intent)) session.notices.say("Este celular no tiene esa pantalla. Busca «Acceso a notificaciones» en sus ajustes.")
    }
    fun turnOn() {
        session.device.setReads(true)
        if (allowed) session.scope.launch { runCatching { Listener.wake(context) } } else leave(Listener.settings(context))
    }
    if (allowed && reads) {
        Text("Activado: Keel lee los avisos de ${BankApp.entries.joinToString(" y ") { it.label }}.")
        Muted("La primera vez de cada comercio te pregunta qué fue. Los que ya conoce los guarda solo y te cuenta.")
        if (!told) Text("Para guardar solo necesita poder avisarte. Mientras tanto, te pregunta siempre.", fontWeight = Strong)
        if (!told) Action("Permitir que me avise", look = Look.Strong) {
            gate.isOutOnPurpose = true
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Action("Ver por revisar") { navigator.open(Place.Notices) }
        Action("Desactivar", Modifier.testTag("stop-notices"), Look.Quiet) {
            session.device.setReads(false)
            session.notices.say("Keel ya no lee los avisos")
        }
    } else {
        Text("Keel puede leer los avisos de ${BankApp.entries.joinToString(" y ") { it.label }} y registrar tus pagos. La primera vez de cada comercio te pregunta qué fue; después los guarda solo y te cuenta.")
        if (allowed) Muted("Android ya le da el permiso a la app, pero contigo está apagado: no lee ninguno.")
        Muted("Android solo sabe dar permiso para ver todas las notificaciones. Keel descarta las de otras apps sin leerlas. Cuando le explicas un pago al Banker, a su proveedor le llegan el comercio, el monto, la fecha y la cuenta, o el texto del aviso si Keel no lo entendió.")
        Action("Activar", Modifier.testTag("allow-notices"), Look.Strong) { turnOn() }
        if (allowed) return Action("Quitar el permiso en Android", look = Look.Quiet) { leave(Listener.settings(context)) }
        Muted("Si Android dice que es un ajuste restringido, abre la información de la app, toca los tres puntos de arriba, elige «Permitir ajustes restringidos» y vuelve a intentarlo.")
        Action("Información de la app") { leave(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) }
    }
}
