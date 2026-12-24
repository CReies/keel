package io.creies.keel.login

import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.creies.keel.LocalKeel
import io.creies.keel.api.Address
import io.creies.keel.api.ApiError
import io.creies.keel.api.readAddress
import io.creies.keel.shared.Action
import io.creies.keel.shared.Check
import io.creies.keel.shared.Edge
import io.creies.keel.shared.Look
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Problem
import io.creies.keel.shared.TextEntry
import io.creies.keel.shared.pluralize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The first time asks where Keel is. Afterwards, only the password. */
@Composable
fun LoginScreen(onIn: () -> Unit) {
    val keel = LocalKeel.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf(keel.device.address?.removePrefix("https://").orEmpty()) }
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var entering by remember { mutableStateOf(false) }
    val queued by keel.outbox.list.collectAsState()
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { keel.outbox.load() } }
    ReportDrawnWhen { true }

    fun enter() {
        if (entering) return
        val place = when (val read = readAddress(address)) {
            is Address.Valid -> read.url
            is Address.Wrong -> return run { error = read.why }
        }
        if (password.isEmpty()) return run { error = "Escribe tu contraseña." }
        entering = true
        error = null
        scope.launch {
            try {
                val phone = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL
                withContext(Dispatchers.IO) { keel.logIn(place, password, phone) }
                onIn()
            } catch (e: ApiError) {
                error = if (e.code == "password_not_set") "Ese Keel es nuevo. Ábrelo primero en el navegador para crear tu contraseña." else e.message
            } finally {
                entering = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 40.dp),
        Arrangement.spacedBy(18.dp),
    ) {
        Text("Keel", style = MaterialTheme.typography.displayLarge)
        if (queued.any { !it.discarded }) Muted("Tienes ${pluralize(queued.count { !it.discarded }, "movimiento")} por enviar en este celular. Se envían al entrar.")
        TextEntry(
            "Dirección de tu Keel", address, { address = it }, "address",
            help = "La misma con la que lo abres en el navegador.", placeholder = "keel.example.com",
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, autoCorrectEnabled = false),
        )
        TextEntry(
            "Contraseña", password, { password = it }, "password",
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go, autoCorrectEnabled = false),
            actions = KeyboardActions(onGo = { enter() }),
            look = if (visible) VisualTransformation.None else PasswordVisualTransformation(), fill = ContentType.Password,
        )
        Check("Mostrar la contraseña", visible) { visible = it }
        error?.let { Problem(it, Modifier.testTag("error")) }
        Action(if (entering) "Entrando…" else "Entrar", Modifier.fillMaxWidth().testTag("enter"), Look.Strong, !entering, ::enter)
    }
}

private const val ALLOWED = Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL

fun canLock(context: android.content.Context) =
    context.getSystemService(BiometricManager::class.java).canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS

/** Asks for the fingerprint, the face or the code of the phone. A phone without any of them has nothing to ask. */
@Composable
fun LockScreen(onOpen: () -> Unit) {
    val context = LocalContext.current
    var waiting by remember { mutableStateOf(false) }
    ReportDrawnWhen { true }

    fun ask() {
        if (waiting) return
        if (!canLock(context)) return onOpen()
        waiting = true
        BiometricPrompt.Builder(context)
            .setTitle("Abrir Keel")
            .setAllowedAuthenticators(ALLOWED)
            .setConfirmationRequired(false)
            .build()
            .authenticate(
                CancellationSignal(), context.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOpen()
                    override fun onAuthenticationError(code: Int, text: CharSequence) {
                        waiting = false
                    }
                },
            )
    }
    LaunchedEffect(Unit) { ask() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = Edge, vertical = 40.dp), Arrangement.spacedBy(18.dp)) {
        Text("Keel", style = MaterialTheme.typography.displayLarge)
        if (!waiting) Action("Abrir con huella o código", Modifier.fillMaxWidth().testTag("unlock"), Look.Strong) { ask() }
    }
}
