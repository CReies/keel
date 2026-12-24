package io.creies.keel.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.Place
import io.creies.keel.api.Filter
import io.creies.keel.api.exportPath
import io.creies.keel.bank.BankSettings
import io.creies.keel.canPlaceWidget
import io.creies.keel.lastColdStart
import io.creies.keel.login.ChangePin
import io.creies.keel.login.askFingerprint
import io.creies.keel.login.hasFingerprint
import io.creies.keel.mismatch
import io.creies.keel.now
import io.creies.keel.placeWidget
import io.creies.keel.schedules.ReminderSettings
import io.creies.keel.shared.Action
import io.creies.keel.shared.Badge
import io.creies.keel.shared.Check
import io.creies.keel.shared.Edge
import io.creies.keel.shared.Header
import io.creies.keel.shared.LineRow
import io.creies.keel.shared.LocalHidden
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Pictures
import io.creies.keel.shared.Problem
import io.creies.keel.shared.Segment
import io.creies.keel.shared.ThemeChoice
import io.creies.keel.shared.Title
import io.creies.keel.shared.palette
import io.creies.keel.shared.today

const val RELEASES = "https://github.com/CReies/keel/releases/latest"

/** `6,2 s` */
private fun seconds(millis: Long) = "${(millis + 50) / 1000},${(millis + 50) % 1000 / 100} s"

private enum class Proof { Remove, Change }

@Composable
fun SettingsScreen() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val theme by keel.device.theme.collectAsState()
    val asks by keel.device.asksToOpen.collectAsState()
    val recordedIn by keel.device.recordedIn.collectAsState()
    val server by keel.server.collectAsState()
    val queued by keel.outbox.list.collectAsState()
    val start = remember { lastColdStart(context) }
    val fingerprint by keel.device.fingerprint.collectAsState()
    val readable = remember { hasFingerprint(context) }
    var proving by rememberSaveable { mutableStateOf<Proof?>(null) }
    var leaving by remember { mutableStateOf(false) }
    fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))

    proving?.let { proof ->
        val close = { proving = null }
        return ChangePin(remove = proof == Proof.Remove, onClose = close) {
            close()
            keel.notify(if (proof == Proof.Remove) "Keel ya no pide PIN" else "PIN cambiado")
        }
    }
    Header("Ajustes", onBack = navigator::back)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp), Arrangement.spacedBy(28.dp)) {
        Part("Este celular") {
            Segment(ThemeChoice.entries.map { it to it.label }, theme, keel.device::setTheme)
            Check("Ocultar los montos", LocalHidden.current, onChange = keel.device::hide)
            Check("Pedir PIN al abrir", asks) { if (it) keel.device.setAsksToOpen(true) else proving = Proof.Remove }
            if (asks) {
                if (readable) {
                    Check("Abrir también con huella o rostro", fingerprint) { on ->
                        if (on) askFingerprint(context, "Usar huella o rostro", "Cancelar") { keel.device.setFingerprint(true) } else keel.device.setFingerprint(false)
                    }
                } else Muted("Para abrir también con huella o rostro, regístralos primero en los ajustes de Android.")
                Action("Cambiar PIN") { proving = Proof.Change }
            }
            if (remember { canPlaceWidget(context) }) {
                Muted("Con el widget registras desde la pantalla de inicio, sin buscar la app. No muestra tus saldos.")
                Action("Poner el widget", Modifier.testTag("place-widget")) { placeWidget(context) }
            }
        }
        Part("Pagos que vencen") { ReminderSettings() }
        Part("Avisos del banco") { BankSettings() }
        Column {
            Part("Tus datos") {}
            Way("Categorías", "Agrega, ordena y archiva", Pictures.Tag, "categories") { navigator.open(Place.Categories) }
            Way("Importar", "Extractos en PDF, el CSV de un banco u otra app", Pictures.Import, "import") { navigator.open(Place.Import) }
            val export = rememberDownload("text/csv", "Movimientos exportados")
            Way("Exportar movimientos", "Todos, en un CSV para Excel. Para una parte, usa los filtros de Movimientos", Pictures.Export, "export") { export("keel-${today()}.csv", exportPath(Filter())) }
            Way("Copias de seguridad", "Cada día y antes de importar", Pictures.Shield, "backups") { navigator.open(Place.Backups) }
        }
        Column {
            Part("Banker") {}
            Way("Proveedor, clave y tope", "El asistente que registra lo que le cuentas", Pictures.Chat, "banker-settings") { navigator.open(Place.SetUpBanker(now())) }
            Way("Discord", "Háblale por mensaje privado", Pictures.People, "discord") { navigator.open(Place.Discord) }
        }
        Part("Celulares con la app") { Devices() }
        Part("Tu Keel") {
            Text(keel.device.address.orEmpty())
            Action("Abrir la web") { open(keel.device.address.orEmpty()) }
            // Those discarded also count: they are still to be deleted there.
            if (queued.isNotEmpty()) Problem("Antes de cerrar sesión, envía o descarta lo que está por enviar en Movimientos.")
            Action(if (leaving) "Cerrando…" else "Cerrar sesión", Modifier.testTag("log-out"), enabled = queued.isEmpty() && !leaving) {
                leaving = true
                keel.act(done = { leaving = false }) { keel.logOut() }
            }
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
        Part("Versión") {
            Muted("App ${BuildConfig.VERSION_NAME}${server?.let { ", servidor $it" }.orEmpty()}")
            mismatch(BuildConfig.KEEL_VERSION, server)?.let { Text(it) }
            Action("Ver versiones publicadas") { open(RELEASES) }
        }
    }
}

@Composable
private fun Part(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(10.dp)) {
        Title(title)
        content()
    }
}

@Composable
private fun Way(name: String, text: String, icon: ImageVector, tag: String, onClick: () -> Unit) = LineRow(Modifier.testTag(tag), onClick = onClick, icon = { Badge(icon, palette.accent) }, end = {}) {
    Text(name)
    Muted(text)
}
