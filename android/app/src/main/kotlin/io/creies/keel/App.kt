@file:OptIn(ExperimentalLayoutApi::class)

package io.creies.keel

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.creies.keel.accounts.AccountScreen
import io.creies.keel.accounts.AccountsScreen
import io.creies.keel.accounts.EditAccountScreen
import io.creies.keel.accounts.ReconcileScreen
import io.creies.keel.bank.LearnedScreen
import io.creies.keel.bank.NoticesScreen
import io.creies.keel.bank.formOf
import io.creies.keel.banker.BankerScreen
import io.creies.keel.banker.DiscordScreen
import io.creies.keel.banker.SetUpBankerScreen
import io.creies.keel.budgets.BudgetsScreen
import io.creies.keel.budgets.EditBudgetScreen
import io.creies.keel.cards.CardScreen
import io.creies.keel.cards.CardsScreen
import io.creies.keel.cards.ConfigureScreen
import io.creies.keel.cards.StatementScreen
import io.creies.keel.core.design.charts.grid
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.LocalHidden
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.effects.Behind
import io.creies.keel.core.design.effects.Falling
import io.creies.keel.core.design.effects.Felt
import io.creies.keel.core.design.effects.Floor
import io.creies.keel.core.design.effects.LocalBelow
import io.creies.keel.core.design.effects.LocalEffects
import io.creies.keel.core.design.effects.LocalScenery
import io.creies.keel.core.design.effects.Move
import io.creies.keel.core.design.effects.below
import io.creies.keel.core.design.effects.edged
import io.creies.keel.core.design.effects.haloAlpha
import io.creies.keel.core.design.effects.pane
import io.creies.keel.core.design.effects.rememberBehind
import io.creies.keel.core.design.effects.rememberClock
import io.creies.keel.core.design.effects.rememberEffects
import io.creies.keel.core.design.effects.rememberScenery
import io.creies.keel.core.design.effects.scenery
import io.creies.keel.core.design.effects.seenBehind
import io.creies.keel.core.design.effects.transitionOf
import io.creies.keel.core.design.theme.Cards
import io.creies.keel.core.design.theme.Feel
import io.creies.keel.core.design.theme.KeelTheme
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.design.theme.sceneOf
import io.creies.keel.core.format.dayOf
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.timeOf
import io.creies.keel.core.format.today
import io.creies.keel.goals.CloseGoalScreen
import io.creies.keel.goals.EditGoalScreen
import io.creies.keel.goals.GoalScreen
import io.creies.keel.goals.GoalsScreen
import io.creies.keel.goals.ShareGoalScreen
import io.creies.keel.importing.ImportScreen
import io.creies.keel.investments.AssetScreen
import io.creies.keel.investments.CdtScreen
import io.creies.keel.investments.CorrectCashScreen
import io.creies.keel.investments.EditAssetScreen
import io.creies.keel.investments.EditCdtScreen
import io.creies.keel.investments.InvestmentScreen
import io.creies.keel.investments.InvestmentsScreen
import io.creies.keel.investments.OperateScreen
import io.creies.keel.investments.ReceiveCdtScreen
import io.creies.keel.investments.WritePriceScreen
import io.creies.keel.investments.WriteRateScreen
import io.creies.keel.loans.EditLoanScreen
import io.creies.keel.loans.LoanInterestScreen
import io.creies.keel.loans.LoanScreen
import io.creies.keel.loans.LoansScreen
import io.creies.keel.loans.PayLoanScreen
import io.creies.keel.login.LoginScreen
import io.creies.keel.login.NewPin
import io.creies.keel.login.PhoneLock
import io.creies.keel.login.PinLock
import io.creies.keel.panel.CategoryScreen
import io.creies.keel.panel.PanelScreen
import io.creies.keel.schedules.CalendarScreen
import io.creies.keel.schedules.ConfirmScreen
import io.creies.keel.schedules.EditScheduleScreen
import io.creies.keel.schedules.NewPriceScreen
import io.creies.keel.schedules.ScheduleScreen
import io.creies.keel.schedules.SchedulesScreen
import io.creies.keel.settings.BackupsScreen
import io.creies.keel.settings.CategoriesScreen
import io.creies.keel.settings.ChangePasswordScreen
import io.creies.keel.settings.EditCategoryScreen
import io.creies.keel.settings.EditLookScreen
import io.creies.keel.settings.InviteScreen
import io.creies.keel.settings.SettingsPageScreen
import io.creies.keel.settings.SettingsScreen
import io.creies.keel.settings.UserScreen
import io.creies.keel.settings.UsersScreen
import io.creies.keel.settings.WidgetScreen
import io.creies.keel.shared.ThemeChoice
import io.creies.keel.shared.isAdorned
import io.creies.keel.shared.wornOn
import io.creies.keel.transactions.Form
import io.creies.keel.transactions.MovementsScreen
import io.creies.keel.transactions.RecordScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val LocalKeel = staticCompositionLocalOf<Keel> { error("without Keel") }
val LocalGate = staticCompositionLocalOf<Gate> { error("without the activity") }
val LocalNavigator = staticCompositionLocalOf<Navigator> { error("without a navigator") }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun App(keel: Keel, gate: Gate, useBars: (dark: Boolean, paper: Color) -> Unit) {
    val theme by keel.device.theme.collectAsState()
    val system = isSystemInDarkTheme()
    val dark = if (theme == ThemeChoice.System) system else theme == ThemeChoice.Dark
    val look by keel.wardrobe.look.collectAsState()
    val worn = remember(look, gate.day) { look.wornOn(gate.day) }
    val scene = remember(look, gate.day) { sceneOf(worn.theme, look.isAdorned, gate.day) }
    val moves by keel.device.effects.collectAsState()
    val spares by keel.device.effectsSpare.collectAsState()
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
    val asks by keel.device.asksToOpen.collectAsState()
    val hasPin by keel.device.hasPin.collectAsState()
    val hidden by keel.device.hidden.collectAsState()
    KeelTheme(worn.theme, worn.colors, dark) {
        val paper = palette.paper
        LaunchedEffect(dark, paper) { useBars(dark, paper) }
        CompositionLocalProvider(LocalKeel provides keel, LocalGate provides gate, LocalHidden provides hidden, LocalScenery provides scenery, LocalEffects provides effects) {
            Felt {
                Surface(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }, color = palette.paper, contentColor = palette.ink) {
                    // The first frame does not wait for it.
                    if (clock.started) Box(Modifier.fillMaxSize().grid())
                    Falling()
                    // Someone else may get in next: nothing of the last screen stays.
                    key(keel.key) {
                        val places = rememberSaveableStateHolder()
                        when {
                            !keel.hasSession -> {
                                LaunchedEffect(Unit) { gate.forget() }
                                LoginScreen(onIn = { gate.isOpen = true })
                            }
                            asks && !gate.isOpen -> if (hasPin) PinLock(onOpen = { gate.isOpen = true }) else PhoneLock(onOpen = { gate.isOpen = true })
                            asks && !hasPin -> NewPin(onSkip = { keel.device.setAsksToOpen(false) })
                            // What was being typed is still there after unlocking.
                            else -> places.SaveableStateProvider("shell") { Shell() }
                        }
                    }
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
    val clock = scenery?.clock
    LaunchedEffect(clock) { clock?.greet() }
    LaunchedEffect(Unit) {
        keel.greeting?.let {
            keel.greeting = null
            launch { bar.showSnackbar(it, duration = SnackbarDuration.Long) }
        }
        keel.notices.collect { n ->
            val r = bar.showSnackbar(n.text, if (n.undo != null) "Deshacer" else null, duration = if (n.undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) n.undo?.let { undo -> keel.act { undo() } }
        }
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
        val desk = withContext(Dispatchers.IO) { keel.inbox.load() }
        val accounts = keel.accounts.filterNotNull().first()
        val n = desk.notices.find { it.id == asked }
        when {
            n == null || (n.done && n.saved == null) -> navigator.tab(Place.Notices)
            n.done -> navigator.tab(Place.Movements())
            n.movement?.let(desk.memory::of) == null -> navigator.tab(Place.Banker(n.conversation, n.id))
            else -> {
                navigator.tab(Place.Notices)
                navigator.open(Place.Record(formOf(n, accounts, desk.memory, keel.suggestions.value), SystemClock.elapsedRealtime()))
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
    CompositionLocalProvider(LocalNavigator provides navigator) {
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
                    Modifier.fillMaxSize().seenBehind(behind.takeIf { hasBar }),
                    transitionSpec = { transitionOf(moveBetween(initialState, targetState), style) },
                    contentKey = { it.size to it.last()::class },
                    label = "screen",
                ) { places ->
                    val here = places.last()
                    screens.SaveableStateProvider("${places.size} ${here::class.simpleName} ${here.opening}") { Screen(here) }
                }
                SnackbarHost(bar, Modifier.align(Alignment.BottomCenter).padding(bottom = below))
            }
            }
            if (hasBar) BottomBar(navigator, behind, Modifier.onSizeChanged { covered = with(density) { it.height.toDp() } })
        }
    }
}

/** The page and, below it or over its end, the bar. */
@Composable
private fun Stacked(over: Boolean, modifier: Modifier, content: @Composable () -> Unit) = Layout(content, modifier) { parts, limits ->
    val wide = limits.copy(minWidth = 0, minHeight = 0)
    val bar = parts.getOrNull(1)?.measure(wide)
    val rest = if (over) limits.maxHeight else limits.maxHeight - (bar?.height ?: 0)
    val page = parts[0].measure(wide.copy(maxHeight = rest.coerceAtLeast(0)))
    layout(limits.maxWidth, limits.maxHeight) {
        page.place(0, 0)
        bar?.place(0, limits.maxHeight - bar.height)
    }
}

@Composable
private fun Screen(place: Place) {
    Column(Modifier.fillMaxSize()) {
        if (!place.isForm) ConnectionNotice(place)
        when (place) {
            Place.Accounts -> AccountsScreen()
            is Place.AccountPage -> AccountScreen(place.id)
            is Place.EditAccount -> EditAccountScreen(place)
            is Place.Reconcile -> ReconcileScreen(place.id)
            Place.Categories -> CategoriesScreen()
            is Place.EditCategory -> EditCategoryScreen(place)
            Place.Backups -> BackupsScreen()
            Place.WidgetStyles -> WidgetScreen()
            is Place.EditLook -> EditLookScreen(place)
            Place.Import -> ImportScreen()
            is Place.SetUpBanker -> SetUpBankerScreen(place)
            Place.Discord -> DiscordScreen()
            is Place.Statement -> StatementScreen(place)
            is Place.Movements -> MovementsScreen(place.filter)
            is Place.Panel -> PanelScreen(place.period)
            is Place.CategoryPage -> CategoryScreen(place)
            is Place.Banker -> BankerScreen(place.conversation, place.notice)
            Place.Settings -> SettingsScreen()
            is Place.SettingsPage -> SettingsPageScreen(place.part)
            is Place.ChangePassword -> ChangePasswordScreen(place)
            Place.Users -> UsersScreen()
            is Place.UserPage -> UserScreen(place.id)
            is Place.Invite -> InviteScreen(place)
            Place.Notices -> NoticesScreen()
            Place.Learned -> LearnedScreen()
            is Place.Record -> RecordScreen(place.form, place.openedAt)
            Place.Cards -> CardsScreen()
            is Place.CardPage -> CardScreen(place.id)
            is Place.Configure -> ConfigureScreen(place)
            Place.Schedules -> SchedulesScreen()
            is Place.SchedulePage -> ScheduleScreen(place.id)
            is Place.Confirm -> ConfirmScreen(place)
            is Place.NewPrice -> NewPriceScreen(place)
            is Place.EditSchedule -> EditScheduleScreen(place)
            Place.Calendar -> CalendarScreen()
            Place.Goals -> GoalsScreen()
            is Place.GoalPage -> GoalScreen(place.id)
            is Place.EditGoal -> EditGoalScreen(place)
            is Place.ShareGoal -> ShareGoalScreen(place)
            is Place.CloseGoal -> CloseGoalScreen(place)
            is Place.Budgets -> BudgetsScreen(place.month)
            is Place.EditBudget -> EditBudgetScreen(place)
            Place.Loans -> LoansScreen()
            is Place.LoanPage -> LoanScreen(place.id)
            is Place.EditLoan -> EditLoanScreen(place)
            is Place.PayLoan -> PayLoanScreen(place)
            is Place.LoanInterest -> LoanInterestScreen(place)
            Place.Investments -> InvestmentsScreen()
            is Place.InvestmentPage -> InvestmentScreen(place.account)
            is Place.CdtPage -> CdtScreen(place.id)
            is Place.EditCdt -> EditCdtScreen(place)
            is Place.ReceiveCdt -> ReceiveCdtScreen(place)
            is Place.AssetPage -> AssetScreen(place.id)
            is Place.EditAsset -> EditAssetScreen(place)
            is Place.Operate -> OperateScreen(place)
            is Place.WritePrice -> WritePriceScreen(place)
            is Place.WriteRate -> WriteRateScreen(place)
            is Place.CorrectCash -> CorrectCashScreen(place)
        }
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

@Composable
private fun BottomBar(navigator: Navigator, behind: Behind?, modifier: Modifier) {
    val root = navigator.places.getOrNull(1) ?: Place.Accounts
    val haptic = LocalHapticFeedback.current
    val round = finish.corners.bar
    val cards = finish.cards
    val around = when {
        cards == Cards.Glass -> Modifier.navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 8.dp).pane(behind, round)
        round == 0.dp -> (scenery?.let { Modifier.background(if (it.isOwn) palette.sheet else palette.paper) } ?: Modifier).navigationBarsPadding()
        else -> Modifier.clip(RoundedCornerShape(topStart = round, topEnd = round)).background(palette.sheet).navigationBarsPadding()
    }
    val lit = cards == Cards.Lit
    val light = palette.accent.copy(alpha = haloAlpha * 0.6f)
    // The light of the line falls on the page, above it.
    val shining = if (!lit) Modifier else Modifier.drawBehind {
        val up = 12.dp.toPx()
        drawRect(Brush.verticalGradient(listOf(light.copy(alpha = 0f), light), -up, 0f), Offset(0f, -up), Size(size.width, up))
    }
    Column(modifier.then(shining).then(around)) {
        if (lit) Rule(palette.accent, finish.border)
        if (round == 0.dp && !lit) Rule()
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Tab("Cuentas", Pictures.Wallet, root !is Place.Movements && root !is Place.Panel && root !is Place.Banker) { navigator.tab(Place.Accounts) }
            Tab("Movimientos", Pictures.Entries, root is Place.Movements) { navigator.tab(Place.Movements()) }
            Box(Modifier.weight(1f), Alignment.Center) {
                IconAction(Pictures.Plus, "Registrar", Modifier.size(56.dp, 48.dp).testTag("record"), strong = true) {
                    haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                    navigator.open(Place.Record(Form(), SystemClock.elapsedRealtime()))
                }
            }
            Tab("Panel", Pictures.Pie, root is Place.Panel) { navigator.tab(Place.Panel()) }
            Tab("Banker", Pictures.Chat, root is Place.Banker) { navigator.tab(Place.Banker()) }
        }
    }
}

@Composable
private fun RowScope.Tab(name: String, icon: ImageVector, on: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(if (on) palette.ink else palette.muted, label = "tab")
    val pill by animateColorAsState(if (on) palette.track else palette.track.copy(alpha = 0f), label = "pill")
    Column(
        Modifier.weight(1f).selectable(on, role = Role.Tab, onClick = onClick).heightIn(min = 52.dp),
        Arrangement.spacedBy(2.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.background(pill, CircleShape).padding(horizontal = 14.dp, vertical = 3.dp).size(22.dp), color)
        Text(name, color = color, fontWeight = if (on) Strong else null, fontSize = 12.sp, maxLines = 1, softWrap = false)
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
