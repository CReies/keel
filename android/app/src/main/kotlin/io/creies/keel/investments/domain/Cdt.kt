package io.creies.keel.investments.domain

import io.creies.keel.core.format.relativeDay
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.language.tr
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What is invested. As in `web/src/api/types`. Units, prices and rates travel as exact text. */

@Serializable
enum class Payout(val label: String) {
    @SerialName("maturity") Maturity(tr("Al vencimiento")),
    @SerialName("monthly") Monthly(tr("Cada mes")),
    @SerialName("quarterly") Quarterly(tr("Cada tres meses")),
    @SerialName("semiannual") Semiannual(tr("Cada seis meses")),
    @SerialName("annual") Annual(tr("Cada año")),
}

@Serializable
data class CdtTerms(
    val principal: Long,
    /** Effective annual, in percent. */
    val annual: String,
    val opened: String,
    val maturity: String,
    /** How the bank counts the days of the year: `360` or `365`. */
    @SerialName("day_count") val dayCount: String,
    val payout: Payout,
    /** Percent of the interest the bank keeps for the tax office. */
    val withholding: String,
)

@Serializable
enum class CdtStatus {
    @SerialName("active") Active,
    @SerialName("matured") Matured,
    @SerialName("closed") Closed,
}

@Serializable
data class CdtInterest(val gross: Long, val net: Long)

@Serializable
data class InterestPayment(val date: String, val interest: CdtInterest)

@Serializable
data class ReceivedInterest(val date: String, @SerialName("received_on") val receivedOn: String, val amount: Long)

@Serializable
data class CdtClosing(
    val date: String,
    /** Capital and net interest. */
    val amount: Long,
    @SerialName("renewed_into") val renewedInto: String? = null,
)

@Serializable
data class Cdt(
    val id: String,
    @SerialName("account_id") val accountId: String,
    val name: String,
    val terms: CdtTerms,
    val version: Long,
    val status: CdtStatus,
    /** Today, after the withholding: the capital and the interest not received yet. */
    val value: Long,
    /** Up to today. Once closed, what was really received. */
    val earned: CdtInterest,
    /** What arrives on the maturity: the capital and the last interest. */
    @SerialName("at_maturity") val atMaturity: Long,
    /** Interest whose day arrived and is not recorded. */
    val pending: List<InterestPayment>,
    /** Before the maturity. */
    val next: InterestPayment? = null,
    val received: List<ReceivedInterest>,
    val closing: CdtClosing? = null,
    @SerialName("renewed_from") val renewedFrom: String? = null,
)

/** The account the capital leaves from. */
@Serializable
data class Funding(@SerialName("transaction_id") val transactionId: String, @SerialName("account_id") val accountId: String, @SerialName("charges_gmf") val chargesGmf: Boolean)

/** Money a CDT pays. */
@Serializable
data class CdtReceipt(
    val date: String,
    val amount: Long,
    @SerialName("transaction_id") val transactionId: String,
    /** Empty if it stays in the investment account. */
    @SerialName("to_account_id") val toAccountId: String?,
)

/** `Vence el 3 mar 2027, en 5 días.` */
fun Cdt.endText(): String {
    val (date, days) = shortDate(terms.maturity) to relativeDay(terms.maturity)
    return if (status == CdtStatus.Matured) tr("Venció el {date}, {when}.", "date" to date, "when" to days) else tr("Vence el {date}, {when}.", "date" to date, "when" to days)
}
