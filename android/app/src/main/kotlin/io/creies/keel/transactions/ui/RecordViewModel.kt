package io.creies.keel.transactions.ui

import androidx.lifecycle.viewModelScope
import io.creies.keel.accounts.domain.Account
import io.creies.keel.categories.domain.Category
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.ExchangeRate
import io.creies.keel.session.FormModel
import io.creies.keel.session.Tasks
import io.creies.keel.session.Tools
import io.creies.keel.transactions.data.NewFile
import io.creies.keel.transactions.domain.Form
import io.creies.keel.transactions.domain.Reading
import io.creies.keel.transactions.domain.Suggestions
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

const val REMOVE = "remove"

/** The ways out of the form. */
class RecordWriter(
    val send: suspend (Form, TransactionInput, List<NewFile>, List<String>) -> Unit,
    val remove: suspend (Transaction, isWaiting: Boolean) -> Unit,
    /** A new expense was typed. */
    val onTyped: () -> Unit,
)

/** Records a transaction, edits one or confirms a proposal. What it means is `null` while the accounts are not known. */
class RecordViewModel(
    opened: Form, accounts: Flow<List<Account>?>, private val categories: StateFlow<List<Category>?>, private val suggestions: StateFlow<Suggestions?>,
    tools: Tools, draft: String?, private val writer: RecordWriter, private val askRates: suspend (date: String) -> List<ExchangeRate>,
) : FormModel<Form, Reading?>(tools, Form.serializer(), draft, { opened }) {
    private val accounts = accounts.whileOpen()

    /** Apart from saving: it does not say that something is missing. */
    val removing = Tasks(tools.writer)

    private val official = MutableStateFlow(emptyList<ExchangeRate>())

    /** The official ones for that date, if the money changes currency. */
    val rates: StateFlow<List<ExchangeRate>> = official

    init {
        follow(this.accounts, categories, suggestions)
        viewModelScope.launch {
            state.map { s -> s.form.date.takeIf { s.read?.changesCurrency == true } }.distinctUntilChanged().collectLatest { if (it != null) lookForRates(it) }
        }
    }

    override fun read(form: Form) = accounts.value?.let { Reading(form, it, categories.value.orEmpty(), suggestions.value) }

    private suspend fun lookForRates(date: String) {
        official.value = try {
            askRates(date)
        } catch (_: ApiError) {
            emptyList()
        }
    }

    fun save(added: List<NewFile> = emptyList(), removed: List<String> = emptyList()) {
        val read = state.value.read ?: return
        if (removing.busy.value.isNotEmpty()) return
        val form = read.form
        if (read.isReady && !submit.state.value.busy && form.isNew && form.notice == null && form.kind == TransactionKind.Expense) writer.onTyped()
        submit.save(read.isReady) { writer.send(form, read.input(), added, removed) }
    }

    fun remove() {
        val form = form
        val original = form.original ?: return
        if (!submit.state.value.busy) removing.run(REMOVE) { writer.remove(original, form.isWaiting) }
    }
}
