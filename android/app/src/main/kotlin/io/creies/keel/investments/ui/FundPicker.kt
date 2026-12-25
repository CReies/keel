package io.creies.keel.investments.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.network.ApiError
import io.creies.keel.investments.domain.Fund
import io.creies.keel.investments.domain.tidy
import io.creies.keel.session.LocalSession
import kotlinx.coroutines.delay

/** The participation is recognized by the value of its unit, which the platform also shows. */
@Composable
internal fun FundPicker(value: String?, onChange: (String?) -> Unit, onName: (String) -> Unit) {
    val client = LocalSession.current.client
    var text by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Fund>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val wanted = text.trim()
    LaunchedEffect(wanted) {
        error = null
        found = null
        if (wanted.length < 3) return@LaunchedEffect
        delay(300)
        try {
            found = client.investments.funds(wanted)
        } catch (e: ApiError) {
            error = e.message
        }
    }
    TextEntry("Buscar el fondo", text, { text = it }, "fund-search", help = "Con el nombre o la entidad. Su valor se actualiza solo desde datos públicos.", placeholder = "acciones", limit = 80)
    if (wanted.length > 2) {
        val list = found
        when {
            error != null -> Problem(error.orEmpty())
            list == null -> Muted("Buscando…")
            list.isEmpty() -> Muted("Ningún fondo coincide. Puedes escribir su precio a mano.")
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
                            Muted("${f.entity}. Participación ${f.participation}, unidad a $\u00a0${formatDecimal(f.price)} el ${shortDate(f.date)}")
                        }
                    }
                }
            }
        }
    }
    if (value != null) Action("Mejor escribir el precio a mano", look = Look.Quiet) { onChange(null) }
}
