package io.creies.keel.region.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.format.here
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.region.domain.proposalText
import io.creies.keel.session.LocalSession
import io.creies.keel.session.form.rememberDoing
import io.creies.keel.session.screen.rememberAsked

/** For who starts: what fits their phone, to take it as it is or to change it. */
@Composable
fun RegionProposal() {
    if (here.chosen) return
    val navigator = LocalNavigator.current
    val regions = LocalSession.current.regions
    val options by regions.options.collectAsState()
    val doing = rememberDoing()
    rememberAsked { regions.askOptions() }
    val proposal = options?.proposal ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 20.dp).testTag("region-proposal"), Arrangement.spacedBy(8.dp)) {
        Title(tr("¿Dónde llevas tus cuentas?"))
        Text(proposalText(proposal))
        Buttons {
            // Where Keel already is, there is nothing to accept.
            if (proposal != here.region) Action(tr("Sí, ahí"), Modifier.testTag("take-region"), Look.Strong, !doing.busy) { doing.run { regions.save(proposal) } }
            Action(tr("Cambiar"), Modifier.testTag("change-region")) { navigator.open(Place.EditRegion(now())) }
        }
    }
}
