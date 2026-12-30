package io.creies.keel.login.ui

import io.creies.keel.core.language.tr
import io.creies.keel.people.data.Access
import io.creies.keel.people.data.SessionApi
import io.creies.keel.session.screen.ScreenModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

data class LoginState(val waiting: Int = 0, val entering: Boolean = false)

/** The credentials belong only to this attempt. They are never placed in the screen state or draft. */
class LoginViewModel(
    private val api: SessionApi,
    private val waiting: () -> Int,
    private val enter: (Access, String?) -> Unit,
) : ScreenModel() {
    private val current = MutableStateFlow(LoginState())
    val state: StateFlow<LoginState> = current

    suspend fun load() {
        val count = withContext(Dispatchers.IO) { waiting() }
        current.value = current.value.copy(waiting = count)
    }

    suspend fun login(address: String, name: String, invitation: String?, password: String, phone: String, accepted: () -> Unit) {
        if (current.value.entering) return
        current.value = current.value.copy(entering = true)
        try {
            val entry = withContext(Dispatchers.IO) {
                if (invitation != null) api.setUp(address, invitation.filterNot { it.isWhitespace() }, password, phone)
                else api.login(address, name.trim(), password, phone)
            }
            accepted()
            val greeting = if (invitation != null) tr("Para entrar otra vez, tu usuario es «{name}»", "name" to entry.person.name) else null
            // From here on there is another screen, and this one no longer exists.
            withContext(Dispatchers.IO) { enter(entry, greeting) }
        } finally {
            current.value = current.value.copy(entering = false)
        }
    }
}
