package io.creies.keel.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import io.creies.keel.Keel
import io.creies.keel.LocalKeel
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.network.ApiError

/** What every form does when saving: once at a time, telling why not, and leaving if it went well. */
class Saving(private val keel: Keel, private val feel: (HapticFeedbackType) -> Unit) {
    var submitted by mutableStateOf(false)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    fun save(isReady: Boolean, then: () -> Unit, f: suspend () -> Unit) {
        submitted = true
        if (busy) return
        if (!isReady) return feel(HapticFeedbackType.Reject)
        busy = true
        error = null
        keel.act(done = { why ->
            busy = false
            error = why
            if (why == null) {
                feel(HapticFeedbackType.Confirm)
                then()
            }
        }, f)
    }

    /** What is missing is told once it was tried. */
    fun said(e: String?) = e.takeIf { submitted }
}

@Composable
fun rememberSaving(): Saving {
    val keel = LocalKeel.current
    val haptic = LocalHapticFeedback.current
    return remember { Saving(keel, haptic::performHapticFeedback) }
}

class Asked(val error: ApiError?, val retry: () -> Unit)

/** Asks when a screen opens and each time something may have changed. Meanwhile, what was kept is in sight. */
@Composable
fun rememberAsked(vararg keys: Any?, ask: suspend () -> Unit): Asked {
    val keel = LocalKeel.current
    val changes by keel.changes.collectAsState()
    val connection by keel.connection.collectAsState()
    var error by remember(*keys) { mutableStateOf<ApiError?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(*keys, changes, connection.online, tries) {
        if (!connection.online) return@LaunchedEffect
        try {
            ask()
            error = null
        } catch (e: ApiError) {
            keel.forgetIfClosed(e)
            error = e
        }
    }
    return Asked(error) { tries++ }
}

/** While there is nothing to show yet. */
@Composable
fun Unseen(asked: Asked) {
    val connection by LocalKeel.current.connection.collectAsState()
    when {
        !connection.online -> Empty("Se ve cuando haya conexión.")
        asked.error != null -> Empty(asked.error.message.orEmpty(), action = "Reintentar", onClick = asked.retry)
        else -> Loading()
    }
}
