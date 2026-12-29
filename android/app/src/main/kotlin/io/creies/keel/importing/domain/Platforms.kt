package io.creies.keel.importing.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.Holder
import io.creies.keel.investments.domain.OperationKind
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What the statements of an investment platform say. As in `web/src/api/types`. */

@Serializable
data class CashRow(val date: String, val description: String, /** Signed the way it affects the cash. */ val amount: Long, val kind: String)

@Serializable
data class StatedAsset(val code: String, val name: String, val kind: AssetKind, /** How many there were at the end, if it says so. */ val units: String?)

@Serializable
data class StatedOperation(
    /** The code of its asset. */
    val asset: String,
    val date: String,
    val kind: OperationKind,
    val units: String,
    /** Before the commission. */
    val amount: Long,
    val fee: Long,
) {
    /** What it moves of the cash, with its sign. */
    val cash get() = if (kind == OperationKind.Buy) -(amount + fee) else amount - fee
}

@Serializable
data class InvestmentStatement(
    val platform: String,
    val from: String,
    val to: String,
    @SerialName("opening_cash") val openingCash: Long?,
    @SerialName("final_cash") val finalCash: Long?,
    val cash: List<CashRow>,
    val assets: List<StatedAsset>,
    val operations: List<StatedOperation>,
    val unexplained: Long,
)

@Serializable
data class PlatformAsset(val code: String, val name: String, val kind: AssetKind, /** The one of Keel, if recognized. */ @SerialName("asset_id") val assetId: String? = null)

@Serializable
data class PlatformStatements(
    val platform: String,
    val name: String,
    val currency: Currency,
    @SerialName("account_id") val accountId: String? = null,
    /** One per period, from oldest to newest. */
    val statements: List<InvestmentStatement>,
    val duplicates: Int,
    val gaps: List<List<String>>,
    val assets: List<PlatformAsset>,
)

/** Which asset of Keel is one of the platform. It is created if it does not exist. */
@Serializable
data class AssetTarget(val code: String, @SerialName("asset_id") val assetId: String, val name: String?)

@Serializable
data class PlatformReading(
    val file: String,
    val place: Holder,
    val statements: List<InvestmentStatement>,
    val assets: List<AssetTarget>,
    /** Positions, counting all the statements in a row. */
    @SerialName("skip_operations") val skipOperations: List<Int>,
    @SerialName("skip_cash") val skipCash: List<Int>,
    @SerialName("separate_cash") val separateCash: List<Int>,
)

@Serializable
enum class OperationStatus(val title: String) {
    @SerialName("new") New(tr("Operaciones nuevas")),
    @SerialName("missing_units") MissingUnits(tr("No entran, faltan unidades")),
    @SerialName("matches") Matches(tr("Ya las registraste, se verifican")),
    @SerialName("skipped") Skipped(tr("Operaciones que no entran")),
    @SerialName("already_imported") AlreadyImported(tr("Operaciones que ya estaban")),
}

@Serializable
data class ReadOperation(val operation: StatedOperation, val status: OperationStatus)

/** What the platform says there was of something against what Keel gives. */
@Serializable
data class UnitsComparison(val code: String, val name: String, val to: String, val platform: String, val keel: String)

@Serializable
data class PlatformResult(
    @SerialName("account_id") val accountId: String,
    val operations: List<ReadOperation>,
    val cash: List<ReadRow>,
    val units: List<UnitsComparison>,
    val comparisons: List<Comparison>,
) {
    val entering get() = operations.count { it.status == OperationStatus.New } + cash.count { it.status == RowStatus.New }
}

/** What someone changes of what was read. */
data class PlatformDraft(
    /** Empty: a new one. */
    val account: String?,
    val name: String,
    /** Which one of Keel is each one of the platform, if it was chosen by hand. Empty: a new one. */
    val assets: Map<String, String?> = emptyMap(),
    val skipOperations: Set<Int> = emptySet(),
    val skipCash: Set<Int> = emptySet(),
    val separateCash: Set<Int> = emptySet(),
)

/** The identifiers of what may be created. They do not change while it is reviewed. */
class NewIds(p: PlatformStatements) {
    val account = newId()
    val assets = p.assets.associate { it.code to newId() }
}

/** The one chosen, the one recognized, or the one of the account that has the same name. Empty: a new one. */
fun PlatformStatements.assetFor(draft: PlatformDraft, held: List<Asset>, code: String): String? {
    if (code in draft.assets) return draft.assets[code]
    val read = assets.find { it.code == code }
    if (draft.account != null && draft.account == accountId && read?.assetId != null) return read.assetId
    return held.find { it.name.equals(read?.name, ignoreCase = true) }?.id
}

fun PlatformStatements.readingOf(draft: PlatformDraft, held: List<Asset>, ids: NewIds) = PlatformReading(
    file = "$name, ${pluralize(statements.size, "extracto")}",
    place = if (draft.account != null) Holder(draft.account) else Holder(ids.account, draft.name.trim(), currency),
    statements = statements,
    assets = assets.map { AssetTarget(it.code, assetFor(draft, held, it.code) ?: ids.assets.getValue(it.code), it.name) },
    skipOperations = draft.skipOperations.sorted(), skipCash = draft.skipCash.sorted(), separateCash = draft.separateCash.sorted(),
)
