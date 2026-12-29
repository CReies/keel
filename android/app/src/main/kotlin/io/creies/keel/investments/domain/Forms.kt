package io.creies.keel.investments.domain

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.addDays
import io.creies.keel.core.format.daysBetween
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.localDecimals
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.parseDecimal
import io.creies.keel.core.format.toInput
import io.creies.keel.core.format.today
import io.creies.keel.core.format.unitsFor
import io.creies.keel.core.language.tr
import io.creies.keel.transactions.domain.parseRate
import kotlinx.serialization.Serializable

/** What is typed about where something is held. */
@Serializable
data class HolderForm(
    /** The one chosen. Empty: the first one. */
    val account: String? = null,
    val isNew: Boolean = false,
    /** The one it is created with, so repeating it does not create two. */
    val newId: String = newId(),
    val name: String = "",
    val currency: Currency = mainCurrency(),
)

/** The investment account chosen, the first one or a new one. */
class HolderReading(val form: HolderForm, accounts: List<Account>) {
    val options = accounts.filter { it.kind == AccountKind.Investment && !it.archived }
    val chosen: Account? = if (form.isNew) null else options.find { it.id == form.account } ?: options.firstOrNull()
    val currency = chosen?.currency ?: form.currency
    val error: String? = when {
        chosen != null -> null
        form.name.isBlank() -> tr("Escribe el banco o la plataforma.")
        accounts.any { it.name.equals(form.name.trim(), ignoreCase = true) } -> tr("Ya hay una cuenta con ese nombre.")
        else -> null
    }

    fun holder() = if (chosen != null) Holder(chosen.id) else Holder(form.newId, form.name.trim(), form.currency)
}

/** What is typed about a CDT. */
@Serializable
data class CdtForm(
    val name: String = "",
    val received: String = "",
    val principal: String = "",
    val annual: String = "",
    val opened: String = today(),
    val maturity: String? = null,
    val dayCount: String = "365",
    val payout: Payout = Payout.Maturity,
    val withholding: String = "4",
    val holder: HolderForm = HolderForm(),
    /** Whether something was chosen: until then it depends on the account. */
    val hasSource: Boolean = false,
    /** The account the money left from. Empty: it was already in the investment one. */
    val source: String? = null,
    /** Repeating the request with it does not move the money twice. */
    val transaction: String = newId(),
)

fun formOf(c: Cdt?, renewing: Boolean, account: String?, today: String): CdtForm {
    if (c == null) return CdtForm(opened = today, holder = HolderForm(account))
    val t = c.terms
    val start = if (!renewing) t.opened else minOf(t.maturity, today)
    return CdtForm(
        name = c.name,
        received = toInput(c.atMaturity),
        principal = toInput(if (renewing) c.atMaturity else t.principal),
        annual = localDecimals(t.annual),
        opened = start,
        maturity = if (renewing) addDays(start, daysBetween(t.opened, t.maturity).toLong()) else t.maturity,
        dayCount = t.dayCount,
        payout = t.payout,
        withholding = localDecimals(t.withholding),
    )
}

class CdtReading(val form: CdtForm, isNew: Boolean, renewing: Boolean, val holder: HolderReading) {
    val capital = parseAmount(form.principal)?.takeIf { it > 0 }
    val got = parseAmount(form.received)?.takeIf { it > 0 }
    val days = form.maturity?.let { daysBetween(form.opened, it) } ?: 0
    private val annual = parseRate(form.annual)
    private val withholding = parseRate(form.withholding)
    val nameError = tr("Escribe un nombre para reconocerlo.").takeIf { form.name.isBlank() }
    val capitalError = when {
        capital == null -> tr("Escribe el capital.")
        renewing && got != null && capital > got -> tr("No puede ser más de lo que recibiste.")
        else -> null
    }
    val annualError = tr("Escribe la tasa, como {number}.", "number" to localDecimals("9.5")).takeIf { annual == null }
    val withholdingError = tr("Escribe un porcentaje.").takeIf { withholding == null }
    val maturityError = tr("Debe ser después de la apertura.").takeIf { days <= 0 }
    val receivedError = tr("Escribe cuánto recibiste.").takeIf { renewing && got == null }
    val isReady = listOfNotNull(nameError, capitalError, annualError, withholdingError, maturityError, receivedError, holder.error.takeIf { isNew }).isEmpty()

    fun terms() = CdtTerms(capital!!, annual!!, form.opened, form.maturity!!, form.dayCount, form.payout, withholding!!)
}

/** What is typed about a purchase, a sale or a dividend. */
@Serializable
data class OperationForm(val date: String = today(), val amount: String = "", val units: String = "", val fee: String = "", val fx: String = "", val id: String = newId())

fun formOf(o: Operation?): OperationForm =
    if (o == null) OperationForm()
    else OperationForm(o.date, toInput(o.amount), if (o.kind == OperationKind.Dividend) "" else formatDecimal(o.units), if (o.fee == 0L) "" else toInput(o.fee), o.fx?.let(::formatDecimal).orEmpty())

class OperationReading(val form: OperationForm, private val kind: OperationKind, detail: AssetDetail) {
    private val hasUnits = kind != OperationKind.Dividend
    val value = parseAmount(form.amount)
    /** The published value of the unit says how many an amount bought. */
    val known: AssetPrice? = if (detail.asset.kind == AssetKind.Fund) priceOn(detail.prices, form.date) else null
    val computed: String? = if (known != null && known.price != "0" && value != null && value > 0) unitsFor(value, known.price) else null
    val count: String? = if (!hasUnits) "0" else if (form.units.isNotBlank()) parseDecimal(form.units) else computed
    private val fee = if (form.fee.isBlank()) 0L else parseAmount(form.fee)
    private val fx = form.fx.takeIf { it.isNotBlank() }?.let(::parseDecimal)
    val amountError = tr("Escribe el monto.").takeIf { value == null || (value == 0L && kind != OperationKind.Buy) }
    val unitsError = tr("Escribe cuántas unidades.").takeIf { hasUnits && (count == null || count == "0") }
    val feeError = tr("Ese monto no se puede leer.").takeIf { fee == null }
    val fxError = tr("Esa tasa no se puede leer.").takeIf { form.fx.isNotBlank() && (fx == null || fx == "0") }
    val isReady = listOfNotNull(amountError, unitsError, feeError, fxError).isEmpty()

    fun operation(id: String, version: Long) = Operation(id, version, form.date, kind, count!!, value!!, fee!!, fx)
}
