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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.Address
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.readAddress
import io.creies.keel.language.ui.PhoneLanguage
import io.creies.keel.session.LocalSession
import io.creies.keel.session.screen.screenModel
import kotlinx.coroutines.launch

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
    val model = screenModel { LoginViewModel(client.session, this::waiting, this::enter) }
    val (waiting, entering) = model.state.collectAsState().value
    LaunchedEffect(model) { model.load() }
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
        if (withCode && code.isBlank()) return fail(tr("Escribe tu código."))
        if (!withCode && name.isBlank()) return fail(tr("Escribe tu usuario."))
        if (password.isEmpty()) return fail(tr("Escribe tu contraseña."))
        // The field already says it.
        if (withCode && password.length < MIN_PASSWORD) return fail(null)
        error = null
        scope.launch {
            try {
                val phone = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) ?: Build.MODEL
                model.login(place, name, code.takeIf { withCode }, password, phone) {
                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                    onIn()
                }
            } catch (e: ApiError) {
                isUnknown = e.code == "wrong_password"
                fail(e.message)
            }
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 40.dp),
        Arrangement.spacedBy(18.dp),
    ) {
        Text(if (withCode) tr("Crea tu contraseña") else "Keel", style = MaterialTheme.typography.displayLarge)
        if (waiting > 0) Muted(
            if (waiting == 1) tr("Hay 1 movimiento por enviar en este celular. Se envía cuando entre quien lo registró.")
            else tr("Hay {waiting} movimientos por enviar en este celular. Se envían cuando entre quien los registró.", "waiting" to waiting),
            Modifier.testTag("waiting"),
        )
        TextEntry(
            tr("Dirección de tu Keel"), address, { address = it }, "address",
            help = tr("La misma con la que lo abres en el navegador."), placeholder = "keel.example.com",
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, autoCorrectEnabled = false),
        )
        val style = finish
        AnimatedContent(withCode, transitionSpec = { transitionOf(if (targetState) Move.Deeper else Move.Back, style) }, label = "form") { invited ->
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                if (invited) {
                    TextEntry(tr("Código"), code, { code = it }, "code", help = tr("Te lo da quien administra este Keel. Sirve una sola vez."), limit = 40, keyboard = PLAIN)
                    PasswordEntry(tr("Contraseña"), password, { password = it }, "password", visible, isNew = true, tried = tried, onGo = ::enter)
                } else {
                    TextEntry(tr("Usuario"), name, { name = it }, "user", limit = 40, keyboard = PLAIN.copy(keyboardType = KeyboardType.Text), fill = ContentType.Username)
                    PasswordEntry(tr("Contraseña"), password, { password = it }, "password", visible, onGo = ::enter)
                }
            }
        }
        Check(tr("Mostrar la contraseña"), visible) { visible = it }
        if (withCode) Muted(tr("En Keel nadie más ve tus finanzas, pero quien administra el servidor puede leer sus archivos."))
        error?.let { Problem(it, Modifier.testTag("error")) }
        if (isUnknown) Muted(tr("Tu usuario te lo dio quien administra este Keel. Si eres tú y no lo has cambiado, es «admin»."))
        Action(if (entering) tr("Entrando…") else if (withCode) tr("Crear contraseña") else tr("Entrar"), Modifier.fillMaxWidth().testTag("enter"), Look.Strong, !entering, ::enter)
        Action(if (withCode) tr("Ya tengo contraseña") else tr("Tengo un código"), Modifier.fillMaxWidth().testTag("other-way"), Look.Quiet, !entering) { withCode = !withCode }
        PhoneLanguage()
    }
}
