package io.creies.keel.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import io.creies.keel.core.design.charts.grid
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.effects.Falling
import io.creies.keel.core.design.effects.Felt
import io.creies.keel.core.design.effects.LocalEffects
import io.creies.keel.core.design.effects.LocalScenery
import io.creies.keel.core.design.effects.rememberClock
import io.creies.keel.core.design.effects.rememberEffects
import io.creies.keel.core.design.effects.rememberScenery
import io.creies.keel.core.design.theme.Feel
import io.creies.keel.core.design.theme.KeelTheme
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.design.theme.sceneOf
import io.creies.keel.core.format.today
import io.creies.keel.login.ui.LoginScreen
import io.creies.keel.login.ui.NewPin
import io.creies.keel.login.ui.PhoneLock
import io.creies.keel.login.ui.PinLock
import io.creies.keel.look.domain.isAdorned
import io.creies.keel.look.domain.wornOn
import io.creies.keel.session.LocalScreenStore
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Session
import io.creies.keel.session.ThemeChoice
import kotlinx.coroutines.delay

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun App(session: Session, gate: Gate, useBars: (dark: Boolean, paper: Color) -> Unit) {
    val theme by session.device.theme.collectAsState()
    val system = isSystemInDarkTheme()
    val dark = if (theme == ThemeChoice.System) system else theme == ThemeChoice.Dark
    val look by session.wardrobe.look.collectAsState()
    val worn = remember(look, gate.day) { look.wornOn(gate.day) }
    val scene = remember(look, gate.day) { sceneOf(worn.theme, look.isAdorned, gate.day) }
    val moves by session.device.effects.collectAsState()
    val spares by session.device.effectsSpare.collectAsState()
    val effects = rememberEffects(moves, spares, needed = scene != null || worn.theme.style.feel == Feel.Spark)
    val clock = rememberClock(runs = effects && scene != null)
    val scenery = rememberScenery(worn.theme, worn.colors, dark, scene, clock)
    LaunchedEffect(Unit) {
        // Keel may stay open from one day to the next.
        while (true) {
            delay(10 * 60_000L)
            gate.day = today()
        }
    }
    val asks by session.device.asksToOpen.collectAsState()
    val hasPin by session.device.hasPin.collectAsState()
    val hidden by session.device.hidden.collectAsState()
    KeelTheme(worn.theme, worn.colors, dark) {
        val paper = palette.paper
        LaunchedEffect(dark, paper) { useBars(dark, paper) }
        CompositionLocalProvider(LocalSession provides session, LocalGate provides gate, LocalHidden provides hidden, LocalScenery provides scenery, LocalEffects provides effects) {
            Felt {
                Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }, color = palette.paper, contentColor = palette.ink) {
                    // The first frame does not wait for it.
                    if (clock.started) Box(Modifier.fillMaxSize().grid())
                    Falling()
                    // Someone else may get in next: nothing of the last screen stays.
                    key(session.key) {
                        val places = rememberSaveableStateHolder()
                        when {
                            !session.hasSession -> {
                                LaunchedEffect(Unit) { gate.forget() }
                                CompositionLocalProvider(LocalScreenStore provides session.screens.of("login")) {
                                    LoginScreen(onIn = { gate.isOpen = true })
                                }
                            }
                            asks && !gate.isOpen -> if (hasPin) PinLock(onOpen = { gate.isOpen = true }) else PhoneLock(onOpen = { gate.isOpen = true })
                            asks && !hasPin -> NewPin(onSkip = { session.device.setAsksToOpen(false) })
                            // What was being typed is still there after unlocking.
                            else -> places.SaveableStateProvider("shell") { Shell() }
                        }
                    }
                }
            }
        }
    }
}
