package io.creies.keel.look.ui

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
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.effects.rememberStill
import io.creies.keel.core.design.theme.Scene
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.isDark
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.design.theme.sceneOf
import io.creies.keel.core.design.theme.seasonOf
import io.creies.keel.core.format.today
import io.creies.keel.look.domain.ADORNMENTS
import io.creies.keel.look.domain.Outfit
import io.creies.keel.look.domain.WITH_ADORNMENTS
import io.creies.keel.look.domain.gallery
import io.creies.keel.look.domain.isAdorned
import io.creies.keel.look.domain.worn
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.session.ThemeChoice
import io.creies.keel.settings.ui.Part
import io.creies.keel.settings.ui.Way

@Composable
fun LookSettings() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val haptic = LocalHapticFeedback.current
    val mode by session.device.theme.collectAsState()
    val look by session.wardrobe.look.collectAsState()
    val all = remember(look) { look.gallery }
    val worn = remember(look) { look.worn.id }
    Part("Tema") {
        all.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), Arrangement.spacedBy(16.dp)) {
                pair.forEach { o -> Card(o, o.id == worn, sceneOf(o.theme, look.isAdorned, null), Modifier.weight(1f)) { navigator.open(Place.EditLook(o.id, now())) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        Muted("Toca un tema para cambiar sus colores o guardar uno tuyo.")
        Check("Usar el mismo tema en todos mis dispositivos", look.sync, Modifier.testTag("sync-look")) {
            haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            session.dresser.follow(it)
        }
    }
    Part("Adornos y efectos") {
        val now = remember { seasonOf(today()).scene.label }
        Check("Adornos de temporada en cualquier tema", look.isAdorned, Modifier.testTag("adornments")) {
            haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            session.dresser.change(mapOf(ADORNMENTS to if (it) WITH_ADORNMENTS else null))
        }
        Muted("Ahora, $now. El tema Estaciones ya los trae.")
        val effects by session.device.effects.collectAsState()
        val spares by session.device.effectsSpare.collectAsState()
        Check("Efectos en movimiento", effects, Modifier.testTag("effects")) {
            haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            session.device.setEffects(it)
        }
        if (effects) Check("Apagarlos con el ahorro de batería", spares, Modifier.testTag("effects-saver"), session.device::setEffectsSpare)
        Muted(if (rememberStill()) "Tu celular tiene quitadas las animaciones: los efectos están apagados." else "Lo que cae, brilla o se mece. Solo en este celular.")
    }
    Part("Modo") {
        Segment(ThemeChoice.entries.map { it to it.label }, mode, session.device::setTheme)
        Muted("El modo es solo de este celular.")
    }
    Part("Montos") { Check("Ocultar los montos", LocalHidden.current, onChange = session.device::hide) }
    Way("Widget", "Registra desde la pantalla de inicio. Elige su estilo", Pictures.Phone, "widget") { navigator.open(Place.WidgetStyles) }
}

@Composable
private fun Card(o: Outfit, on: Boolean, scene: Scene?, modifier: Modifier, onClick: () -> Unit) {
    val ring = RoundedCornerShape(finish.corners.card + 5.dp)
    Column(
        modifier.clip(ring).clickable(onClickLabel = "Personalizar", role = Role.Button, onClick = onClick).semantics { selected = on }.testTag("look-${if (o.mine) "mine" else o.id}"),
        Arrangement.spacedBy(2.dp),
    ) {
        Column(Modifier.border(3.dp, if (on) palette.accent else Color.Transparent, ring).padding(5.dp)) { MiniScreen(o.theme, o.colors, isDark, scene) }
        Text(o.name, Modifier.padding(horizontal = 5.dp), fontWeight = Strong)
        Muted(if (on) "En uso" else if (o.mine) "Tuyo" else "De Keel", Modifier.padding(start = 5.dp, end = 5.dp, bottom = 5.dp))
    }
}
