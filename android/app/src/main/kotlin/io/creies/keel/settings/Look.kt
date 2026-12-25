package io.creies.keel.settings

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.creies.keel.LocalKeel
import io.creies.keel.LocalNavigator
import io.creies.keel.Place
import io.creies.keel.now
import io.creies.keel.shared.Check
import io.creies.keel.shared.LocalHidden
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Outfit
import io.creies.keel.shared.Pictures
import io.creies.keel.shared.Segment
import io.creies.keel.shared.Strong
import io.creies.keel.shared.ThemeChoice
import io.creies.keel.shared.finish
import io.creies.keel.shared.isDark
import io.creies.keel.shared.outfits
import io.creies.keel.shared.palette
import io.creies.keel.shared.worn

@Composable
fun LookSettings() {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val haptic = LocalHapticFeedback.current
    val mode by keel.device.theme.collectAsState()
    val look by keel.wardrobe.look.collectAsState()
    val all = remember(look) { look.outfits }
    val worn = remember(look) { look.worn.id }
    Part("Tema") {
        all.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(16.dp)) {
                pair.forEach { o -> Card(o, o.id == worn, Modifier.weight(1f)) { navigator.open(Place.EditLook(o.id, now())) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Muted("Toca un tema para cambiar sus colores o guardar uno tuyo.")
        Check("Usar el mismo tema en todos mis dispositivos", look.sync, Modifier.testTag("sync-look")) {
            haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            keel.followLook(it)
        }
    }
    Part("Modo") {
        Segment(ThemeChoice.entries.map { it to it.label }, mode, keel.device::setTheme)
        Muted("El modo es solo de este celular.")
    }
    Part("Montos") { Check("Ocultar los montos", LocalHidden.current, onChange = keel.device::hide) }
    Way("Widget", "Registra desde la pantalla de inicio. Elige su estilo", Pictures.Phone, "widget") { navigator.open(Place.WidgetStyles) }
}

@Composable
private fun Card(o: Outfit, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ring = RoundedCornerShape(finish.corners.card + 5.dp)
    Column(
        modifier.clip(ring).clickable(onClickLabel = "Personalizar", role = Role.Button, onClick = onClick).semantics { selected = on }.testTag("look-${if (o.mine) "mine" else o.id}"),
        Arrangement.spacedBy(2.dp),
    ) {
        Column(Modifier.border(3.dp, if (on) palette.accent else Color.Transparent, ring).padding(5.dp)) { MiniScreen(o.theme, o.colors, isDark) }
        Text(o.name, Modifier.padding(horizontal = 5.dp), fontWeight = Strong)
        Muted(if (on) "En uso" else if (o.mine) "Tuyo" else "De Keel", Modifier.padding(start = 5.dp, end = 5.dp, bottom = 5.dp))
    }
}
