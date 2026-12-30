package io.creies.keel.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.creies.keel.accounts.ui.AccountScreen
import io.creies.keel.accounts.ui.AccountsScreen
import io.creies.keel.accounts.ui.EditAccountScreen
import io.creies.keel.accounts.ui.ReconcileScreen
import io.creies.keel.bank.ui.BanksScreen
import io.creies.keel.bank.ui.EditBankScreen
import io.creies.keel.bank.ui.LearnedScreen
import io.creies.keel.bank.ui.NoticesScreen
import io.creies.keel.banker.domain.BotService
import io.creies.keel.banker.ui.BankerScreen
import io.creies.keel.banker.ui.BotScreen
import io.creies.keel.banker.ui.SetUpBankerScreen
import io.creies.keel.budgets.ui.BudgetsScreen
import io.creies.keel.budgets.ui.EditBudgetScreen
import io.creies.keel.cards.ui.CardScreen
import io.creies.keel.cards.ui.CardsScreen
import io.creies.keel.cards.ui.ConfigureScreen
import io.creies.keel.cards.ui.StatementScreen
import io.creies.keel.categories.ui.CategoriesScreen
import io.creies.keel.categories.ui.EditCategoryScreen
import io.creies.keel.goals.ui.CloseGoalScreen
import io.creies.keel.goals.ui.EditGoalScreen
import io.creies.keel.goals.ui.GoalScreen
import io.creies.keel.goals.ui.GoalsScreen
import io.creies.keel.goals.ui.ShareGoalScreen
import io.creies.keel.importing.ui.ImportScreen
import io.creies.keel.installments.ui.InstallmentsScreen
import io.creies.keel.investments.ui.CorrectCashScreen
import io.creies.keel.investments.ui.InvestmentScreen
import io.creies.keel.investments.ui.InvestmentsScreen
import io.creies.keel.investments.ui.asset.AssetScreen
import io.creies.keel.investments.ui.asset.EditAssetScreen
import io.creies.keel.investments.ui.asset.OperateScreen
import io.creies.keel.investments.ui.cdt.CdtScreen
import io.creies.keel.investments.ui.cdt.EditCdtScreen
import io.creies.keel.investments.ui.cdt.ReceiveCdtScreen
import io.creies.keel.investments.ui.prices.WritePriceScreen
import io.creies.keel.investments.ui.prices.WriteRateScreen
import io.creies.keel.loans.ui.EditLoanScreen
import io.creies.keel.loans.ui.LoanInterestScreen
import io.creies.keel.loans.ui.LoanScreen
import io.creies.keel.loans.ui.LoansScreen
import io.creies.keel.loans.ui.PayLoanScreen
import io.creies.keel.look.ui.EditLookScreen
import io.creies.keel.look.ui.WidgetScreen
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.isForm
import io.creies.keel.panel.ui.CategoryScreen
import io.creies.keel.panel.ui.PanelScreen
import io.creies.keel.people.ui.ChangePasswordScreen
import io.creies.keel.people.ui.InviteScreen
import io.creies.keel.people.ui.UserScreen
import io.creies.keel.people.ui.UsersScreen
import io.creies.keel.region.ui.RegionScreen
import io.creies.keel.schedules.ui.CalendarScreen
import io.creies.keel.schedules.ui.ConfirmScreen
import io.creies.keel.schedules.ui.EditScheduleScreen
import io.creies.keel.schedules.ui.NewPriceScreen
import io.creies.keel.schedules.ui.ScheduleScreen
import io.creies.keel.schedules.ui.SchedulesScreen
import io.creies.keel.settings.ui.BackupsScreen
import io.creies.keel.settings.ui.LicensesScreen
import io.creies.keel.settings.ui.SettingsPageScreen
import io.creies.keel.settings.ui.SettingsScreen
import io.creies.keel.transactions.ui.MovementsScreen
import io.creies.keel.transactions.ui.RecordScreen

@Composable
internal fun Screen(place: Place) {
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
            Place.Discord -> BotScreen(BotService.Discord)
            Place.Telegram -> BotScreen(BotService.Telegram)
            Place.Licenses -> LicensesScreen()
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
            Place.Banks -> BanksScreen()
            is Place.EditBank -> EditBankScreen(place)
            is Place.EditRegion -> RegionScreen(place)
            is Place.Record -> RecordScreen(place.form)
            Place.Cards -> CardsScreen()
            Place.Installments -> InstallmentsScreen()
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
