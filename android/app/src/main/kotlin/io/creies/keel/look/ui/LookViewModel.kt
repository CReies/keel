package io.creies.keel.look.ui

import androidx.compose.runtime.Composable
import io.creies.keel.look.data.Dresser
import io.creies.keel.look.domain.ADORNMENTS
import io.creies.keel.look.domain.LookPiece
import io.creies.keel.look.domain.LookState
import io.creies.keel.look.domain.WITH_ADORNMENTS
import io.creies.keel.look.domain.WidgetStyle
import io.creies.keel.session.Device
import io.creies.keel.session.ThemeChoice
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.screenModel
import kotlinx.coroutines.flow.StateFlow

/** The synchronized appearance and the preferences that stay on this phone. */
class LookViewModel(
    val state: StateFlow<LookState>, private val dresser: Dresser, private val device: Device, private val notices: Notices,
) : ScreenModel() {
    val mode = device.theme
    val effects = device.effects
    val spares = device.effectsSpare
    val widgetStyle = device.widgetStyle

    fun setTheme(value: ThemeChoice) = device.setTheme(value)
    fun setEffects(value: Boolean) = device.setEffects(value)
    fun setSpare(value: Boolean) = device.setEffectsSpare(value)
    fun hide(value: Boolean) = device.hide(value)
    fun setWidgetStyle(value: WidgetStyle) = device.setWidgetStyle(value)

    fun follow(sync: Boolean) = dresser.follow(sync)
    fun adorn(enabled: Boolean) = dresser.change(mapOf(ADORNMENTS to if (enabled) WITH_ADORNMENTS else null))
    fun change(changes: Map<String, LookPiece?>) = dresser.change(changes)
    fun announce(text: String, undo: Map<String, LookPiece?>?) {
        notices.say(text, undo?.let { { dresser.change(it) } })
    }
}

@Composable
internal fun lookModel() = screenModel { LookViewModel(wardrobe.look, dresser, device, notices) }
