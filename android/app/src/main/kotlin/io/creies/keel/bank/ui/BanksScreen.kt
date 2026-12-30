package io.creies.keel.bank.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.creies.keel.bank.data.InstalledApp
import io.creies.keel.bank.data.iconOf
import io.creies.keel.bank.data.installedApps
import io.creies.keel.bank.domain.BankApp
import io.creies.keel.bank.domain.Memory
import io.creies.keel.bank.domain.RuleForm
import io.creies.keel.bank.domain.accountOf
import io.creies.keel.bank.domain.notifiable
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.session.screen.screenModel

private val ICON = 40.dp

/** The apps of the phone, to choose which ones are read. */
@Composable
fun BanksScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current.applicationContext
    val model = screenModel { BanksViewModel(device, client.plugins) { installedApps(context) } }
    rememberAsked { model.learn() }
    val apps by model.apps.collectAsState()
    val banks by model.banks.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val desk by session.inbox.desk.collectAsState()
    val icons = remember { mutableStateMapOf<String, ImageBitmap>() }
    var search by rememberSaveable { mutableStateOf("") }
    Header(tr("Bancos"), onBack = navigator::back)
    val all = apps ?: return Loading()
    val known = banks.associateBy { it.id }
    val (read, rest) = all.called(search).partition { known[it.id]?.reads == true }
    Page(Modifier.fillMaxSize().testTag("banks"), 24.dp, sides = Edge) {
        item("why") { Muted(tr("Marca las apps cuyos avisos lee Keel. Esta lista no sale de tu celular."), Modifier.padding(bottom = 16.dp)) }
        item("search") {
            TextEntry(tr("Buscar una app"), search, { search = it }, "search-app", Modifier.padding(bottom = 8.dp), showsLabel = false, placeholder = tr("Buscar una app"), keyboard = KeyboardOptions(KeyboardCapitalization.Words))
        }
        if (read.isNotEmpty()) item("read") { Title(tr("Las que lee"), Modifier.animateItem().padding(top = 16.dp, bottom = 4.dp)) }
        items(read, { it.id }) { a ->
            val bank = known.getValue(a.id)
            val about = productsOf(bank).mapNotNull { source -> accountOf(source, accounts.orEmpty(), desk?.memory ?: Memory())?.name }.distinct()
            AppRow(a, icons, true, about.joinToString(", ").ifEmpty { tr("Te pregunta la cuenta la primera vez") }, Modifier.animateItem(), { model.read(a, false) }) {
                navigator.open(Place.EditBank(a.id, now()))
            }
        }
        if (rest.isNotEmpty()) item("rest") { Title(if (read.isEmpty()) tr("Tus apps") else tr("Las demás"), Modifier.animateItem().padding(top = 16.dp, bottom = 4.dp)) }
        items(rest, { it.id }) { a -> AppRow(a, icons, false, null, Modifier.animateItem(), { model.read(a, true) }) { model.read(a, true) } }
        if (read.isEmpty() && rest.isEmpty()) item("none") { Muted(tr("Ninguna app se llama así."), Modifier.padding(top = 16.dp)) }
    }
}

private fun productsOf(app: BankApp) = app.rules.map { it.source } + if (app.ignoresRest) emptyList() else listOf(app.label)

/** Touching the name of one that is read opens its rules. */
@Composable
private fun AppRow(a: InstalledApp, icons: MutableMap<String, ImageBitmap>, on: Boolean, about: String?, modifier: Modifier, onCheck: () -> Unit, onOpen: () -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(onClickLabel = if (on) tr("Elegir sus cuentas") else tr("Leer sus avisos"), role = Role.Button, onClick = onOpen).heightIn(min = 60.dp).padding(vertical = 8.dp).testTag("app-${a.id}"),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            AppIcon(a.id, icons)
            Column(Modifier.weight(1f)) {
                Text(a.label, fontWeight = Strong)
                if (about != null) Muted(about)
            }
        }
        Checkbox(on, { onCheck() }, Modifier.testTag("reads-${a.id}").semantics { contentDescription = tr("Leer los avisos de {label}", "label" to a.label) })
    }
}

/** They are read as they come into sight: there may be hundreds. */
@Composable
private fun AppIcon(id: String, icons: MutableMap<String, ImageBitmap>) {
    val context = LocalContext.current
    val size = with(LocalDensity.current) { ICON.roundToPx() }
    val icon by produceState(icons[id], id) { if (value == null) value = iconOf(context, id, size)?.asImageBitmap()?.also { icons[id] = it } }
    Box(Modifier.size(ICON).clip(RoundedCornerShape(10.dp))) { icon?.let { Image(it, null, Modifier.fillMaxSize()) } }
}

@Composable
fun EditBankScreen(place: Place.EditBank) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val desk by session.inbox.desk.collectAsState()
    val app = remember(place) { session.device.banks.value.find { it.id == place.id } }
    val all = accounts
    val memory = desk?.memory
    if (app == null || all == null || memory == null) {
        Header(app?.label ?: tr("Bancos"), onBack = navigator::back, close = true)
        return Loading()
    }
    val model = screenModel { draft -> EditBankViewModel(app, all, inbox, device, tools, draft) }
    WhenSaved(model.submit) { navigator.leave(place) }
    val form by model.form.collectAsState()
    val attempt by model.submit.state.collectAsState()
    // Once an account is known it is changed for another one: there is no way back to not knowing it.
    fun options(source: String?) = listOfNotNull(Option<String?>(null, tr("Preguntar la primera vez")).takeIf { source == null || notifiable(all).none { it.id == memory.account(source) } }) + notifiable(all).map { Option<String?>(it.id, it.name) }
    fun change(i: Int, f: RuleForm.() -> RuleForm) = model.edit { copy(rules = rules.mapIndexed { at, r -> if (at == i) r.f() else r }) }
    FormPage(app.label, tr("Guardar"), navigator::back, model::save, attempt.busy, attempt.error, isIncomplete = attempt.submitted && !form.isReady && !form.readsNothing) {
        Muted(tr("Dile a Keel a qué cuenta va cada aviso. Si coinciden varias reglas, gana la primera."))
        form.rules.forEachIndexed { i, r ->
            Card(Modifier, "rule") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextEntry(tr("Si dice"), r.words, { change(i) { copy(words = it) } }, "words-$i", help = tr("Puedes escribir varias palabras o frases, separadas por comas.").takeIf { i == 0 }, error = attempt.said(r.error), limit = 200)
                    Pick(tr("Va a"), options(r.source), r.account, { change(i) { copy(account = it) } }, "account-$i")
                    Action(tr("Quitar regla"), Modifier.testTag("remove-$i"), Look.Quiet) { model.edit { copy(rules = rules.filterIndexed { at, _ -> at != i }) } }
                }
            }
        }
        Action(tr("Agregar regla"), Modifier.testTag("add-rule")) { model.edit { copy(rules = rules + RuleForm()) } }
        val ignore = Option<String?>("", tr("Ignorar"))
        Pick(
            if (form.rules.isEmpty()) tr("Todos sus avisos van a") else tr("Los demás avisos van a"), options(app.label) + listOfNotNull(ignore.takeIf { form.rules.isNotEmpty() || form.ignoresRest }), if (form.ignoresRest) "" else form.rest,
            { id -> model.edit { if (id == "") copy(ignoresRest = true) else copy(ignoresRest = false, rest = id) } }, "rest",
            help = tr("Las ofertas, los códigos y las compras rechazadas nunca cuentan."),
        )
        if (attempt.submitted && form.readsNothing) Problem(tr("Así Keel no leería ningún aviso. Agrega una regla o elige una cuenta."))
        Muted(tr("Lo que hable de dinero y Keel no entienda queda en «Por revisar»."))
    }
}
