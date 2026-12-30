package io.creies.keel.session.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import io.creies.keel.session.form.Writer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** What a page does without a form: several things at a time, but each one once. Only from the main thread. */
class Tasks(private val writer: Writer) {
    class Ended(val task: String, val isDone: Boolean)

    private val running = MutableStateFlow(emptySet<String>())
    val busy: StateFlow<Set<String>> = running

    /** Told only to the screen that is there. */
    private val ended = MutableSharedFlow<Ended>(extraBufferCapacity = 8)
    val ends: SharedFlow<Ended> = ended
    private var visit = 0

    fun run(task: String, f: suspend () -> Unit) {
        if (task in running.value) return
        running.update { it + task }
        val current = visit
        writer.act(done = { why -> if (current == visit) end(task, why) }, f)
    }

    private fun end(task: String, why: String?) {
        running.update { it - task }
        ended.tryEmit(Ended(task, isDone = why == null))
    }

    /** The screen went away. What was being done goes on. */
    fun leave() {
        visit++
        running.value = emptySet()
    }
}

/** The phone says how each thing went. */
@Composable
fun WhenEnded(tasks: Tasks, then: (task: String) -> Unit = {}) {
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(tasks) {
        tasks.ends.collect { e ->
            haptic.performHapticFeedback(if (e.isDone) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
            if (e.isDone) then(e.task)
        }
    }
    DisposableEffect(tasks) { onDispose(tasks::leave) }
}
