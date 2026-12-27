@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.importing.domain

import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.transactions.domain.CardNature
import io.creies.keel.transactions.domain.Transaction
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/** What comes in from files. As in `web/src/api/types`. What only goes back to Keel as it came is kept as it is. */

/** The text of a PDF, read in the phone. */
@Serializable
data class StatementText(val file: String, val lines: List<String>)

@Serializable
enum class Product(val label: String, val kind: AccountKind) {
    @SerialName("nequi") Nequi("Nequi", AccountKind.Wallet),
    @SerialName("nu_account") NuAccount("Nu Cuenta", AccountKind.Bank),
    @SerialName("nu_card") NuCard("Tarjeta Nu", AccountKind.Card),
    @SerialName("rappi_cuenta") RappiCuenta("RappiCuenta", AccountKind.Wallet),
    @SerialName("rappi_card") RappiCard("RappiCard", AccountKind.Card),
    @SerialName("davivienda_savings") Davivienda("Davivienda", AccountKind.Bank),
}

@Serializable
data class StatementRow(
    val date: String,
    val description: String,
    /** Signed the way it affects the account. */
    val amount: Long,
    /** Only in the rows of a card. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val nature: CardNature? = null,
)

@Serializable
data class Statement(
    val product: Product,
    val from: String,
    val to: String,
    /** Negative for a card: what is owed. */
    @SerialName("final_balance") val finalBalance: Long,
    val rows: List<StatementRow>,
    /** Final balance the rows do not explain. */
    val unexplained: Long,
    /** What a card statement says besides its rows. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val card: JsonObject? = null,
)

@Serializable
data class ProductStatements(
    val product: Product,
    /** The Keel account it belongs to, if recognized. */
    @SerialName("account_id") val accountId: String? = null,
    /** One per period, from oldest to newest. */
    val statements: List<Statement>,
    val duplicates: Int,
    /** A statement is missing between these dates. */
    val gaps: List<List<String>>,
)

@Serializable
data class ParsedStatements(val products: List<ProductStatements>, /** Files that are not a known statement. */ val unread: List<String>)

@Serializable
data class Cutoff(val to: String, val balance: Long)

@Serializable
data class Reading(
    @SerialName("account_id") val accountId: String,
    val product: Product?,
    val rows: List<StatementRow>,
    /** Bank balances to compare against. */
    val cutoffs: List<Cutoff>,
    /** Positions of the rows that are not imported. */
    val skip: List<Int> = emptyList(),
    /** Positions that come in as a new transaction even if they resemble another. */
    val separate: List<Int> = emptyList(),
    /** Of a card, the statements the rows come from, in the same order. */
    val cards: List<JsonObject> = emptyList(),
)

@Serializable
data class Readings(val file: String, val readings: List<Reading>)

@Serializable
enum class RowStatus(val title: String) {
    @SerialName("new") New("Nuevos"),
    @SerialName("matches") Matches("Ya los registraste, se verifican"),
    @SerialName("transfer") Transfer("Se unen como transferencia"),
    @SerialName("skipped") Skipped("No entran"),
    @SerialName("already_imported") AlreadyImported("Ya estaban"),
}

@Serializable
data class ReadRow(val row: StatementRow, val status: RowStatus, /** What it ended up as, unless it was skipped. */ val transaction: Transaction? = null)

/** What the bank says on a date against what Keel gives. */
@Serializable
data class Comparison(val to: String, val bank: Long, val keel: Long)

@Serializable
data class ReadingResult(@SerialName("account_id") val accountId: String, val rows: List<ReadRow>, val comparisons: List<Comparison>)
