package io.creies.keel.investments.ui.asset

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Badge
import io.creies.keel.core.design.components.Icons
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.symbol
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.tidy

/** The participation is recognized by the value of its unit, which the platform also shows. */
@Composable
internal fun FundPicker(value: String?, model: FundSearchViewModel, onChange: (String?) -> Unit, onName: (String) -> Unit) {
    val state by model.state.collectAsState()
    TextEntry(tr("Buscar el fondo"), state.text, model::type, "fund-search", help = tr("Con el nombre o la entidad. Su valor se actualiza solo desde datos públicos."), placeholder = "acciones", limit = 80)
    if (state.isLongEnough) {
        val list = state.found
        when {
            state.error != null -> Problem(state.error.orEmpty())
            list == null -> Muted(tr("Buscando…"))
            list.isEmpty() -> Muted(tr("Ningún fondo coincide. Puedes escribir su precio a mano."))
            else -> Column(Modifier.selectableGroup()) {
                list.forEach { f ->
                    val on = f.code == value
                    Row(
                        Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton) {
                            onChange(f.code)
                            onName(tidy(f.name))
                        }.padding(vertical = 10.dp).testTag("fund"),
                        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
                    ) {
                        Badge(if (on) Icons.Check else Pictures.Growth, if (on) palette.accent else palette.muted)
                        Column(Modifier.weight(1f)) {
                            Text(tidy(f.name), fontWeight = if (on) Strong else null)
                            Muted(tr("{entity}. Participación {participation}, unidad a {symbol}\u00a0{value} el {date}", "entity" to f.entity, "participation" to f.participation, "symbol" to Currency.COP.symbol, "value" to formatDecimal(f.price), "date" to shortDate(f.date)))
                        }
                    }
                }
            }
        }
    }
    if (value != null) Action(tr("Mejor escribir el precio a mano"), look = Look.Quiet) { onChange(null) }
}
