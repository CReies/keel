package io.creies.keel.investments.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.said
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.HolderForm
import io.creies.keel.investments.domain.HolderReading
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.jsonSaver
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

@Composable
fun EditAssetScreen(place: Place.EditAsset) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val assets by session.investments.assets.collectAsState()
    val accounts by session.accounts.collectAsState(null)
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val a = if (place.isNew) null else assets[place.id]?.asset ?: return MissingForm("Editar inversión", isKnown = false)
    var kind by rememberSaveable { mutableStateOf(a?.kind ?: AssetKind.Fund) }
    var name by rememberSaveable { mutableStateOf(a?.name.orEmpty()) }
    var fund by rememberSaveable { mutableStateOf(a?.fundCode) }
    var holderForm by rememberSaveable(stateSaver = jsonSaver(HolderForm.serializer())) { mutableStateOf(HolderForm(place.account)) }
    val holder = remember(holderForm, accounts) { HolderReading(holderForm, accounts.orEmpty()) }
    val nameError = "Escribe un nombre para reconocerla.".takeIf { name.isBlank() }
    val isReady = nameError == null && (a != null || holder.error == null)
    FormPage(
        if (a == null) "Agregar fondo o acción" else "Editar inversión", "Guardar", navigator::back,
        {
            saving.save(isReady, { if (a != null) navigator.leave(place) else if (navigator.here == place) navigator.replace(Place.AssetPage(place.id)) }) {
                val code = fund.takeIf { kind == AssetKind.Fund }
                val d = if (a != null) session.client.investments.changeAsset(a, name.trim(), kind, code) else session.client.investments.addAsset(place.id, holder.holder(), name.trim(), kind, code)
                session.investments.saw(d)
                session.notices.say("Inversión guardada")
                // It is already saved: if the source does not answer now, it will later.
                if (code != null && code != a?.fundCode) try {
                    session.client.investments.refreshPrices()
                } catch (_: ApiError) {
                }
            }
        },
        saving.busy, saving.error, isIncomplete = saving.submitted && !isReady, isOffline = !connection.online,
    ) {
        Segment(AssetKind.entries.map { it to it.label }, kind, { kind = it })
        if (kind == AssetKind.Fund) FundPicker(fund, { fund = it }) { if (name.isBlank()) name = it.take(80) }
        TextEntry("Nombre", name, { name = it }, "name", error = saving.said(nameError), limit = 80, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        if (a == null) HolderFields(holder, { holderForm = it }, saving.said(holder.error), foreign = true)
    }
}
