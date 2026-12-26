@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.api

import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.transactions.domain.CardNature
import io.creies.keel.transactions.domain.Split
import io.creies.keel.transactions.domain.Transaction
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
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

@Serializable
@JsonClassDiscriminator("layout")
sealed interface AmountColumns {
    @Serializable
    @SerialName("single")
    data class Single(val column: Int, val invert: Boolean) : AmountColumns

    @Serializable
    @SerialName("split")
    data class Split(val outflow: Int, val inflow: Int) : AmountColumns
}

@Serializable
enum class DateFormat(val label: String) {
    @SerialName("dmy") Dmy("Día, mes, año"),
    @SerialName("mdy") Mdy("Mes, día, año"),
    @SerialName("ymd") Ymd("Año, mes, día"),
}

@Serializable
enum class DecimalMark(val label: String) {
    @SerialName("comma") Comma("1.234,50"),
    @SerialName("dot") Dot("1,234.50"),
}

@Serializable
data class CsvOptions(
    val separator: String,
    /** How many rows come before the data, counting the headers. */
    val skip: Int,
    val date: Int,
    val description: Int?,
    val amount: AmountColumns,
    val balance: Int?,
    @SerialName("date_format") val dateFormat: DateFormat,
    val decimal: DecimalMark,
)

@Serializable
enum class IgnoreReason(val label: String) {
    @SerialName("date") Date("La fecha no se entiende."),
    @SerialName("amount") Amount("El monto no se entiende."),
    @SerialName("zero_amount") ZeroAmount("El monto es cero."),
}

@Serializable
data class IgnoredRow(val line: Int, val reason: IgnoreReason)

@Serializable
data class ParsedCsv(
    /** Empty where the file has none. */
    val headers: List<String>,
    val sample: List<List<String>>,
    val options: CsvOptions,
    val template: String? = null,
    val rows: List<StatementRow>,
    val ignored: List<IgnoredRow>,
    @SerialName("final_balance") val finalBalance: Long? = null,
)

@Serializable
data class FoundChild(val name: String, val exists: Boolean)

@Serializable
data class FoundCategory(
    val name: String,
    val kind: CategoryKind,
    /** Whether Keel already has it, at any level. */
    val exists: Boolean,
    /** The one it is inside of today. It would have to leave it to have subcategories. */
    val inside: String? = null,
    val children: List<FoundChild>,
)

@Serializable
data class ChosenCategory(val name: String, val kind: CategoryKind, val children: List<String>)

@Serializable
data class SavedCategories(val created: Int, /** The ones that became main ones. */ val moved: List<String>)

@Serializable
@JsonClassDiscriminator("action")
sealed interface Target {
    @Serializable
    @SerialName("use")
    data class Use(@SerialName("account_id") val accountId: String) : Target

    @Serializable
    @SerialName("create")
    data class Create(val name: String, val kind: AccountKind) : Target

    @Serializable
    @SerialName("skip")
    data object Skip : Target
}

@Serializable
data class AccountTarget(
    /** Identifier in Actual. */
    val key: String,
    val product: Product?,
    /** Up to which date it comes in. If the account has statements, the last one rules. */
    val to: String?,
    val target: Target,
)

@Serializable
data class ActualOptions(val statements: List<Statement>, /** Empty so that Keel makes a proposal. */ val accounts: List<AccountTarget>)

@Serializable
data class ActualAccount(
    val name: String,
    val target: AccountTarget,
    @SerialName("has_statements") val hasStatements: Boolean,
    val included: Int,
    /** Transactions after the limit date, which are left out. */
    val after: Int,
    val comparisons: List<Comparison>,
    @SerialName("keel_balance") val keelBalance: Long,
    /** They were in the statement and not in Actual: they are created. */
    @SerialName("statement_only") val statementOnly: List<StatementRow>,
    /** They were in Actual and not in the statement: they do not come in. */
    @SerialName("actual_only") val actualOnly: List<StatementRow>,
    /** The statement does not list them, but its balance only matches with them: they come in. */
    @SerialName("confirmed_by_balance") val confirmedByBalance: List<StatementRow>,
    val gaps: List<List<String>>,
)

@Serializable
data class ActualImport(
    val accounts: List<ActualAccount>,
    @SerialName("new_categories") val newCategories: List<String>,
    val created: Int,
    @SerialName("already_imported") val alreadyImported: Int,
    @SerialName("zero_amounts") val zeroAmounts: Int,
)

@Serializable
data class ImportRecord(
    val id: String,
    val file: String,
    @SerialName("created_at") val createdAt: Long,
    val undone: Boolean,
    /** Transactions it created that still exist. */
    val transactions: Int,
)

@Serializable
data class Undone(val deleted: Int, /** Accounts and categories that are kept because something else already uses them. */ val kept: List<String>)
