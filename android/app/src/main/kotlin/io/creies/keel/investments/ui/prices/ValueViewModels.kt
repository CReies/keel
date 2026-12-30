package io.creies.keel.investments.ui.prices

import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.parseDecimal
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.InvestmentAccount
import io.creies.keel.investments.domain.Portfolio
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Tools
import io.creies.keel.transactions.domain.Transaction
import io.creies.keel.transactions.domain.TransactionInput
import io.creies.keel.transactions.domain.TransactionKind
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

const val REFRESH = "refresh"

/** The published prices, asked again by hand. */
class PricesViewModel(tools: Tools, private val refreshPrices: suspend () -> Boolean, private val refreshPortfolio: suspend () -> Unit) : PageModel(tools) {
    fun refresh() = tasks.run(REFRESH) {
        val all = refreshPrices()
        refreshPortfolio()
        notices.say(if (all) tr("Precios al día") else tr("Una fuente no respondió. Se conservan los últimos precios."))
    }
}

/** A value and the day it applies from. */
@Serializable
data class ValueForm(val text: String = "", val date: String = today())

class ValueViewModel(tools: Tools, draft: String?, private val send: suspend (date: String, value: String) -> Unit) :
    FormModel<ValueForm, String?>(tools, ValueForm.serializer(), draft, { ValueForm() }) {
    init {
        follow()
    }

    override fun read(form: ValueForm) = parseDecimal(form.text)?.takeIf { it != "0" }

    fun save() {
        val (form, value) = state.value
        submit.save(value != null) {
            send(form.date, value!!)
            notices.say(tr("Guardado"))
        }
    }
}

@Serializable
data class CashForm(val text: String, val id: String = newId())

/** The [difference] with what Keel has, unless what was typed cannot be read. */
data class CashReading(val value: Long?, val difference: Long)

class CorrectCashViewModel(
    private val opened: InvestmentAccount, private val portfolio: StateFlow<Portfolio?>, tools: Tools, draft: String?,
    private val create: suspend (TransactionInput) -> Transaction, private val delete: suspend (id: String, version: Long) -> Unit,
) : FormModel<CashForm, CashReading>(tools, CashForm.serializer(), draft, { CashForm(toInput(opened.cash)) }) {
    init {
        follow(portfolio)
    }

    override fun read(form: CashForm): CashReading {
        val value = parseAmount(form.text)
        val cash = (portfolio.value?.accounts?.find { it.id == opened.id } ?: opened).cash
        return CashReading(value, if (value == null) 0 else value - cash)
    }

    fun save() {
        val (form, read) = state.value
        submit.save(read.value != null) {
            val saved = create(TransactionInput(form.id, today(), TransactionKind.Adjustment, opened.id, amount = read.difference, description = tr("Ajuste del efectivo")))
            notices.say(tr("Efectivo corregido")) {
                delete(saved.id, saved.version)
                notices.say(tr("Deshecho"))
            }
        }
    }
}
