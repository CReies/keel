@file:OptIn(ExperimentalSerializationApi::class)

package io.creies.keel.importing.domain

import io.creies.keel.accounts.domain.AccountKind
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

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
