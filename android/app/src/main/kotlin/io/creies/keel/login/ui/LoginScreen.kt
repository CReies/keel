package io.creies.keel.login.ui

import android.os.Build
import android.provider.Settings
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.effects.Move
import io.creies.keel.core.design.effects.transitionOf
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.network.Address
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.readAddress
import io.creies.keel.session.LocalSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val PLAIN = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next, autoCorrectEnabled = false)

/** Where Keel is, and who gets in: with a password or, the first time, with the code of the invitation. */
@Composable
fun LoginScreen(onIn: () -> Unit) {
    val session = LocalSession.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf(session.address?.removePrefix("https://").orEmpty()) }
    var withCode by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    // What was written in the other form is not left behind.
    var password by remember(withCode) { mutableStateOf("") }
    var tried by remember(withCode) { mutableStateOf(false) }
    var error by remember(withCode) { mutableStateOf<String?>(null) }
    var isUnknown by remember(withCode) { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    var entering by remember { mutableStateOf(false) }
    var waiting by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { waiting = withContext(Dispatchers.IO) { session.waiting() } }
    ReportDrawnWhen { true }

    fun fail(why: String?) {
        error = why
        haptic.performHapticFeedback(HapticFeedbackType.Reject)
    }

    fun enter() {
        if (entering) return
        tried = true
        isUnknown = false
        val place = when (val read = readAddress(address)) {
            is Address.Valid -> read.url
            is Address.Wrong -> return fail(read.why)
        }
        if (withCode && code.isBlank()) return fail("Escribe tu código.")
        if (!withCode && name.isBlank()) return fail("Escribe tu usuario.")
        if (password.isEmpty()) return fail("Escribe tu contraseña.")
        // The field already says it.
        if (withCode && password.length < MIN_PASSWORD) return fail(null)
        entering = true
        error = null
        scope.launch {
            try {
                val phone = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL
                val entry = withContext(Dispatchers.IO) {
                    if (withCode) session.client.session.setUp(place, code.filterNot { it.isWhitespace() }, password, phone) else session.client.session.login(place, name.trim(), password, phone)
                }
                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                onIn()
                val greeting = if (withCode) "Para entrar otra vez, tu usuario es «${entry.person.name}»" else null
                // From here on there is another screen, and this one no longer exists.
                withContext(Dispatchers.IO) { session.enter(entry, greeting) }
            } catch (e: ApiError) {
                isUnknown = e.code == "wrong_password"
                fail(e.message)
            } finally {
                entering = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 40.dp),
        Arrangement.spacedBy(18.dp),
    ) {
        Text(if (withCode) "Crea tu contraseña" else "Keel", style = MaterialTheme.typography.displayLarge)
        if (waiting > 0) Muted(
            if (waiting == 1) "Hay 1 movimiento por enviar en este celular. Se envía cuando entre quien lo registró."
            else "Hay $waiting movimientos por enviar en este celular. Se envían cuando entre quien los registró.",
            Modifier.testTag("waiting"),
        )
        TextEntry(
            "Dirección de tu Keel", address, { address = it }, "address",
            help = "La misma con la que lo abres en el navegador.", placeholder = "keel.example.com",
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, autoCorrectEnabled = false),
        )
        val style = finish
        AnimatedContent(withCode, transitionSpec = { transitionOf(if (targetState) Move.Deeper else Move.Back, style) }, label = "form") { invited ->
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                if (invited) {
                    TextEntry("Código", code, { code = it }, "code", help = "Te lo da quien administra este Keel. Sirve una sola vez.", limit = 40, keyboard = PLAIN)
                    PasswordEntry("Contraseña", password, { password = it }, "password", visible, isNew = true, tried = tried, onGo = ::enter)
                } else {
                    TextEntry("Usuario", name, { name = it }, "user", limit = 40, keyboard = PLAIN.copy(keyboardType = KeyboardType.Text), fill = ContentType.Username)
                    PasswordEntry("Contraseña", password, { password = it }, "password", visible, onGo = ::enter)
                }
            }
        }
        Check("Mostrar la contraseña", visible) { visible = it }
        if (withCode) Muted("En Keel nadie más ve tus finanzas, pero quien administra el servidor puede leer sus archivos.")
        error?.let { Problem(it, Modifier.testTag("error")) }
        if (isUnknown) Muted("Tu usuario te lo dio quien administra este Keel. Si eres tú y no lo has cambiado, es «admin».")
        Action(if (entering) "Entrando…" else if (withCode) "Crear contraseña" else "Entrar", Modifier.fillMaxWidth().testTag("enter"), Look.Strong, !entering, ::enter)
        Action(if (withCode) "Ya tengo contraseña" else "Tengo un código", Modifier.fillMaxWidth().testTag("other-way"), Look.Quiet, !entering) { withCode = !withCode }
    }
}
