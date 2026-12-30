package io.creies.keel.session.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Session

/** What a screen shows and does, without drawing it. */
abstract class ScreenModel : ViewModel() {
    /** What was typed, to have it back even if Android closes the app. Never a password, a key nor the PIN. */
    open fun draft(): String? = null
}

/** The models of the open screens of one session, that never go to the next one. Only from the main thread. */
class Screens {
    private val stores = HashMap<String, ViewModelStore>()
    private var isClosed = false

    fun of(entry: String) = if (isClosed) ViewModelStore() else stores.getOrPut(entry, ::ViewModelStore)

    /** The screens that are no longer open end here. With the app locked they still are. */
    fun keepOnly(entries: Set<String>) {
        val left = stores.keys - entries
        left.forEach { stores.remove(it)?.clear() }
    }

    fun clear() {
        isClosed = true
        keepOnly(emptySet())
    }
}

val LocalScreenStore = staticCompositionLocalOf<ViewModelStore> { error("without a screen") }

/** The model of this screen: the one it already had, or a new one with what was typed. */
@Composable
inline fun <reified M : ScreenModel> screenModel(noinline create: Session.(draft: String?) -> M): M {
    val session = LocalSession.current
    val store = LocalScreenStore.current
    val obtain = { draft: String? ->
        ViewModelProvider.create(store, viewModelFactory { initializer { session.create(draft) } })[M::class]
    }
    return rememberSaveable(store, saver = Saver<M, String>(save = { it.draft() }, restore = { obtain(it) })) { obtain(null) }
}
