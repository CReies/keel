package io.creies.keel.session.form

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import io.creies.keel.core.network.json
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.server.Link
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer

/** What a model needs of the session to write in Keel. */
class Tools(val connection: StateFlow<Link>, val writer: Writer, val notices: Notices)

/** What a form shows: what is typed in it, what that means with what Keel knows, and how saving goes. */
@Immutable
data class FormState<F, R>(val form: F, val read: R, val attempt: Attempt, val isOnline: Boolean) {
    /** What is missing is told once it was tried. */
    fun said(e: String?) = attempt.said(e)
}

/** The model of a form. [F] is what is typed, that comes back even if Android closes the app, and [R] what it means. */
abstract class FormModel<F : Any, R>(private val tools: Tools, private val type: KSerializer<F>, draft: String?, first: () -> F) : ScreenModel() {
    protected val notices = tools.notices
    val submit = Submit(tools.writer)
    private val typed = MutableStateFlow(draft?.let { runCatching { json.decodeFromString(type, it) }.getOrNull() } ?: first())
    protected val form get() = typed.value
    private val current by lazy { MutableStateFlow(now()) }
    val state: StateFlow<FormState<F, R>> get() = current

    protected abstract fun read(form: F): R

    private fun now() = FormState(typed.value, read(typed.value), submit.state.value, tools.connection.value.online)

    /** At the end of the constructor of each one: from then on it shows what changes in these. */
    protected fun follow(vararg sources: Flow<*>) {
        for (source in listOf(typed, submit.state, tools.connection, *sources)) viewModelScope.launch { source.collect { current.value = now() } }
    }

    /** Something that is only asked while the screen is open. */
    protected fun <T> Flow<T>.whileOpen(): StateFlow<T?> = stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** It shows at once, and not through another flow: a field that waits for what was typed in it loses letters. */
    fun edit(change: F.() -> F) {
        typed.update(change)
        current.value = now()
    }

    /** What is learned while saving, that is not in the main thread. */
    protected fun note(change: F.() -> F) = typed.update(change)

    override fun draft() = json.encodeToString(type, typed.value)
}
