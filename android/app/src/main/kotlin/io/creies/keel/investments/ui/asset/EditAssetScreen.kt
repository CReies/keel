package io.creies.keel.investments.ui.asset

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.ui.HolderFields
import io.creies.keel.investments.ui.MissingForm
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

@Composable
fun EditAssetScreen(place: Place.EditAsset) {
    val navigator = LocalNavigator.current
    val assets by LocalSession.current.investments.assets.collectAsState()
    if (!place.isNew && assets[place.id] == null) return MissingForm(tr("Editar inversión"), isKnown = false)
    val model = screenModel { draft -> EditAssetViewModel(place, investments.assets, accounts, tools, draft, AssetWriter(investments::add, investments::change) { investments.refreshPrices() }) }
    val funds = screenModel { draft -> FundSearchViewModel(draft, investments::funds) }
    val quotes = screenModel { QuoteViewModel(client.plugins::plugins, investments::tryQuote) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { if (!place.isNew) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.AssetPage(place.id)) }
    val form = state.form
    val read = state.read
    FormPage(
        if (place.isNew) tr("Agregar fondo o acción") else tr("Editar inversión"), tr("Guardar"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !read.isReady, isOffline = !state.isOnline,
    ) {
        Segment(AssetKind.entries.map { it to it.label }, form.kind, { v ->
            // The search starts over each time it is shown.
            if (v != form.kind) funds.type("")
            model.edit { copy(kind = v) }
        })
        if (form.kind == AssetKind.Fund) FundPicker(form.fund, funds, { v -> model.edit { copy(fund = v) } }) { found -> model.edit { if (name.isBlank()) copy(name = found.take(80)) else this } }
        if (form.code == null) QuotePicker(form.quote, read.currency, quotes, state.said(read.codeError)) { v -> model.edit { copy(quote = v) } }
        TextEntry(tr("Nombre"), form.name, { v -> model.edit { copy(name = v) } }, "name", error = state.said(read.nameError), limit = 80, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        if (place.isNew) HolderFields(read.holder, { v -> model.edit { copy(holder = v) } }, state.said(read.holder.error), foreign = true)
    }
}
