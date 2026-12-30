package io.creies.keel.session.form

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Session

/** Runs one thing at a time, with the phone saying how it went. */
class Doing(private val session: Session, private val haptic: HapticFeedback) {
    var busy by mutableStateOf(false)
        private set

    fun run(then: () -> Unit = {}, f: suspend () -> Unit) {
        busy = true
        session.writer.act(done = { why ->
            busy = false
            haptic.performHapticFeedback(if (why == null) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
            if (why == null) then()
        }, f)
    }
}

@Composable
fun rememberDoing(): Doing {
    val session = LocalSession.current
    val haptic = LocalHapticFeedback.current
    return remember { Doing(session, haptic) }
}

/** What every form does when saving: once at a time, telling why not, and leaving if it went well. */
class Saving(private val session: Session, private val feel: (HapticFeedbackType) -> Unit) {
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
        session.writer.act(done = { why ->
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
    val session = LocalSession.current
    val haptic = LocalHapticFeedback.current
    return remember { Saving(session, haptic::performHapticFeedback) }
}
