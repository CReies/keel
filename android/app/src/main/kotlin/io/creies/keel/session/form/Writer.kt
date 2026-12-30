package io.creies.keel.session.form

import io.creies.keel.core.network.ApiError
import io.creies.keel.session.screen.Notices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Runs what writes in Keel. */
class Writer(private val scope: CoroutineScope, private val notices: Notices, private val onFailure: (ApiError) -> Unit, private val onDone: () -> Unit) {
    /** Runs something that writes, shows why if it fails and refreshes everything. Outlives the screen that asked for it. */
    fun act(done: (String?) -> Unit = {}, f: suspend () -> Unit) {
        scope.launch {
            val error = try {
                f()
                null
            } catch (e: ApiError) {
                onFailure(e)
                e.message
            }
            if (error != null) notices.say(error)
            launch(Dispatchers.Main) { done(error) }
            onDone()
        }
    }
}
