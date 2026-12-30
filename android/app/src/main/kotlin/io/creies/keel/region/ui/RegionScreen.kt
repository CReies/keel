package io.creies.keel.region.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.LongPick
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.components.byName
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.NumberStyle
import io.creies.keel.core.format.fullLabel
import io.creies.keel.core.format.here
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.region.domain.RegionForm
import io.creies.keel.region.domain.RegionOptions
import io.creies.keel.region.domain.RegionReading
import io.creies.keel.region.domain.allZones
import io.creies.keel.region.domain.countryName
import io.creies.keel.region.domain.zoneName
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.FormState
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.Unseen
import io.creies.keel.session.screen.rememberAsked
import io.creies.keel.session.screen.screenModel

private val TITLE = tr("País y moneda")

/** Whoever has not said where they are starts from what fits their phone. */
@Composable
fun RegionScreen(place: Place.EditRegion) {
    val navigator = LocalNavigator.current
    val regions = LocalSession.current.regions
    val options by regions.options.collectAsState()
    val asked = rememberAsked { regions.askOptions() }
    val known = options
    if (known == null) {
        Header(TITLE, onBack = navigator::back, close = true)
        return Unseen(asked)
    }
    val model = screenModel { draft -> RegionViewModel(if (here.chosen) here.region else known.proposal, known.countries, tools, draft) { regions.save(it) } }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    FormPage(
        TITLE, tr("Guardar"), navigator::back, model::save,
        state.attempt.busy, state.attempt.error, isIncomplete = state.attempt.submitted && !state.read.isReady, isOffline = !state.isOnline,
    ) {
        PlaceFields(state.form, known, model)
        TaxFields(state, model)
    }
}

@Composable
private fun PlaceFields(form: RegionForm, options: RegionOptions, model: RegionViewModel) {
    val own = options.countries.find { it.region.country == form.country }?.zones.orEmpty()
    LongPick(
        tr("País"), form.country?.let(::countryName) ?: tr("Otro"), form.country,
        { options.countries.map { Option(it.region.country, countryName(it.region.country)) }.byName() + Option(null, tr("Otro")) },
        model::choose, "country", help = tr("Pone lo demás. Puedes cambiar cada cosa."),
    )
    LongPick(
        tr("Moneda principal"), form.currency.fullLabel, form.currency, { Currency.entries.map { Option(it, it.fullLabel) }.byName() },
        { v -> model.edit { copy(currency = v) } }, "main-currency", help = tr("En ella se suman tus totales. Tus movimientos no cambian."),
    )
    // Those of the country first. Whoever lives elsewhere also finds theirs.
    LongPick(
        tr("Zona horaria"), zoneName(form.zone), form.zone, { own.map { Option(it, zoneName(it)) } + (allZones() - own.toSet()).map { Option(it, zoneName(it)) }.byName() },
        { v -> model.edit { copy(zone = v) } }, "zone",
    )
    Pick(tr("Números"), NumberStyle.entries.map { Option(it, it.sample) }, form.numbers, { v -> model.edit { copy(numbers = v) } }, "numbers")
}

@Composable
private fun TaxFields(state: FormState<RegionForm, RegionReading>, model: RegionViewModel) {
    val form = state.form
    Check(tr("Impuesto por transacción"), form.taxed, Modifier.testTag("taxed")) { v -> model.edit { copy(taxed = v) } }
    if (!form.taxed) return
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextEntry(tr("Nombre"), form.taxName, { v -> model.edit { copy(taxName = v) } }, "tax-name", Modifier.weight(1f), error = state.said(state.read.nameError), limit = 60)
        TextEntry(
            tr("Porcentaje"), form.percent, { v -> model.edit { copy(percent = v) } }, "tax-percent", Modifier.weight(1f), error = state.said(state.read.percentError),
            limit = 9, keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }
    Muted(tr("Se cobra en las cuentas en {currency}. Cambiarlo no toca lo ya registrado.", "currency" to model.taxedIn.one))
}
