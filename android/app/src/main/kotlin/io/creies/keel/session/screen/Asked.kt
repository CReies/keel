package io.creies.keel.session.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.LocalSession

class Asked(val error: ApiError?, val retry: () -> Unit)

/** Asks when a screen opens and each time something may have changed. Meanwhile, what was kept is in sight. */
@Composable
fun rememberAsked(vararg keys: Any?, ask: suspend () -> Unit): Asked {
    val session = LocalSession.current
    val changes by session.sync.changes.collectAsState()
    val connection by session.connection.state.collectAsState()
    var error by remember(*keys) { mutableStateOf<ApiError?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(*keys, changes, connection.online, tries) {
        if (!connection.online) return@LaunchedEffect
        try {
            ask()
            error = null
        } catch (e: ApiError) {
            session.forgetIfClosed(e)
            error = e
        }
    }
    return Asked(error) { tries++ }
}

/** While there is nothing to show yet. */
@Composable
fun Unseen(asked: Asked) {
    val connection by LocalSession.current.connection.state.collectAsState()
    when {
        !connection.online -> Empty(tr("Se ve cuando haya conexión."))
        asked.error != null -> Empty(asked.error.message.orEmpty(), action = tr("Reintentar"), onClick = asked.retry)
        else -> Loading()
    }
}
