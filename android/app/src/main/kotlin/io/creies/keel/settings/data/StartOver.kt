package io.creies.keel.settings.data

import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.transactions.data.QueuedFile
import io.creies.keel.transactions.domain.Queued
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Also checked under the queue lock, just before sending the request. */
fun startOverBlock(online: Boolean, entries: List<Queued>, files: List<QueuedFile>): String? = when {
    entries.isNotEmpty() || files.isNotEmpty() -> tr("Antes de empezar de cero, envía o descarta los movimientos y adjuntos pendientes.")
    !online -> tr("Para empezar de cero necesitas conexión con Keel.")
    else -> null
}

/** Only a successful response allows the phone to drop what was saved. */
suspend fun startOverIfReady(online: Boolean, entries: List<Queued>, files: List<QueuedFile>, send: suspend () -> Unit, onSuccess: () -> Unit) {
    val blocked = startOverBlock(online, entries, files)
    if (blocked != null) throw ApiError("start_over_blocked", blocked)
    send()
    onSuccess()
}

/** Each button accepts only its own step. Two taps on Continue cannot submit. */
class StartOver(private val submit: () -> Unit) {
    enum class Step { Closed, Explained, Sure, Removing }

    private val current = MutableStateFlow(Step.Closed)
    val step: StateFlow<Step> = current

    fun open() { current.compareAndSet(Step.Closed, Step.Explained) }
    fun proceed() { current.compareAndSet(Step.Explained, Step.Sure) }

    fun cancel() {
        current.compareAndSet(Step.Explained, Step.Closed)
        current.compareAndSet(Step.Sure, Step.Closed)
    }

    fun confirm() {
        if (current.compareAndSet(Step.Sure, Step.Removing)) submit()
    }

    fun failed() { current.compareAndSet(Step.Removing, Step.Closed) }
}
