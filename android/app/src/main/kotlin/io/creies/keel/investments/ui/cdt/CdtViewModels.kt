package io.creies.keel.investments.ui.cdt

import io.creies.keel.accounts.domain.Account
import io.creies.keel.core.format.today
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.Cdt
import io.creies.keel.investments.domain.CdtChange
import io.creies.keel.investments.domain.CdtForm
import io.creies.keel.investments.domain.CdtFormReading
import io.creies.keel.investments.domain.CdtReceipt
import io.creies.keel.investments.domain.InvestmentAccount
import io.creies.keel.investments.domain.Portfolio
import io.creies.keel.investments.domain.ReceiveForm
import io.creies.keel.investments.domain.ReceiveReading
import io.creies.keel.investments.domain.find
import io.creies.keel.investments.domain.formOf
import io.creies.keel.investments.domain.receiveFormOf
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.DELETE
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Tools
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

const val OPEN_AGAIN = "open again"

/** What is done with a CDT from its page. */
class CdtViewModel(tools: Tools, private val forgetReceipt: suspend (cdt: String, payment: String?) -> Unit, private val sendDelete: suspend (Cdt) -> Unit) : PageModel(tools) {
    fun openAgain(c: Cdt) = tasks.run(OPEN_AGAIN) {
        forgetReceipt(c.id, null)
        notices.say(tr("Cierre deshecho"))
    }

    fun delete(c: Cdt) = tasks.run(DELETE) {
        sendDelete(c)
        notices.say(tr("{name} eliminado", "name" to c.name))
    }

    /** The interest of each date on its own. */
    fun forget(c: Cdt, date: String) = tasks.run(date) {
        forgetReceipt(c.id, date)
        notices.say(tr("Intereses quitados"))
    }
}

/** For a new one, one that is there or the one that renews another. */
class EditCdtViewModel(
    private val place: Place.EditCdt, private val portfolio: StateFlow<Portfolio?>, accounts: Flow<List<Account>?>, tools: Tools, draft: String?,
    private val send: suspend (CdtChange) -> Unit,
) : FormModel<CdtForm, CdtFormReading>(tools, CdtForm.serializer(), draft, { formOf(before(place, portfolio.value), place.isRenewal, place.account, today()) }) {
    private val accounts = accounts.whileOpen()

    init {
        follow(portfolio, this.accounts)
    }

    override fun read(form: CdtForm) = CdtFormReading(form, before(place, portfolio.value), place.isRenewal, accounts.value.orEmpty())

    fun save() {
        val read = state.value.read
        submit.save(read.read.isReady) {
            send(read.change(place.id))
            notices.say(if (place.before == null) tr("CDT agregado") else if (place.isRenewal) tr("CDT renovado") else tr("CDT guardado"))
        }
    }
}

val Place.EditCdt.isRenewal get() = before != null && before != id

private fun before(place: Place.EditCdt, p: Portfolio?): Cdt? = place.before?.let { p?.find(it)?.second }

class ReceiveCdtViewModel(
    private val place: Place.ReceiveCdt, private val holder: InvestmentAccount, private val opened: Cdt, accounts: Flow<List<Account>?>, tools: Tools, draft: String?,
    private val receive: suspend (cdt: String, payment: String?, CdtReceipt) -> Unit, private val forgetReceipt: suspend (cdt: String, payment: String?) -> Unit,
) : FormModel<ReceiveForm, ReceiveReading>(tools, ReceiveForm.serializer(), draft, { receiveFormOf(opened, place.payment) }) {
    private val accounts = accounts.whileOpen()

    init {
        follow(this.accounts)
    }

    override fun read(form: ReceiveForm) = ReceiveReading(form, holder, accounts.value.orEmpty())

    fun save() {
        val read = state.value.read
        submit.save(read.amountError == null) {
            receive(opened.id, place.payment, read.receipt())
            notices.say(if (place.payment != null) tr("Intereses registrados") else tr("{name} terminado", "name" to opened.name)) {
                forgetReceipt(opened.id, place.payment)
                notices.say(tr("Deshecho"))
            }
        }
    }
}
