package io.creies.keel.bank.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.creies.keel.app.LocalGate
import io.creies.keel.bank.Listener
import io.creies.keel.bank.domain.names
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.Reading
import kotlinx.coroutines.launch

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
    val banks by session.device.banks.collectAsState()
    var allowed by remember { mutableStateOf(Listener.isAllowed(context)) }
    var told by remember { mutableStateOf(tells()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = Listener.isAllowed(context)
        told = tells()
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        told = yes
        if (!yes) session.notices.say(tr("Android no lo permitió. Actívalo en los ajustes de la app."))
    }
    fun leave(intent: Intent) {
        gate.isOutOnPurpose = true
        if (!context.open(intent)) session.notices.say(tr("Este celular no tiene esa pantalla. Busca «Acceso a notificaciones» en sus ajustes."))
    }
    fun turnOn() {
        session.device.setReads(true)
        if (allowed) session.scope.launch { runCatching { Listener.wake(context) } } else leave(Listener.settings(context))
    }
    if (allowed && reads) {
        Text(if (banks.any { it.reads }) tr("Activado: Keel lee los avisos de {value}.", "value" to banks.names()) else tr("Activado, pero no has elegido ninguna app."))
        Muted(tr("La primera vez de cada comercio te pregunta qué fue. Los que ya conoce los guarda solo y te cuenta."))
        if (!told) Text(tr("Para guardar solo necesita poder avisarte. Mientras tanto, te pregunta siempre."), fontWeight = Strong)
        if (!told) Action(tr("Permitir que me avise"), look = Look.Strong) {
            gate.isOutOnPurpose = true
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        Action(tr("Elegir bancos"), Modifier.testTag("choose-banks")) { navigator.open(Place.Banks) }
        Action(tr("Ver por revisar")) { navigator.open(Place.Notices) }
        Action(tr("Desactivar"), Modifier.testTag("stop-notices"), Look.Quiet) {
            session.device.setReads(false)
            session.notices.say(tr("Keel ya no lee los avisos"))
        }
    } else {
        Text(tr("Keel puede leer los avisos de {value} y registrar tus pagos. La primera vez de cada comercio te pregunta qué fue; después los guarda solo y te cuenta.", "value" to banks.names()))
        if (allowed) Muted(tr("Android ya le da el permiso a la app, pero contigo está apagado: no lee ninguno."))
        Muted(tr("Android solo sabe dar permiso para ver todas las notificaciones. Keel descarta sin leerlas las de las apps que no elegiste. Cuando le explicas un pago al Banker, a su proveedor le llegan el comercio, el monto, la fecha y la cuenta, o el texto del aviso si Keel no lo entendió."))
        Action(tr("Activar"), Modifier.testTag("allow-notices"), Look.Strong) { turnOn() }
        Action(tr("Elegir bancos"), Modifier.testTag("choose-banks")) { navigator.open(Place.Banks) }
        if (allowed) return Action(tr("Quitar el permiso en Android"), look = Look.Quiet) { leave(Listener.settings(context)) }
        Muted(tr("Si Android dice que es un ajuste restringido, abre la información de la app, toca los tres puntos de arriba, elige «Permitir ajustes restringidos» y vuelve a intentarlo."))
        Action(tr("Información de la app")) { leave(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())) }
    }
}
