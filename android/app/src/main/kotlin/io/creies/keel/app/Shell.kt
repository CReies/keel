@file:OptIn(ExperimentalLayoutApi::class)

package io.creies.keel.app

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.creies.keel.bank.domain.formOf
import io.creies.keel.companion.ui.Attendance
import io.creies.keel.companion.ui.Company
import io.creies.keel.companion.ui.Den
import io.creies.keel.companion.ui.Doorway
import io.creies.keel.companion.ui.Drift
import io.creies.keel.companion.ui.FoundEggs
import io.creies.keel.companion.ui.LocalAttendance
import io.creies.keel.companion.ui.Notice
import io.creies.keel.core.design.effects.Floor
import io.creies.keel.core.design.effects.Harbor
import io.creies.keel.core.design.effects.LocalBelow
import io.creies.keel.core.design.effects.LocalHarbor
import io.creies.keel.core.design.effects.Move
import io.creies.keel.core.design.effects.Voyage
import io.creies.keel.core.design.effects.below
import io.creies.keel.core.design.effects.edged
import io.creies.keel.core.design.effects.rememberBehind
import io.creies.keel.core.design.effects.scenery
import io.creies.keel.core.design.effects.seenBehind
import io.creies.keel.core.design.effects.transitionOf
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.language.tr
import io.creies.keel.goals.ui.Celebration
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Navigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.entry
import io.creies.keel.navigation.isForm
import io.creies.keel.session.LocalSession
import io.creies.keel.session.Session
import io.creies.keel.session.screen.LocalScreenStore
import io.creies.keel.transactions.domain.Form
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What there is to tell, one after another. */
private suspend fun Session.tell(bar: SnackbarHostState): Unit = coroutineScope {
    notices.greeting?.let {
        notices.greeting = null
        launch { bar.showSnackbar(it, duration = SnackbarDuration.Long) }
    }
    notices.all.collect { n ->
        if (n.found != null) {
            bar.showSnackbar(FoundEggs(n.found))
            return@collect
        }
        val r = bar.showSnackbar(n.text, if (n.undo != null) tr("Deshacer") else null, duration = if (n.undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
        if (r == SnackbarResult.ActionPerformed) n.undo?.let { undo -> writer.act { undo() } }
    }
}

@Composable
internal fun Shell() {
    val session = LocalSession.current
    val gate = LocalGate.current
    val navigator = rememberSaveable(saver = Navigator.saver) { Navigator() }
    val bar = remember { SnackbarHostState() }
    val clock = scenery?.clock
    LaunchedEffect(clock) { clock?.greet() }
    LaunchedEffect(Unit) {
        session.tell(bar)
    }
    val toRecord = gate.wantsToRecord
    LaunchedEffect(toRecord) {
        if (toRecord == null) return@LaunchedEffect
        navigator.tab(Place.Accounts)
        navigator.open(Place.Record(Form(kind = toRecord.kind), toRecord.since))
        gate.wantsToRecord = null
    }
    LaunchedEffect(gate.wantsToTalk) {
        if (!gate.wantsToTalk) return@LaunchedEffect
        navigator.tab(Place.Banker())
        gate.wantsToTalk = false
    }
    val asked = gate.wantsToReview
    LaunchedEffect(asked) {
        if (asked == null) return@LaunchedEffect
        val desk = withContext(Dispatchers.IO) { session.inbox.load() }
        val accounts = session.accounts.filterNotNull().first()
        val n = desk.notices.find { it.id == asked }
        when {
            n == null || (n.done && n.saved == null) -> navigator.tab(Place.Notices)
            n.done -> navigator.tab(Place.Movements())
            n.movement?.let(desk.memory::of) == null -> navigator.tab(Place.Banker(n.conversation, n.id))
            else -> {
                navigator.tab(Place.Notices)
                navigator.open(Place.Record(formOf(n, accounts, desk.memory, session.suggestions.value), SystemClock.elapsedRealtime()))
            }
        }
        gate.wantsToReview = null
    }
    val due = gate.wantsToPay
    LaunchedEffect(due) {
        if (due == null) return@LaunchedEffect
        navigator.tab(Place.Accounts)
        navigator.open(due)
        gate.wantsToPay = null
    }
    BackHandler(navigator.canGoBack) { navigator.back() }
    val screens = rememberSaveableStateHolder()
    val harbor = remember { Harbor() }
    val attendance = remember { Attendance() }
    val drift = remember { Drift() }
    val den = remember { Den() }
    CompositionLocalProvider(LocalNavigator provides navigator, LocalHarbor provides harbor, LocalAttendance provides attendance) {
        val style = finish
        // In the theme of glass the page goes on behind the bar.
        val floats = style.cards == Cards.Glass
        val hasBar = !navigator.here.isForm && !WindowInsets.isImeVisible
        val behind = rememberBehind(navigator.here)
        val density = LocalDensity.current
        var covered by remember { mutableStateOf(0.dp) }
        Stacked(floats, Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).edged().imePadding()) {
            CompositionLocalProvider(LocalBelow provides if (floats && hasBar) covered else 0.dp) {
            Box(Modifier.fillMaxSize()) {
                Floor(Modifier.align(Alignment.BottomCenter))
                AnimatedContent(
                    navigator.places,
                    Modifier.fillMaxSize().nestedScroll(drift).seenBehind(behind.takeIf { hasBar }),
                    transitionSpec = { transitionOf(moveBetween(initialState, targetState), style) },
                    contentKey = { it.size to it.last()::class },
                    label = "screen",
                ) { places ->
                    screens.SaveableStateProvider(places.entry()) { WithModels(navigator, places.entry()) { Screen(places.last()) } }
                }
                Company(navigator.here, drift, den)
                SnackbarHost(bar, Modifier.align(Alignment.BottomCenter).padding(bottom = below)) { Notice(it) }
                Celebration(session)
                Voyage(Modifier.align(Alignment.BottomCenter).padding(bottom = below))
            }
            }
            Doorway(den)
            if (hasBar) BottomBar(navigator, behind, den, Modifier.onSizeChanged { covered = with(density) { it.height.toDp() } })
        }
    }
}

/** Its models last while the screen is open, also under another one or with the app locked. */
@Composable
private fun WithModels(navigator: Navigator, entry: String, content: @Composable () -> Unit) {
    val models = LocalSession.current.screens
    val store = remember(models, entry) { models.of(entry) }
    DisposableEffect(models, entry) { onDispose { models.keepOnly(navigator.entries) } }
    CompositionLocalProvider(LocalScreenStore provides store, content)
}

/** The page, what goes over everything and, below the page or over its end, the bar. */
@Composable
private fun Stacked(floats: Boolean, modifier: Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { parts, limits ->
    val wide = limits.copy(minWidth = 0, minHeight = 0)
    val bar = parts.getOrNull(2)?.measure(wide)
    val rest = if (floats) limits.maxHeight else limits.maxHeight - (bar?.height ?: 0)
    val page = parts[0].measure(wide.copy(maxHeight = rest.coerceAtLeast(0)))
    val over = parts[1].measure(wide)
    layout(limits.maxWidth, limits.maxHeight) {
        page.place(0, 0)
        over.place(0, 0, zIndex = 1f)
        bar?.place(0, limits.maxHeight - bar.height)
    }
}

/** Those of the bar have nothing between them: going to one is neither forward nor back. */
private fun moveBetween(from: List<Place>, to: List<Place>): Move {
    fun isTab(places: List<Place>) = places.size == 1 || (places.size == 2 && places.last().let { it is Place.Movements || it is Place.Panel || it is Place.Banker })
    return when {
        // From a form to another one, or to the page of what was just created, it goes on.
        to.last().isForm && to.size > from.size -> Move.Up
        from.last().isForm && to.size < from.size -> Move.Down
        isTab(from) && isTab(to) -> Move.Beside
        to.size >= from.size -> Move.Deeper
        else -> Move.Back
    }
}
