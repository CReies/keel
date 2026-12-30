package io.creies.keel.banker.ui

import androidx.compose.runtime.Composable
import io.creies.keel.accounts.domain.Account
import io.creies.keel.bank.data.Inbox
import io.creies.keel.bank.domain.Memory
import io.creies.keel.bank.domain.Notice
import io.creies.keel.bank.domain.about
import io.creies.keel.bank.domain.accountOf
import io.creies.keel.banker.data.AssistantApi
import io.creies.keel.banker.data.Attached
import io.creies.keel.banker.data.SentFiles
import io.creies.keel.banker.domain.AssistantStatus
import io.creies.keel.banker.domain.Conversation
import io.creies.keel.banker.domain.ConversationSummary
import io.creies.keel.core.network.ApiError
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.screenModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** While it is being answered, and otherwise only to see what was sent from another device. */
private const val SOON = 1_000L
private const val LATER = 8_000L

data class ChatState(val id: String, val conversation: Conversation? = null, val error: ApiError? = null)
data class BankerState(val status: AssistantStatus? = null, val error: ApiError? = null)

class ChatViewModel(
    private val assistant: AssistantApi, private val sent: SentFiles, private val inbox: Inbox, private val onFailure: (ApiError) -> Unit,
) : ScreenModel() {
    private val current = MutableStateFlow(ChatState(""))
    val chat: StateFlow<ChatState> = current
    private val setup = MutableStateFlow(BankerState())
    val state: StateFlow<BankerState> = setup
    private val recent = MutableStateFlow<List<ConversationSummary>>(emptyList())
    val conversations: StateFlow<List<ConversationSummary>> = recent

    suspend fun status() {
        try {
            setup.value = BankerState(assistant.assistant())
        } catch (e: ApiError) {
            onFailure(e)
            setup.value = setup.value.copy(error = e)
        }
    }

    suspend fun welcome() {
        try {
            recent.value = assistant.conversations()
        } catch (e: ApiError) {
            onFailure(e)
        }
    }

    fun open(id: String) {
        if (current.value.id != id) current.value = ChatState(id)
    }

    suspend fun follow(id: String, onStatus: () -> Unit) {
        while (current.value.id == id) {
            try {
                val before = current.value.conversation
                val now = assistant.conversation(id)
                if (current.value.id != id) return
                current.value = ChatState(id, now)
                // What it cost may have reached the limit.
                if (before?.isAnswering == true && !now.isAnswering) onStatus()
            } catch (e: ApiError) {
                onFailure(e)
                if (current.value.id == id) current.value = current.value.copy(error = e)
            }
            delay(if (current.value.conversation?.isAnswering == true) SOON else LATER)
        }
    }

    suspend fun say(id: String, message: String, text: String, files: Attached, notice: Notice?, accounts: List<Account>, memory: Memory) {
        sent.keep(message, files)
        // Only the first message has to say what it is about.
        val about = notice?.takeIf { !it.done && it.conversation != id }
        val account = about?.movement?.let { accountOf(it.source, accounts, memory) }
        // Linked before sending it: if the user leaves halfway, what comes out of it is not lost.
        if (about != null) withContext(Dispatchers.IO) { inbox.link(about.id, id) }
        try {
            val result = assistant.say(id, message, if (about == null) text else about(about, account, text), files)
            if (current.value.id == id) current.value = ChatState(id, result)
        } catch (e: ApiError) {
            if (about != null) withContext(Dispatchers.IO) { inbox.link(about.id, about.conversation) }
            throw e
        }
    }

    suspend fun unlock() { assistant.unlockAssistant() }
    suspend fun remove(id: String) = assistant.deleteConversation(id)
    suspend fun confirm(id: String) { assistant.confirm(id) }
    suspend fun cancel(id: String) { assistant.cancel(id) }
    suspend fun undo(id: String) { assistant.undo(id) }
}

@Composable
internal fun chatModel() = screenModel { ChatViewModel(client.assistant, sentFiles, inbox, ::forgetIfClosed) }
