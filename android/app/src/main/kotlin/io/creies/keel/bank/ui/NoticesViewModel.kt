package io.creies.keel.bank.ui

import androidx.compose.runtime.Composable
import io.creies.keel.bank.data.Inbox
import io.creies.keel.bank.domain.Concept
import io.creies.keel.core.language.tr
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Tools
import io.creies.keel.session.screen.screenModel
import io.creies.keel.transactions.data.record
import io.creies.keel.transactions.domain.TransactionInput

class NoticesViewModel(
    private val inbox: Inbox, tools: Tools, private val record: suspend (TransactionInput, String) -> Unit,
) : PageModel(tools) {
    val desk = inbox.desk
    private val writer = tools.writer

    fun confirm(input: TransactionInput, id: String) = tasks.run(id) { record(input, id) }

    fun dismiss(id: String) = writer.act {
        inbox.dismiss(id)
        notices.say(tr("Aviso descartado")) { inbox.reopen(id) }
    }

    fun setAutomatic(c: Concept, on: Boolean) = writer.act { inbox.setAutomatic(c, on) }

    fun forget(c: Concept) = writer.act {
        inbox.forget(c)
        notices.say(tr("Olvidado. La próxima vez te pregunta"))
    }
}

@Composable
internal fun noticesModel() = screenModel { NoticesViewModel(inbox, tools) { input, id -> record(this, input, id) } }
