package io.creies.keel.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.Place
import io.creies.keel.api.Filter
import io.creies.keel.api.exportPath
import io.creies.keel.bank.BankSettings
import io.creies.keel.lastColdStart
import io.creies.keel.login.ChangePin
import io.creies.keel.login.askFingerprint
import io.creies.keel.login.hasFingerprint
import io.creies.keel.mismatch
import io.creies.keel.now
import io.creies.keel.schedules.ReminderSettings
import io.creies.keel.shared.Action
import io.creies.keel.shared.Badge
import io.creies.keel.shared.Check
import io.creies.keel.shared.Edge
import io.creies.keel.shared.Header
import io.creies.keel.shared.Icons
import io.creies.keel.shared.LineRow
import io.creies.keel.shared.LocalHidden
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Pictures
import io.creies.keel.shared.Segment
import io.creies.keel.shared.ThemeChoice
import io.creies.keel.shared.Title
import io.creies.keel.shared.palette
import io.creies.keel.shared.today
import kotlinx.serialization.Serializable

const val RELEASES = "https://github.com/CReies/keel/releases/latest"

/** The settings, by what they are about. The same ones as the web, and those of the phone. */
@Serializable
enum class SettingsPart(val label: String) {
    Account("Mi cuenta"), Look("Apariencia"), Money("Finanzas"), Banker("Banker"), Alerts("Avisos y seguridad"), Data("Datos"), System("Sistema")
}

private fun iconOf(part: SettingsPart): ImageVector = when (part) {
    SettingsPart.Account -> Icons.User
    SettingsPart.Look -> Icons.Contrast
    SettingsPart.Money -> Pictures.Tag
    SettingsPart.Banker -> Pictures.Chat
    SettingsPart.Alerts -> Pictures.Bell
    SettingsPart.Data -> Icons.Disks
    SettingsPart.System -> Icons.Server
}

/** A short list: each one opens its own screen. */
@Composable
fun SettingsScreen() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val theme by keel.device.theme.collectAsState()
    val person by keel.person.collectAsState()
    fun about(part: SettingsPart) = when (part) {
        SettingsPart.Account -> person?.name ?: "Usuario, contraseña y sesiones"
        SettingsPart.Look -> "Tema ${theme.label.lowercase()}, montos y widget"
        SettingsPart.Money -> "Categorías y lo aprendido de tus bancos"
        SettingsPart.Banker -> "Proveedor, tope, conversaciones y Discord"
        SettingsPart.Alerts -> "Avisos del banco, recordatorios, PIN y huella"
        SettingsPart.Data -> "Importar, exportar y copias"
        SettingsPart.System -> if (person?.admin == true) "Usuarios, versión y tiempos" else "Versión y tiempos"
    }
    Header("Ajustes", onBack = navigator::back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
        SettingsPart.entries.forEach { part ->
            Way(part.label, about(part), iconOf(part), "settings-${part.name}") { navigator.open(Place.SettingsPage(part)) }
        }
    }
}

@Composable
fun SettingsPageScreen(part: SettingsPart) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    var proving by rememberSaveable { mutableStateOf<Proof?>(null) }
    proving?.let { proof ->
        val close = { proving = null }
        return ChangePin(remove = proof == Proof.Remove, onClose = close) {
            close()
            keel.notify(if (proof == Proof.Remove) "Keel ya no pide PIN" else "PIN cambiado")
        }
    }
    Header(part.label, onBack = navigator::back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp), Arrangement.spacedBy(28.dp)) {
        when (part) {
            SettingsPart.Account -> AccountSettings()
            SettingsPart.Look -> LookSettings()
            SettingsPart.Money -> MoneySettings()
            SettingsPart.Banker -> BankerWays()
            SettingsPart.Alerts -> {
                Part("Avisos del banco") { BankSettings() }
                Part("Pagos que vencen") { ReminderSettings() }
                Part("Abrir la app") { LockSettings { proving = it } }
            }
            SettingsPart.Data -> DataSettings()
            SettingsPart.System -> SystemSettings()
        }
    }
}

@Composable
private fun LookSettings() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val theme by keel.device.theme.collectAsState()
    Part("Tema") { Segment(ThemeChoice.entries.map { it to it.label }, theme, keel.device::setTheme) }
    Part("Montos") { Check("Ocultar los montos", LocalHidden.current, onChange = keel.device::hide) }
    Way("Widget", "Registra desde la pantalla de inicio. Elige su estilo", Pictures.Phone, "widget") { navigator.open(Place.WidgetStyles) }
}

@Composable
private fun MoneySettings() {
    val navigator = LocalNavigator.current
    Column {
        Way("Categorías", "Agrega, ordena y archiva", Pictures.Tag, "categories") { navigator.open(Place.Categories) }
        Way("Lo aprendido de tus bancos", "Qué es cada comercio y cuáles se guardan solos", Pictures.Receipt, "learned") { navigator.open(Place.Learned) }
    }
}

@Composable
private fun BankerWays() {
    val navigator = LocalNavigator.current
    Column {
        Way("Proveedor, clave y tope", "El asistente que registra lo que le cuentas, y cuánto tiempo guarda tus conversaciones", Pictures.Chat, "banker-settings") { navigator.open(Place.SetUpBanker(now())) }
        Way("Discord", "Háblale por mensaje privado", Pictures.People, "discord") { navigator.open(Place.Discord) }
    }
}

private enum class Proof { Remove, Change }

@Composable
private fun LockSettings(onProve: (Proof) -> Unit) {
    val keel = LocalKeel.current
    val context = LocalContext.current
    val asks by keel.device.asksToOpen.collectAsState()
    val fingerprint by keel.device.fingerprint.collectAsState()
    val readable = remember { hasFingerprint(context) }
    Check("Pedir PIN al abrir", asks, Modifier.testTag("asks-pin")) { if (it) keel.device.setAsksToOpen(true) else onProve(Proof.Remove) }
    if (!asks) return
    if (readable) {
        Check("Abrir también con huella o rostro", fingerprint) { on ->
            if (on) askFingerprint(context, "Usar huella o rostro", "Cancelar") { keel.device.setFingerprint(true) } else keel.device.setFingerprint(false)
        }
    } else Muted("Para abrir también con huella o rostro, regístralos primero en los ajustes de Android.")
    Action("Cambiar PIN") { onProve(Proof.Change) }
}

@Composable
private fun DataSettings() {
    val navigator = LocalNavigator.current
    val export = rememberDownload("text/csv", "Movimientos exportados")
    Column {
        Way("Importar", "Extractos en PDF, el CSV de un banco u otra app", Pictures.Import, "import") { navigator.open(Place.Import) }
        Way("Exportar movimientos", "Todos, en un CSV para Excel. Para una parte, usa los filtros de Movimientos", Pictures.Export, "export") { export("keel-${today()}.csv", exportPath(Filter())) }
        Way("Copias de seguridad", "Cada día y antes de importar", Pictures.Shield, "backups") { navigator.open(Place.Backups) }
    }
}

/** `6,2 s` */
private fun seconds(millis: Long) = "${(millis + 50) / 1000},${(millis + 50) % 1000 / 100} s"

@Composable
private fun SystemSettings() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val person by keel.person.collectAsState()
    val recordedIn by keel.device.recordedIn.collectAsState()
    val server by keel.server.collectAsState()
    val start = remember { lastColdStart(context) }
    fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    if (person?.admin == true) Way("Usuarios", "Invita, desactiva y da códigos nuevos", Pictures.People, "users") { navigator.open(Place.Users) }
    Part("Tu Keel") {
        Text(keel.address.orEmpty())
        Action("Abrir la web") { open(keel.address.orEmpty()) }
    }
    Part("Versión") {
        Muted("App ${BuildConfig.VERSION_NAME}${server?.let { ", servidor $it" }.orEmpty()}")
        mismatch(BuildConfig.KEEL_VERSION, server)?.let { Text(it) }
        Action("Ver versiones publicadas") { open(RELEASES) }
    }
    Column {
        Part("Tiempos en este celular") {}
        LineRow(end = { Text(start?.let(::seconds) ?: "Sin medir") }) {
            Text("Abrir la app desde cero")
            Muted("La última vez. Meta: menos de 1 s")
        }
        LineRow(end = { Text(if (recordedIn > 0) seconds(recordedIn) else "Sin medir") }) {
            Text("Registrar un gasto")
            Muted("El último, hasta tocar Guardar. Meta: menos de 10 s")
        }
    }
}

@Composable
fun Part(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(10.dp)) {
        Title(title)
        content()
    }
}

@Composable
fun Way(name: String, text: String, icon: ImageVector, tag: String, onClick: () -> Unit) = LineRow(
    Modifier.testTag(tag), onClick = onClick, icon = { Badge(icon, palette.accent) }, end = { Icon(Pictures.Next, null, Modifier.size(20.dp), palette.muted) },
) {
    Text(name)
    Muted(text)
}
