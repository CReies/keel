package io.creies.keel.session.form

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.Tasks
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** The task that ends with what a page is about. */
const val DELETE = "delete"

/** What a page is doing now. */
@Immutable
data class PageState(val busy: Set<String>, val isOnline: Boolean) {
    /** Whether it can be done: there is a connection and none of [tasks] is on its way. */
    fun can(vararg tasks: String) = isOnline && tasks.none { it in busy }
}

/** The model of a page that changes something without a form. */
abstract class PageModel(tools: Tools) : ScreenModel() {
    protected val notices = tools.notices
    val tasks = Tasks(tools.writer)
    val state: StateFlow<PageState> = combine(tasks.busy, tools.connection) { busy, link -> PageState(busy, link.online) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PageState(tasks.busy.value, tools.connection.value.online))
}
