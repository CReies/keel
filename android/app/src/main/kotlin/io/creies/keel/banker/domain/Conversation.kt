package io.creies.keel.banker.domain

import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.importing.domain.Undone
import io.creies.keel.people.domain.User
import io.creies.keel.transactions.domain.FileView
import io.creies.keel.transactions.domain.TransactionInput
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// The assistant.

@Serializable
data class ConversationSummary(
    val id: String,
    val title: String,
    @SerialName("updated_at") val updatedAt: Long,
)

@Serializable
enum class ChatRole {
    @SerialName("user") User,
    @SerialName("assistant") Assistant,
}

@Serializable
enum class MessageStatus {
    @SerialName("pending") Pending,
    @SerialName("done") Done,
    @SerialName("failed") Failed,
}

@Serializable
enum class Attachment(val label: String) {
    @SerialName("photo") Photo(tr("Foto")),
    @SerialName("voice") Voice(tr("Nota de voz")),
}

@Serializable
enum class ProposalStatus(val label: String) {
    @SerialName("open") Open(""),
    @SerialName("confirmed") Confirmed(tr("Guardado")),
    @SerialName("cancelled") Cancelled(tr("Cancelado")),
    @SerialName("replaced") Replaced(tr("Corregido más abajo")),
    @SerialName("expired") Expired(tr("Venció sin confirmar")),
    @SerialName("undone") Undone(tr("Eliminado")),
}

@Serializable
data class Similar(val date: String, val description: String, val waiting: Boolean)

@Serializable
data class Proposal(
    val id: String,
    val status: ProposalStatus,
    val data: TransactionInput,
    /** It changes a transaction that was already saved, instead of adding one. */
    @SerialName("changes_saved") val changesSaved: Boolean,
    val similar: List<Similar> = emptyList(),
    /** What will be attached when confirming it. */
    val files: List<FileView> = emptyList(),
)

@Serializable
data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val text: String,
    val attachment: Attachment? = null,
    val files: List<FileView> = emptyList(),
    val status: MessageStatus,
    val error: ErrorDetail? = null,
    val proposals: List<Proposal> = emptyList(),
)

@Serializable
data class Conversation(val id: String, val title: String, val messages: List<ChatMessage>) {
    val isAnswering get() = messages.any { it.status == MessageStatus.Pending }
}
