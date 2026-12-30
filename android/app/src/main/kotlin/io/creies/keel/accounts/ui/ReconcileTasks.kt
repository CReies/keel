package io.creies.keel.accounts.ui

import io.creies.keel.accounts.data.AccountsApi
import io.creies.keel.accounts.domain.Closing
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.language.tr
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Tools
import io.creies.keel.transactions.data.TransactionsClient
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind

const val CLOSE = "close"
const val ADJUST = "adjust"
const val REOPEN = "reopen"
const val VERIFY_ALL = "verify all"

fun verifying(m: Transaction) = "verify ${m.id}"
fun deleting(m: Transaction) = "delete ${m.id}"

/** What is done with an account while it is compared with its bank. */
class ReconcileTasks(private val account: String, tools: Tools, private val accounts: AccountsApi, private val transactions: TransactionsClient) : PageModel(tools) {
    fun close(date: String, balance: Long) = tasks.run(CLOSE) {
        accounts.close(account, date, balance)
        notices.say(tr("Cuenta cuadrada"))
    }

    fun adjust(date: String, difference: Long) = tasks.run(ADJUST) {
        val m = transactions.create(TransactionInput(newId(), date, TransactionKind.Adjustment, account, amount = difference, description = tr("Ajuste al cuadrar")))
        notices.say(tr("Ajuste guardado")) {
            transactions.delete(m.id, m.version)
            notices.say(tr("Ajuste eliminado"))
        }
    }

    fun delete(m: Transaction) = tasks.run(deleting(m)) {
        transactions.delete(m.id, m.version)
        notices.say(tr("Movimiento eliminado")) {
            transactions.restore(m.id)
            notices.say(tr("Movimiento recuperado"))
        }
    }

    fun verify(task: String, list: List<Transaction>) = tasks.run(task) {
        transactions.verify(account, list, true)
        notices.say(if (list.size == 1) tr("Movimiento verificado") else tr("Verificaste {count}", "count" to pluralize(list.size, "movimiento"))) {
            transactions.verify(account, list, false)
        }
    }

    fun reopen(c: Closing) = tasks.run(REOPEN) {
        accounts.reopenClosing(account, c.date)
        notices.say(tr("Cuadre quitado"), if (c.change != 0L) null else suspend {
            accounts.close(account, c.date, c.balance)
            notices.say(tr("Cuadre recuperado"))
        })
    }
}
