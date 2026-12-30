package io.creies.keel.accounts.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.Closing
import io.creies.keel.accounts.domain.Reconciliation
import io.creies.keel.accounts.domain.balanceOf
import io.creies.keel.accounts.domain.owes
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.json
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.server.Link
import io.creies.keel.transactions.domain.TransactionPage
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** Without typing, before asking. */
private const val PAUSE = 300L

@Serializable
data class BankForm(val date: String = today(), val text: String = "")

/** The day that is compared, and what the bank says if it can be read. */
data class Question(val date: String, val balance: Long?)

@Immutable
data class ReconcileState(
    val form: BankForm, val account: Account? = null,
    /** Whether the accounts are not known yet. */
    val isLoading: Boolean = true, val isOnline: Boolean = true,
    /** What was answered, and to what. */
    val answered: Question? = null, val answer: Reconciliation? = null,
    val unverified: TransactionPage? = null, val error: String? = null, val unverifiedError: String? = null,
) {
    val question = Question(form.date, account?.let { balanceOf(form.text, it.owes) })
    val isComparing get() = error == null && answered != question
    val difference get() = answer?.difference?.takeIf { question.balance != null && error == null && answered == question }
    val matches get() = answer != null && !isComparing && difference == 0L
}

/** Compares an account with what its bank says. */
class ReconcileViewModel(
    accounts: Flow<List<Account>?>, private val id: String, private val connection: StateFlow<Link>, private val changes: StateFlow<Int>, draft: String?,
    private val compare: suspend (Question) -> Reconciliation, private val askUnverified: suspend () -> TransactionPage, private val onFailure: (ApiError) -> Unit,
) : ScreenModel() {
    private val current = MutableStateFlow(ReconcileState(draft?.let { runCatching { json.decodeFromString(BankForm.serializer(), it) }.getOrNull() } ?: BankForm(), isOnline = connection.value.online))
    val state: StateFlow<ReconcileState> = current
    private val tries = MutableStateFlow(0)

    init {
        viewModelScope.launch { accounts.collect { all -> current.update { it.copy(account = all?.find { a -> a.id == id }, isLoading = all == null) } } }
        viewModelScope.launch { connection.collect { link -> current.update { it.copy(isOnline = link.online) } } }
    }

    override fun draft() = json.encodeToString(BankForm.serializer(), current.value.form)

    fun type(text: String) = current.update { it.copy(form = it.form.copy(text = text)) }
    fun setDate(date: String) = current.update { it.copy(form = it.form.copy(date = date)) }

    /** A date that no longer adds up, with what the bank said then. */
    fun review(c: Closing) = current.update { s -> s.copy(form = BankForm(c.date, toInput(if (s.account?.owes == true) -c.balance else c.balance))) }

    fun retry() = tries.update { it + 1 }

    /** While the screen is there: with each change of what is typed, of what Keel has or of the connection. */
    suspend fun watch() = coroutineScope {
        launch { asking(current.map { s -> s.question.takeIf { s.account != null } }).collectLatest { if (it != null) ask(it) } }
        launch { asking(current.map { s -> s.account?.id }).collectLatest { if (it != null) lookForUnverified() } }
    }

    /** The same again if something else changed, and nothing without a connection. */
    private fun <T> asking(what: Flow<T?>): Flow<T?> =
        combine(what, changes, connection.map { it.online }, tries) { asked, round, isOnline, attempt -> listOf(round, isOnline, attempt) to asked.takeIf { isOnline } }
            .distinctUntilChanged().map { it.second }

    private suspend fun ask(q: Question) {
        current.update { it.copy(error = null) }
        val before = current.value
        if (before.answer != null && before.answered != q) delay(PAUSE)
        try {
            val answer = compare(q)
            current.update { it.copy(answered = q, answer = answer, error = null) }
        } catch (e: ApiError) {
            onFailure(e)
            current.update { it.copy(error = e.message) }
        }
    }

    private suspend fun lookForUnverified() {
        try {
            val page = askUnverified()
            current.update { it.copy(unverified = page, unverifiedError = null) }
        } catch (e: ApiError) {
            onFailure(e)
            current.update { it.copy(unverifiedError = e.message) }
        }
    }
}
