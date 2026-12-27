package io.creies.keel.bank.domain

import io.creies.keel.transactions.domain.TransactionInput
import kotlinx.serialization.Serializable

/** A notification of a bank that waits for the user. It is understood each time it is shown: a better reader also helps the old ones. */
@Serializable
data class Notice(
    /** The one Android gave it, with its moment: seeing it again does not repeat it. */
    val id: String,
    /** Of the future transaction: confirming it twice saves it once. */
    val transaction: String,
    /** With the rules it is read with. */
    @Serializable(with = KeptBankApp::class) val app: BankApp,
    val title: String,
    val text: String,
    /** In milliseconds. */
    val at: Long,
    /** Recorded or dismissed. It is remembered for a while, or it would come back while the bank keeps it on the screen. */
    val done: Boolean = false,
    /** What was recorded. Empty if it was dismissed. */
    val saved: TransactionInput? = null,
    /** Where it is being explained to the Banker. */
    val conversation: String? = null,
) {
    fun read(): Told = readNotice(app, title, text)
    val movement get() = (read() as? Told.Moved)?.movement
}

@Serializable
data class Desk(val notices: List<Notice> = emptyList(), val memory: Memory = Memory(), val unsent: MemoryChange = MemoryChange())
