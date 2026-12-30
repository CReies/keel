package io.creies.keel.investments.ui.asset

import androidx.lifecycle.viewModelScope
import io.creies.keel.accounts.domain.Account
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.newId
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.Asset
import io.creies.keel.investments.domain.AssetDetail
import io.creies.keel.investments.domain.AssetInput
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.AssetQuote
import io.creies.keel.investments.domain.ExchangeRate
import io.creies.keel.investments.domain.Holder
import io.creies.keel.investments.domain.HolderForm
import io.creies.keel.investments.domain.HolderReading
import io.creies.keel.investments.domain.Operation
import io.creies.keel.investments.domain.OperationForm
import io.creies.keel.investments.domain.OperationReading
import io.creies.keel.investments.domain.formOf
import io.creies.keel.investments.domain.nameOf
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.DELETE
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Tools
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/** What is done with a fund or a stock from its page. */
class AssetViewModel(tools: Tools, private val sendDelete: suspend (Asset) -> Unit, private val deletePrice: suspend (asset: String, date: String) -> Unit) : PageModel(tools) {
    fun delete(a: Asset) = tasks.run(DELETE) {
        sendDelete(a)
        notices.say(tr("{name} eliminado", "name" to a.name))
    }

    /** The one typed for each date on its own. */
    fun forgetPrice(a: Asset, date: String) = tasks.run(date) { deletePrice(a.id, date) }
}

@Serializable
data class AssetForm(val kind: AssetKind = AssetKind.Fund, val name: String = "", val fund: String? = null, val quote: AssetQuote? = null, val holder: HolderForm = HolderForm()) {
    /** What was found only counts for a fund. */
    val code get() = fund.takeIf { kind == AssetKind.Fund }

    /** A price comes from a single place. */
    fun input() = AssetInput(name.trim(), kind, code, if (code != null) null else quote?.let { it.copy(code = it.code.trim()) })
}

class AssetFormReading(form: AssetForm, val asset: Asset?, isNew: Boolean, accounts: List<Account>) {
    val holder = HolderReading(form.holder, accounts)
    val nameError = tr("Escribe un nombre para reconocerla.").takeIf { form.name.isBlank() }
    val codeError = tr("Escribe el código.").takeIf { form.input().quote?.code?.isEmpty() == true }
    /** The one its prices have to be in. */
    val currency = asset?.currency ?: holder.currency
    val isReady = nameError == null && codeError == null && (!isNew || holder.error == null)
}

/** The ways an asset is saved. */
class AssetWriter(
    val add: suspend (id: String, Holder, AssetInput) -> Unit, val change: suspend (Asset, AssetInput) -> Unit,
    val refreshPrices: suspend () -> Unit,
)

class EditAssetViewModel(
    private val place: Place.EditAsset, private val assets: StateFlow<Map<String, AssetDetail>>, accounts: Flow<List<Account>?>, tools: Tools, draft: String?, private val send: AssetWriter,
) : FormModel<AssetForm, AssetFormReading>(tools, AssetForm.serializer(), draft, { assetFormOf(place, assets.value[place.id]?.asset) }) {
    private val accounts = accounts.whileOpen()

    init {
        follow(assets, this.accounts)
    }

    override fun read(form: AssetForm) = AssetFormReading(form, assets.value[place.id]?.asset.takeIf { !place.isNew }, place.isNew, accounts.value.orEmpty())

    fun save() {
        val (form, read) = state.value
        submit.save(read.isReady) {
            val d = form.input()
            if (read.asset != null) send.change(read.asset, d) else send.add(place.id, read.holder.holder(), d)
            notices.say(tr("Inversión guardada"))
            val isNewSource = d.fund != read.asset?.fundCode || d.quote != read.asset?.quote
            if (isNewSource && (d.fund != null || d.quote != null)) askPrices()
        }
    }

    /** It is already saved: if the source does not answer now, it will later. */
    private suspend fun askPrices() {
        try {
            send.refreshPrices()
        } catch (_: ApiError) {
        }
    }
}

private fun assetFormOf(place: Place.EditAsset, a: Asset?) =
    if (place.isNew || a == null) AssetForm(place.kind, holder = HolderForm(place.account)) else AssetForm(a.kind, a.name, a.fundCode, a.quote, HolderForm(place.account))

/** What the form of an operation means, and the official rate of its day. */
class OperateReading(val read: OperationReading, val rate: ExchangeRate?)

/** The ways an operation is saved, and what is asked for it. */
class OperationWriter(
    val operate: suspend (asset: String, Operation) -> Unit, val delete: suspend (asset: String, id: String, version: Long) -> Unit, val rate: suspend (Currency, date: String) -> ExchangeRate?,
)

class OperateViewModel(
    private val place: Place.Operate, private val opened: AssetDetail, private val assets: StateFlow<Map<String, AssetDetail>>, tools: Tools, draft: String?, private val send: OperationWriter,
) : FormModel<OperationForm, OperateReading>(
    tools, OperationForm.serializer(), draft, { formOf(opened.operations.find { it.id == place.operation }).copy(id = place.operation ?: newId()) },
) {
    /** As it was when opened: once deleted it is no longer in the list. */
    val operation = opened.operations.find { it.id == place.operation }
    private val name = nameOf(place.kind, opened.asset.kind)
    private val rate = MutableStateFlow<ExchangeRate?>(null)
    private var asking: Job? = null

    init {
        follow(assets, rate)
        askRate(form.date)
    }

    override fun read(form: OperationForm) = OperateReading(OperationReading(form, place.kind, assets.value[place.asset] ?: opened), rate.value)

    fun setDate(date: String) {
        if (date == form.date) return
        edit { copy(date = date) }
        askRate(date)
    }

    private fun askRate(date: String) {
        asking?.cancel()
        val currency = opened.asset.currency
        if (currency == mainCurrency()) return
        asking = viewModelScope.launch {
            rate.value = try {
                send.rate(currency, date)
            } catch (_: ApiError) {
                null
            }
        }
    }

    fun save() {
        val (form, reading) = state.value
        submit.save(reading.read.isReady) {
            send.operate(place.asset, reading.read.operation(form.id, operation?.version ?: 0))
            // It was just created: its version is the first one.
            notices.say("$name: guardado", if (operation != null) null else suspend {
                send.delete(place.asset, form.id, 1)
                notices.say(tr("Deshecho"))
            })
        }
    }

    fun delete(o: Operation) = submit.save(isReady = true) {
        send.delete(place.asset, o.id, o.version)
        notices.say("$name: eliminado") {
            send.operate(place.asset, o.copy(version = 0))
            notices.say(tr("Recuperado"))
        }
    }
}
