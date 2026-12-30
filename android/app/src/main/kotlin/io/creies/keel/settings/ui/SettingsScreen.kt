package io.creies.keel.settings.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.creies.keel.BuildConfig
import io.creies.keel.bank.ui.BankSettings
import io.creies.keel.companion.ui.CompanySettings
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Part
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Way
import io.creies.keel.core.design.components.ends
import io.creies.keel.core.format.here
import io.creies.keel.core.format.inside
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.login.ui.ChangePin
import io.creies.keel.login.ui.askFingerprint
import io.creies.keel.login.ui.hasFingerprint
import io.creies.keel.look.domain.worn
import io.creies.keel.look.ui.LookSettings
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.people.ui.AccountSettings
import io.creies.keel.plugins.ui.PluginSettings
import io.creies.keel.region.domain.summaryOf
import io.creies.keel.schedules.ReminderSettings
import io.creies.keel.session.LocalSession
import io.creies.keel.session.server.mismatch
import io.creies.keel.settings.domain.RELEASES
import io.creies.keel.settings.domain.SPONSORS
import io.creies.keel.settings.domain.SettingsPart
import io.creies.keel.transactions.data.exportPath
import io.creies.keel.transactions.domain.Filter

private fun iconOf(part: SettingsPart): ImageVector = when (part) {
    SettingsPart.Account -> Icons.User
    SettingsPart.Look -> Icons.Contrast
    SettingsPart.Money -> Pictures.Tag
    SettingsPart.Banker -> Pictures.Chat
    SettingsPart.Alerts -> Pictures.Bell
    SettingsPart.Data -> Icons.Disks
    SettingsPart.Plugins -> Icons.Plug
    SettingsPart.System -> Icons.Server
}

/** A short list: each one opens its own screen. */
@Composable
fun SettingsScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val mode by session.device.theme.collectAsState()
    val look by session.wardrobe.look.collectAsState()
    val person by session.person.collectAsState()
    val context = LocalContext.current
    fun about(part: SettingsPart) = when (part) {
        SettingsPart.Account -> person?.name ?: tr("Usuario, contraseña y sesiones")
        SettingsPart.Look -> tr("Tema {name}, modo {value}, montos y widget", "name" to look.worn.name, "value" to mode.label.inside())
        SettingsPart.Money -> tr("Categorías, país y moneda, y lo aprendido de tus bancos")
        SettingsPart.Banker -> tr("Proveedor, tope, conversaciones, Discord y Telegram")
        SettingsPart.Alerts -> tr("Avisos del banco, recordatorios, PIN y huella")
        SettingsPart.Data -> tr("Importar, exportar y copias")
        SettingsPart.Plugins -> tr("Extractos y precios que Keel sabe leer")
        SettingsPart.System -> if (person?.admin == true) tr("Usuarios y versión") else tr("Versión")
    }
    Header(tr("Ajustes"), onBack = navigator::back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).ends(32.dp)) {
        SettingsPart.entries.filter { it != SettingsPart.Plugins || person?.admin == true }.forEach { part ->
            Way(part.label, about(part), iconOf(part), "settings-${part.name}") { navigator.open(Place.SettingsPage(part)) }
        }
        SupportButton { context.startActivity(Intent(Intent.ACTION_VIEW, SPONSORS.toUri())) }
    }
}

@Composable
fun SettingsPageScreen(part: SettingsPart) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    var proving by rememberSaveable { mutableStateOf<Proof?>(null) }
    proving?.let { proof ->
        val close = { proving = null }
        return ChangePin(remove = proof == Proof.Remove, onClose = close) {
            close()
            session.notices.say(if (proof == Proof.Remove) tr("Keel ya no pide PIN") else tr("PIN cambiado"))
        }
    }
    Header(part.label, onBack = navigator::back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).ends(32.dp), Arrangement.spacedBy(28.dp)) {
        when (part) {
            SettingsPart.Account -> AccountSettings()
            SettingsPart.Look -> LookSettings()
            SettingsPart.Money -> MoneySettings()
            SettingsPart.Banker -> BankerWays()
            SettingsPart.Alerts -> {
                Part(tr("Avisos del banco")) { BankSettings() }
                Part(tr("Pagos que vencen")) { ReminderSettings() }
                Part(tr("Abrir la app")) { LockSettings { proving = it } }
            }
            SettingsPart.Data -> DataSettings()
            SettingsPart.Plugins -> PluginSettings()
            SettingsPart.System -> SystemSettings()
        }
    }
}

@Composable
private fun MoneySettings() {
    val navigator = LocalNavigator.current
    Column {
        Way(tr("Categorías"), tr("Agrega, ordena y archiva"), Pictures.Tag, "categories") { navigator.open(Place.Categories) }
        Way(tr("País y moneda"), summaryOf(here.region), Pictures.Place, "region") { navigator.open(Place.EditRegion(now())) }
        Way(tr("Lo aprendido de tus bancos"), tr("Qué es cada comercio y cuáles se guardan solos"), Pictures.Receipt, "learned") { navigator.open(Place.Learned) }
    }
}

@Composable
private fun BankerWays() {
    val navigator = LocalNavigator.current
    Column {
        Way(tr("Proveedor, clave y tope"), tr("El asistente que registra lo que le cuentas, y cuánto tiempo guarda tus conversaciones"), Pictures.Chat, "banker-settings") { navigator.open(Place.SetUpBanker(now())) }
        Way("Discord", tr("Háblale por mensaje privado"), Pictures.People, "discord") { navigator.open(Place.Discord) }
        Way("Telegram", tr("Háblale por mensaje privado"), Pictures.People, "telegram") { navigator.open(Place.Telegram) }
    }
    CompanySettings()
}

private enum class Proof { Remove, Change }

@Composable
private fun LockSettings(onProve: (Proof) -> Unit) {
    val session = LocalSession.current
    val context = LocalContext.current
    val asks by session.device.asksToOpen.collectAsState()
    val fingerprint by session.device.fingerprint.collectAsState()
    val readable = remember { hasFingerprint(context) }
    Check(tr("Pedir PIN al abrir"), asks, Modifier.testTag("asks-pin")) { if (it) session.device.setAsksToOpen(true) else onProve(Proof.Remove) }
    if (!asks) return
    if (readable) {
        Check(tr("Abrir también con huella o rostro"), fingerprint) { on ->
            if (on) askFingerprint(context, tr("Usar huella o rostro"), tr("Cancelar")) { session.device.setFingerprint(true) } else session.device.setFingerprint(false)
        }
    } else Muted(tr("Para abrir también con huella o rostro, regístralos primero en los ajustes de Android."))
    Action(tr("Cambiar PIN")) { onProve(Proof.Change) }
}

@Composable
private fun DataSettings() {
    val navigator = LocalNavigator.current
    val export = rememberDownload("text/csv", tr("Movimientos exportados"))
    Column {
        Way(tr("Importar"), tr("Extractos en PDF, el CSV de un banco u otra app"), Pictures.Import, "import") { navigator.open(Place.Import) }
        Way(tr("Exportar movimientos"), tr("Todos, en un CSV para Excel. Para una parte, usa los filtros de Movimientos"), Pictures.Export, "export") { export("keel-${today()}.csv", exportPath(Filter())) }
        Way(tr("Copias de seguridad"), tr("Cada día y antes de importar"), Pictures.Shield, "backups") { navigator.open(Place.Backups) }
    }
    StartOverSettings()
}

@Composable
private fun SystemSettings() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val person by session.person.collectAsState()
    val server by session.sync.server.collectAsState()
    fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    if (person?.admin == true) Way(tr("Usuarios"), tr("Invita, desactiva y da códigos nuevos"), Pictures.People, "users") { navigator.open(Place.Users) }
    Part(tr("Tu Keel")) {
        Text(session.address.orEmpty())
        Action(tr("Abrir la web")) { open(session.address.orEmpty()) }
    }
    Part(tr("Versión")) {
        Muted(if (server == null) "App ${BuildConfig.VERSION_NAME}" else tr("App {version}, servidor {server}", "version" to BuildConfig.VERSION_NAME, "server" to server))
        mismatch(BuildConfig.KEEL_VERSION, server)?.let { Text(it) }
        Action(tr("Ver versiones publicadas")) { open(RELEASES) }
    }
    About(::open)
}
