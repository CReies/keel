package io.creies.keel.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.timeOf
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession

/** On every screen: that what is seen may be old, and what is still to be sent. */
@Composable
internal fun ConnectionNotice(place: Place) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val connection by session.connection.state.collectAsState()
    val queued by session.outbox.list.collectAsState()
    val waiting = queued.filter { !it.discarded }
    val stuck = waiting.count { !it.isSendable }
    val pending = if (connection.online) stuck else waiting.size
    AnimatedVisibility(!connection.online || pending > 0) {
        Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
            Column(Modifier.padding(horizontal = Edge, vertical = 10.dp), Arrangement.spacedBy(4.dp)) {
                if (!connection.online) {
                    Text("Sin conexión con Keel.", fontWeight = Strong, modifier = Modifier.testTag("offline"))
                    val seen = connection.seenAt / 1000
                    val at = if (seen == 0L) "" else "Ves los datos de las ${timeOf(seen)}${dayOf(seen).let { if (it == today()) "" else " del ${shortDate(it)}" }}".removeSuffix(".") + ". "
                    Muted("${at}Lo que registres se envía cuando vuelva.")
                }
                if (pending > 0) {
                    val text = if (stuck > 0) "${pluralize(stuck, "movimiento")} por revisar" else "${pluralize(pending, "movimiento")} por enviar"
                    if (place is Place.Movements) Text(text, fontWeight = Strong)
                    else Text(text, Modifier.clickable { navigator.tab(Place.Movements()) }.padding(vertical = 8.dp), color = palette.accent, fontWeight = Strong)
                }
            }
            Rule()
        }
    }
}
