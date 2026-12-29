package io.creies.keel.login.ui

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.activity.compose.BackHandler
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.language.tr
import io.creies.keel.session.LocalSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PHONE = Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
private const val DIGITS = 4

/** With this many tries left, it says so. */
private const val WARNS = 5

private fun can(context: Context, what: Int) = context.getSystemService(BiometricManager::class.java).canAuthenticate(what) == BiometricManager.BIOMETRIC_SUCCESS

/** There is a fingerprint or a face registered in the phone. */
fun hasFingerprint(context: Context) = can(context, Authenticators.BIOMETRIC_WEAK)

private fun answer(onError: () -> Unit, onOk: () -> Unit) = object : BiometricPrompt.AuthenticationCallback() {
    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
    override fun onAuthenticationError(code: Int, text: CharSequence) = onError()
}

fun askFingerprint(context: Context, title: String, otherwise: String, onOk: () -> Unit) =
    BiometricPrompt.Builder(context)
        .setTitle(title)
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK)
        .setNegativeButton(otherwise, context.mainExecutor) { _, _ -> }
        .setConfirmationRequired(false)
        .build()
        .authenticate(CancellationSignal(), context.mainExecutor, answer({}, onOk))

/**
 * Before there was a PIN, Keel asked for the fingerprint or the code of the phone. Whoever comes from that version
 * proves it once more that way: otherwise anyone could choose the PIN.
 */
@Composable
fun PhoneLock(onOpen: () -> Unit) {
    val context = LocalContext.current
    var waiting by remember { mutableStateOf(false) }
    ReportDrawnWhen { true }

    fun ask() {
        if (waiting) return
        if (!can(context, PHONE)) return onOpen()
        waiting = true
        BiometricPrompt.Builder(context)
            .setTitle(tr("Abrir Keel"))
            .setAllowedAuthenticators(PHONE)
            .setConfirmationRequired(false)
            .build()
            .authenticate(CancellationSignal(), context.mainExecutor, answer({ waiting = false }, onOpen))
    }
    LaunchedEffect(Unit) { ask() }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = Edge, vertical = 40.dp), Arrangement.spacedBy(18.dp)) {
        Text("Keel", style = MaterialTheme.typography.displayLarge)
        if (!waiting) Action(tr("Abrir con huella o código"), Modifier.fillMaxWidth().testTag("unlock"), Look.Strong) { ask() }
    }
}

/** Asks for the PIN and, for whoever wants it, also for the fingerprint. */
@Composable
fun PinLock(onOpen: () -> Unit) {
    val session = LocalSession.current
    val context = LocalContext.current
    val wanted by session.device.fingerprint.collectAsState()
    val fingerprint = remember(wanted) { wanted && hasFingerprint(context) }
    var forgot by remember { mutableStateOf(false) }
    ReportDrawnWhen { true }
    fun ask() = askFingerprint(context, tr("Abrir Keel"), tr("Usar PIN"), onOpen)
    LaunchedEffect(Unit) { if (fingerprint) ask() }
    CurrentPin(tr("Escribe tu PIN"), if (fingerprint) ::ask else null, onOpen) {
        Action(tr("Olvidé mi PIN"), look = Look.Quiet) { forgot = true }
    }
    if (forgot) {
        AlertDialog(
            onDismissRequest = { forgot = false },
            title = { Text(tr("Entrar con tu contraseña")) },
            text = { Text(tr("Se cierra la sesión en este celular. Entras con tu usuario y tu contraseña de Keel, y creas otro PIN. Lo que está por enviar te espera aquí.")) },
            confirmButton = { Action(tr("Cerrar sesión"), look = Look.Danger) { session.scope.launch { session.leave() } } },
            dismissButton = { Action(tr("Volver"), look = Look.Quiet) { forgot = false } },
        )
    }
}

/** Checks the PIN there is. With too many mistakes, only the password lets in. */
@Composable
private fun CurrentPin(title: String, onFingerprint: (() -> Unit)?, onOk: () -> Unit, footer: @Composable () -> Unit) {
    val session = LocalSession.current
    val scope = rememberCoroutineScope()
    var tries by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    PinPad(title, null, problem, tries, onFingerprint, footer) { pin ->
        scope.launch {
            val left = withContext(Dispatchers.IO) { session.device.checkPin(pin) } ?: return@launch onOk()
            if (left == 0) session.scope.launch { session.leave() }
            problem = if (left > WARNS) tr("Ese no es.") else tr("Ese no es. Intentos que te quedan antes de cerrar la sesión: {count}.", "count" to left)
            tries++
        }
    }
}

/** Twice, so a slip does not leave anyone out. */
@Composable
private fun ChosenPin(title: String, onDone: () -> Unit, footer: @Composable () -> Unit) {
    val session = LocalSession.current
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<String?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var problem by remember { mutableStateOf<String?>(null) }
    PinPad(
        if (first == null) title else tr("Repite el PIN"),
        if (first == null) tr("Cuatro números, solo para abrir Keel en este celular.") else null,
        problem, tries, null, footer,
    ) { pin ->
        when (first) {
            null -> {
                first = pin
                problem = null
            }
            pin -> scope.launch {
                withContext(Dispatchers.IO) { session.device.setPin(pin) }
                onDone()
            }
            else -> {
                first = null
                problem = tr("No coinciden. Empieza de nuevo.")
            }
        }
        tries++
    }
}

/** Right after logging in. The fingerprint is offered later, in the settings. */
@Composable
fun NewPin(onSkip: () -> Unit) {
    ReportDrawnWhen { true }
    ChosenPin(tr("Crea un PIN"), onDone = {}) { Action(tr("Ahora no"), look = Look.Quiet, onClick = onSkip) }
}

/** From the settings, always with the current one first. */
@Composable
fun ChangePin(remove: Boolean, onClose: () -> Unit, onDone: () -> Unit) {
    val session = LocalSession.current
    var proved by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    val cancel = @Composable { Action(tr("Cancelar"), look = Look.Quiet, onClick = onClose) }
    if (proved) return ChosenPin(tr("Escribe el PIN nuevo"), onDone, cancel)
    CurrentPin(tr("Escribe tu PIN actual"), null, {
        if (remove) {
            session.device.setAsksToOpen(false)
            session.device.clearPin()
            onDone()
        } else proved = true
    }, cancel)
}

/** `attempt` changes when what was typed was already used: it starts again and, with a problem, it shakes. */
@Composable
private fun PinPad(title: String, help: String?, problem: String?, attempt: Int, onFingerprint: (() -> Unit)?, footer: @Composable () -> Unit, onFull: (String) -> Unit) {
    val p = palette
    val haptic = LocalHapticFeedback.current
    var typed by remember(attempt) { mutableStateOf("") }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(attempt) {
        if (problem == null) return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.Reject)
        shake.animateTo(0f, keyframes {
            durationMillis = 360
            -14f at 60
            12f at 130
            -8f at 200
            5f at 270
        })
    }
    fun press(digit: Int) {
        if (typed.length == DIGITS) return
        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
        typed += digit
        if (typed.length == DIGITS) onFull(typed)
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 32.dp),
        Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Text(title, Modifier.testTag("pin-title"), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Column(Modifier.heightIn(min = 44.dp).semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
            if (problem != null) Problem(problem, Modifier.testTag("pin-problem")) else if (help != null) Muted(help)
        }
        Row(
            Modifier.padding(bottom = 12.dp).graphicsLayer { translationX = shake.value.dp.toPx() }
                .clearAndSetSemantics { contentDescription = tr("{count} de {DIGITS} números", "count" to typed.length, "DIGITS" to DIGITS) },
            Arrangement.spacedBy(20.dp),
        ) {
            repeat(DIGITS) { i ->
                val on = i < typed.length
                val color by animateColorAsState(if (on) p.accent else p.accent.copy(alpha = 0f), label = "dot")
                val scale by animateFloatAsState(if (on) 1f else 0.8f, spring(Spring.DampingRatioMediumBouncy), label = "size")
                Box(Modifier.size(18.dp).graphicsLayer { scaleX = scale; scaleY = scale }.background(color, CircleShape).border(2.dp, if (on) p.accent else p.border, CircleShape))
            }
        }
        listOf(1..3, 4..6, 7..9).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) { row.forEach { Digit(it, ::press) } } }
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Side(Pictures.Fingerprint, tr("Usar huella o rostro"), onFingerprint)
            Digit(0, ::press)
            Side(Pictures.Erase, tr("Borrar"), if (typed.isEmpty()) null else ({ typed = typed.dropLast(1) }))
        }
        footer()
    }
}

@Composable
private fun Digit(n: Int, onPress: (Int) -> Unit) {
    Box(Modifier.size(74.dp).clip(CircleShape).background(palette.track).clickable(role = Role.Button) { onPress(n) }.testTag("digit-$n"), Alignment.Center) {
        Text("$n", style = MaterialTheme.typography.headlineSmall, fontSize = 28.sp)
    }
}

/** Without anything to do, it only keeps its place. */
@Composable
private fun Side(icon: ImageVector, label: String, onClick: (() -> Unit)?) {
    Box(Modifier.size(74.dp).clip(CircleShape).then(if (onClick == null) Modifier else Modifier.clickable(onClickLabel = label, role = Role.Button, onClick = onClick)), Alignment.Center) {
        if (onClick != null) Icon(icon, label, Modifier.size(28.dp), palette.ink)
    }
}
