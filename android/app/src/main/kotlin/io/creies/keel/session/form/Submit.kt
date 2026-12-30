package io.creies.keel.session.form

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** How saving a form is going. */
@Immutable
data class Attempt(val submitted: Boolean = false, val busy: Boolean = false, val error: String? = null) {
    /** What is missing is told once it was tried. */
    fun said(e: String?) = e.takeIf { submitted }
}

enum class Outcome { Refused, Saved }

/** What the model of a form does when saving: once at a time, and telling why not. Only from the main thread. */
class Submit(private val writer: Writer) {
    private val attempt = MutableStateFlow(Attempt())
    val state: StateFlow<Attempt> = attempt

    /** Told only to the screen that is there. */
    private val ended = MutableSharedFlow<Outcome>(extraBufferCapacity = 1)
    val outcomes: SharedFlow<Outcome> = ended
    private var tries = 0

    fun save(isReady: Boolean, f: suspend () -> Unit) {
        attempt.update { it.copy(submitted = true) }
        if (attempt.value.busy) return
        if (!isReady) {
            ended.tryEmit(Outcome.Refused)
            return
        }
        val current = ++tries
        attempt.value = Attempt(submitted = true, busy = true)
        writer.act(done = { why -> if (current == tries) end(why) }, f)
    }

    private fun end(why: String?) {
        attempt.value = Attempt(submitted = true, error = why)
        if (why == null) ended.tryEmit(Outcome.Saved)
    }

    /** The screen went away, as when the app locks. What was being saved goes on, but it does not close the form that comes back. */
    fun leave() {
        tries++
        attempt.value = Attempt()
    }
}

/** The phone says how it went, and the form ends if it was saved. */
@Composable
fun WhenSaved(submit: Submit, then: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(submit) {
        submit.outcomes.collect { how ->
            haptic.performHapticFeedback(if (how == Outcome.Saved) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
            if (how == Outcome.Saved) then()
        }
    }
    DisposableEffect(submit) { onDispose(submit::leave) }
}
