package io.creies.keel.banker.data

import io.creies.keel.banker.domain.AssistantInput
import io.creies.keel.banker.domain.AssistantStatus
import io.creies.keel.banker.domain.Conversation
import io.creies.keel.banker.domain.ConversationSummary
import io.creies.keel.banker.domain.LocalServices
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.json
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import java.io.File
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody

/** What can be said to the assistant besides text. */
data class Attached(val photos: List<File> = emptyList(), val voice: File? = null, val seconds: Int? = null) {
    val isEmpty get() = photos.isEmpty() && voice == null
}

class AssistantApi(private val http: Http) {
    suspend fun assistant() = http.get(AssistantStatus.serializer(), "/assistant")

    suspend fun setUpAssistant(d: AssistantInput) = http.write(AssistantStatus.serializer(), "PUT", "/assistant", AssistantInput.serializer(), d)

    suspend fun unlockAssistant() = http.write(AssistantStatus.serializer(), "POST", "/assistant/unlock")

    /** Only for the administrator. */
    suspend fun localServices() = http.get(LocalServices.serializer(), "/assistant/services")

    suspend fun saveLocalServices(d: LocalServices) = http.write(LocalServices.serializer(), "PUT", "/assistant/services", LocalServices.serializer(), d)

    suspend fun conversations() = http.get(ListSerializer(ConversationSummary.serializer()), "/conversations")

    suspend fun conversation(id: String) = http.get(Conversation.serializer(), "/conversations/$id")

    suspend fun deleteConversation(id: String) {
        http.send("DELETE", "/conversations/$id")
    }

    /** Sends a message, or the same one again. Keel answers at once and the reply is read afterwards. */
    suspend fun say(conversation: String, id: String, text: String, files: Attached): Conversation {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("id", id)
            .addFormDataPart("text", text)
        files.photos.forEach { form.addFormDataPart("photo", "photo.jpg", it.asRequestBody("image/jpeg".toMediaType())) }
        files.voice?.let { form.addFormDataPart("voice", "voice.ogg", it.asRequestBody("audio/ogg".toMediaType())) }
        files.seconds?.let { form.addFormDataPart("seconds", it.toString()) }
        return http.decode(Conversation.serializer(), http.send("POST", "/conversations/$conversation/messages", form.build(), isSlow = true).body)
    }

    /** With `edited`, what the user corrected before confirming. */
    suspend fun confirm(proposal: String, edited: TransactionInput? = null) =
        http.write(Transaction.serializer(), "POST", "/proposals/$proposal/confirm", edited?.let { json.encodeToJsonElement(TransactionInput.serializer(), it) })

    suspend fun cancel(proposal: String) {
        http.send("POST", "/proposals/$proposal/cancel")
    }

    suspend fun undo(proposal: String) {
        http.send("POST", "/proposals/$proposal/undo")
    }
}
