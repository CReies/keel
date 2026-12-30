package io.creies.keel.people.ui

import androidx.compose.runtime.Composable
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.people.data.PeopleApi
import io.creies.keel.people.domain.Device
import io.creies.keel.people.domain.Person
import io.creies.keel.people.domain.User
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.screenModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class UsersViewModel(private val api: PeopleApi, private val notices: Notices) : ScreenModel() {
    private val users = MutableStateFlow<List<User>?>(null)
    val state: StateFlow<List<User>?> = users

    suspend fun load(id: String? = null) {
        val answer = api.users()
        if (id != null && answer.none { it.id == id }) throw ApiError(ErrorDetail("user_not_found"))
        users.value = answer
    }

    /** An invitation is shown only once. It never enters the saved state or the user list. */
    suspend fun invite(name: String) = api.invite(name.trim())
    suspend fun renew(user: User) = api.renewCode(user.id)

    suspend fun toggle(user: User) {
        users.value = api.setActive(user.id, !user.active)
        notices.say(if (user.active) tr("{name} ya no puede entrar", "name" to user.name) else tr("{name} puede entrar de nuevo", "name" to user.name))
    }
}

class AccountSettingsViewModel(private val api: PeopleApi, private val notices: Notices, private val know: (Person) -> Unit) : ScreenModel() {
    private val devices = MutableStateFlow<List<Device>?>(null)
    val state: StateFlow<List<Device>?> = devices

    suspend fun load() {
        devices.value = api.sessions()
    }

    suspend fun close(id: String) {
        devices.value = api.closeSession(id)
        notices.say(tr("Sesión cerrada"))
    }

    suspend fun rename(name: String) {
        val now = api.rename(name.trim())
        know(now)
        notices.say(tr("Ahora entras como «{name}»", "name" to now.name))
    }

    suspend fun changePassword(current: String, password: String) {
        try {
            api.changePassword(current, password)
        } catch (e: ApiError) {
            throw if (e.code == "wrong_password") ApiError(e.code, tr("Esa no es tu contraseña actual.")) else e
        }
        notices.say(tr("Contraseña cambiada"))
    }
}

@Composable
internal fun usersModel() = screenModel { UsersViewModel(client.people, notices) }

@Composable
internal fun accountSettingsModel() = screenModel { AccountSettingsViewModel(client.people, notices, this::know) }
