package io.creies.keel.cards

import io.creies.keel.api.Bill
import io.creies.keel.api.Breakdown
import io.creies.keel.api.CardCutoff
import io.creies.keel.api.CardProgress
import io.creies.keel.api.CardRates
import io.creies.keel.api.CardSettings
import io.creies.keel.api.CardSummary
import io.creies.keel.api.CardTerms
import io.creies.keel.api.DatedRate
import io.creies.keel.api.DueRule
import io.creies.keel.api.LaterCutoff
import io.creies.keel.api.MissingRate
import io.creies.keel.api.PaymentRule
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.parseAmount
import io.creies.keel.core.format.toInput
import io.creies.keel.transactions.domain.parseRate
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** The same rules as `web/src/cards/model.ts`. */

data class Totals(
    val currency: Currency,
    /** Those whose limit is known. */
    val ready: List<CardSummary>,
    val pending: List<CardSummary>,
    val limit: Long,
    val available: Long,
    val minimum: Long,
    /** The first date something is due. */
    val due: String?,
    val overdue: Boolean,
)

/** The limits of every card added up, one group per currency. */
fun totalsOf(cards: List<CardSummary>): List<Totals> = cards.groupBy { it.currency }.map { (currency, list) ->
    val known = list.mapNotNull { it.status }
    Totals(
        currency = currency,
        ready = list.filter { it.status != null },
        pending = list.filter { it.status == null },
        limit = known.sumOf { it.limit },
        available = known.sumOf { it.available },
        minimum = known.sumOf { it.minimumPending },
        due = known.mapNotNull { it.due }.minOrNull(),
        overdue = known.any { it.overdue },
    )
}

/** Whole percentage left. Never rounds up to 100 nor down to 0 if it is not so. */
fun percentLeft(available: Long, limit: Long): Int = when {
    limit <= 0 || available <= 0 -> 0
    available >= limit -> 100
    else -> (available * 100.0 / limit).roundToInt().coerceIn(1, 99)
}

const val LOW = 30

/** The items that charge something, in reading order. They add up to the minimum. */
fun breakdownLines(b: Breakdown): List<Pair<String, Long>> = listOf(
    "Compras a 1 cuota" to b.single,
    "Cuotas de este mes" to b.installments,
    "Avances" to b.advances,
    "Intereses corrientes" to b.interest,
    "Intereses de mora" to b.lateInterest,
    "Cuota de manejo y cargos" to b.fees,
    "Sin pagar de cortes anteriores" to b.previous,
    "Saldo a favor" to -b.credit,
).filter { it.second != 0L }

fun missingText(missing: List<MissingRate>): String? {
    if (missing.isEmpty()) return null
    val names = missing.joinToString(" y ") { if (it == MissingRate.Purchase) "la tasa de compras" else "la tasa de mora" }
    return "Falta $names: esos intereses no están sumados."
}

/** `25.5` to `25,5 %`. */
fun rateText(annual: String) = "${annual.replace('.', ',')}\u00a0% EA"

/** One bar of the chart: a cutoff that closed, the one in progress or one to come. */
class Cut(val cutoff: String, val minimum: Long, val closed: CardCutoff? = null, val next: Bill? = null, val later: LaterCutoff? = null)

private const val BEFORE = 12
private const val AFTER = 12

/** From the oldest to the last one with something to charge, up to a year on each side. */
fun cutsOf(d: CardProgress): List<Cut> =
    d.closed.take(BEFORE).asReversed().map { Cut(it.bill.cutoff, it.real?.minimum ?: it.bill.minimum, closed = it) } +
        Cut(d.next.cutoff, d.next.minimum, next = d.next) +
        d.later.take(AFTER).map { Cut(it.cutoff, it.minimum, later = it) }

// The settings.

@Serializable
data class RateForm(val from: String, val annual: String, val key: String = newId())

@Serializable
data class SettingsForm(
    val limit: String = "",
    val last4: String = "",
    val cutoff: String = "",
    val rule: DueRule = DueRule.DayOfMonth,
    val payment: String = "",
    val fee: String = "",
    val purchase: List<RateForm> = emptyList(),
    val late: List<RateForm> = emptyList(),
)

private fun typed(list: List<DatedRate>) = list.sortedBy { it.from }.map { RateForm(it.from, it.annual.replace('.', ',')) }

fun formOf(s: CardSettings?): SettingsForm = if (s == null) SettingsForm() else SettingsForm(
    limit = toInput(s.limit),
    last4 = s.last4,
    cutoff = "${s.terms.cutoffDay}",
    rule = s.terms.payment.rule,
    payment = "${s.terms.payment.value}",
    fee = if (s.terms.monthlyFee == 0L) "" else toInput(s.terms.monthlyFee),
    purchase = typed(s.rates.purchase),
    late = typed(s.rates.late),
)

/** The first rate covers the purchases already recorded. */
fun rateToAdd(list: List<RateForm>, today: String) = RateForm(if (list.isEmpty()) "2000-01-01" else today, "")

/** What is missing and what is sent. The rules of the bank that the app does not show go back as they came. */
class SettingsReading(private val form: SettingsForm, private val before: CardSettings?) {
    private val limit = parseAmount(form.limit)
    private val cutoff = whole(form.cutoff, 31)
    private val payment = whole(form.payment, if (form.rule == DueRule.DayOfMonth) 31 else 60)

    val limitError = "Escribe el cupo.".takeIf { limit == null }
    val last4Error = "Solo los últimos 4 dígitos.".takeIf { form.last4.isNotEmpty() && form.last4.length != 4 }
    val cutoffError = "Un día entre 1 y 31.".takeIf { cutoff == null }
    val paymentError = (if (form.rule == DueRule.DayOfMonth) "Un día entre 1 y 31." else "Entre 1 y 60 días.").takeIf { payment == null }
    fun rateError(r: RateForm) = "Escribe un porcentaje, como 25,5.".takeIf { parseRate(r.annual) == null }
    val isReady = listOfNotNull(limitError, last4Error, cutoffError, paymentError).isEmpty() && (form.purchase + form.late).all { rateError(it) == null }

    private fun whole(text: String, max: Int) = text.trim().toIntOrNull()?.takeIf { it in 1..max }
    private fun dated(list: List<RateForm>) = list.map { DatedRate(it.from, parseRate(it.annual)!!) }.sortedBy { it.from }

    fun input(): CardSettings {
        val due = PaymentRule(form.rule, payment!!)
        val fee = parseAmount(form.fee) ?: 0
        return CardSettings(
            version = before?.version ?: 0,
            limit = limit!!,
            last4 = form.last4,
            terms = before?.terms?.copy(cutoffDay = cutoff!!, payment = due, monthlyFee = fee) ?: CardTerms(cutoffDay = cutoff!!, payment = due, monthlyFee = fee),
            rates = CardRates(purchase = dated(form.purchase), advance = before?.rates?.advance.orEmpty(), late = dated(form.late)),
        )
    }
}
