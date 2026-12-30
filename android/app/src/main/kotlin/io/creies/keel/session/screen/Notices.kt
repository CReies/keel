package io.creies.keel.session.screen

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** A line at the bottom of the screen, with a way back if there is one. */
class Said(val text: String, val undo: (suspend () -> Unit)? = null, /** How many eggs were found: only the dots are shown. */ val found: Int? = null)

/** What is told at the bottom of the screen, whatever screen is there. */
class Notices(/** Told once, on the first screen. */ var greeting: String?) {
    private val said = MutableSharedFlow<Said>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val all: SharedFlow<Said> = said

    fun say(text: String, undo: (suspend () -> Unit)? = null) = said.tryEmit(Said(text, undo))

    fun found(eggs: Int) = said.tryEmit(Said("", found = eggs))
}
