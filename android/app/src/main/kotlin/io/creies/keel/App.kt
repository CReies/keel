@file:OptIn(ExperimentalLayoutApi::class)

package io.creies.keel

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import io.creies.keel.accounts.AccountScreen
import io.creies.keel.accounts.AccountsScreen
import io.creies.keel.banker.BankerScreen
import io.creies.keel.login.LockScreen
import io.creies.keel.login.LoginScreen
import io.creies.keel.settings.SettingsScreen
import io.creies.keel.shared.Action
import io.creies.keel.shared.Edge
import io.creies.keel.shared.KeelTheme
import io.creies.keel.shared.LocalHidden
import io.creies.keel.shared.Look
import io.creies.keel.shared.Muted
import io.creies.keel.shared.Rule
import io.creies.keel.shared.Strong
import io.creies.keel.shared.ThemeChoice
import io.creies.keel.shared.dayOf
import io.creies.keel.shared.palette
import io.creies.keel.shared.pluralize
import io.creies.keel.shared.shortDate
import io.creies.keel.shared.timeOf
import io.creies.keel.shared.today
import io.creies.keel.transactions.Form
import io.creies.keel.transactions.MovementsScreen
import io.creies.keel.transactions.RecordScreen

val LocalKeel = staticCompositionLocalOf<Keel> { error("without Keel") }
val LocalGate = staticCompositionLocalOf<Gate> { error("without the activity") }
val LocalNavigator = staticCompositionLocalOf<Navigator> { error("without a navigator") }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun App(keel: Keel, gate: Gate, useBars: (dark: Boolean) -> Unit) {
    val theme by keel.device.theme.collectAsState()
    val system = isSystemInDarkTheme()
    val dark = if (theme == ThemeChoice.System) system else theme == ThemeChoice.Dark
    LaunchedEffect(dark) { useBars(dark) }
    val loggedIn by keel.device.isLoggedIn.collectAsState()
    val asks by keel.device.asksToOpen.collectAsState()
    val hidden by keel.device.hidden.collectAsState()
    val places = rememberSaveableStateHolder()
    KeelTheme(dark) {
        CompositionLocalProvider(LocalKeel provides keel, LocalGate provides gate, LocalHidden provides hidden) {
            Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }, color = palette.paper, contentColor = palette.ink) {
                when {
                    !loggedIn -> {
                        // Someone else may get in next: nothing of the last screen stays.
                        LaunchedEffect(Unit) { places.removeState("shell") }
                        LoginScreen(onIn = { gate.isOpen = true })
                    }
                    asks && !gate.isOpen -> LockScreen(onOpen = { gate.isOpen = true })
                    // What was being typed is still there after unlocking.
                    else -> places.SaveableStateProvider("shell") { Shell() }
                }
            }
        }
    }
}

@Composable
private fun Shell() {
    val keel = LocalKeel.current
    val gate = LocalGate.current
    val navigator = rememberSaveable(saver = Navigator.saver) { Navigator() }
    val bar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        keel.notices.collect { n ->
            val r = bar.showSnackbar(n.text, if (n.undo != null) "Deshacer" else null, duration = if (n.undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) n.undo?.let { undo -> keel.act { undo() } }
        }
    }
    val since = gate.wantsToRecord
    LaunchedEffect(since) {
        if (since == null) return@LaunchedEffect
        navigator.tab(Place.Accounts)
        navigator.open(Place.Record(Form(), since))
        gate.wantsToRecord = null
    }
    BackHandler(navigator.canGoBack) { navigator.back() }
    val screens = rememberSaveableStateHolder()
    CompositionLocalProvider(LocalNavigator provides navigator) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).imePadding()) {
            Box(Modifier.weight(1f)) {
                AnimatedContent(
                    navigator.places,
                    transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(90)) },
                    contentKey = { it.size to it.last()::class },
                    label = "screen",
                ) { places ->
                    val here = places.last()
                    screens.SaveableStateProvider("${places.size} ${here::class.simpleName} ${(here as? Place.Record)?.form?.id}") { Screen(here) }
                }
                SnackbarHost(bar, Modifier.align(Alignment.BottomCenter))
            }
            if (navigator.here !is Place.Record && !WindowInsets.isImeVisible) BottomBar(navigator)
        }
    }
}

@Composable
private fun Screen(place: Place) {
    Column(Modifier.fillMaxSize()) {
        if (place !is Place.Record) ConnectionNotice(place)
        when (place) {
            Place.Accounts -> AccountsScreen()
            is Place.AccountPage -> AccountScreen(place.id)
            is Place.Movements -> MovementsScreen(place.filter)
            is Place.Banker -> BankerScreen(place.conversation)
            Place.Settings -> SettingsScreen()
            is Place.Record -> RecordScreen(place.form, place.openedAt)
        }
    }
}

@Composable
private fun BottomBar(navigator: Navigator) {
    val root = navigator.places.getOrNull(1) ?: Place.Accounts
    Column(Modifier.navigationBarsPadding()) {
        Rule()
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
            Tab("Cuentas", root !is Place.Movements && root !is Place.Banker) { navigator.tab(Place.Accounts) }
            Tab("Movimientos", root is Place.Movements) { navigator.tab(Place.Movements()) }
            Tab("Banker", root is Place.Banker) { navigator.tab(Place.Banker()) }
            Action("Registrar", Modifier.testTag("record"), Look.Strong) { navigator.open(Place.Record(Form(), SystemClock.elapsedRealtime())) }
        }
    }
}

@Composable
private fun RowScope.Tab(name: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.weight(if (name.length > 8) 1.3f else 1f).selectable(on, role = Role.Tab, onClick = onClick).heightIn(min = 48.dp), Alignment.Center) {
        Text(name, color = if (on) palette.ink else palette.muted, fontWeight = if (on) Strong else null, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium, maxLines = 1)
    }
}

/** On every screen: that what is seen may be old, and what is still to be sent. */
@Composable
private fun ConnectionNotice(place: Place) {
    val keel = LocalKeel.current
    val navigator = LocalNavigator.current
    val connection by keel.connection.collectAsState()
    val queued by keel.outbox.list.collectAsState()
    val waiting = queued.filter { !it.discarded }
    val stuck = waiting.count { !it.isSendable }
    val pending = if (connection.online) stuck else waiting.size
    if (connection.online && pending == 0) return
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
