package io.creies.keel.navigation

import android.os.SystemClock
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.monthOffset
import io.creies.keel.core.format.today
import io.creies.keel.investments.domain.AssetKind
import io.creies.keel.investments.domain.OperationKind
import io.creies.keel.panel.domain.Period
import io.creies.keel.settings.domain.SettingsPart
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.domain.Form as Typed
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How an app already installed wrote them, from when they were next to it. The open screens are read again after an update. */
private const val NAMED = "io.creies.keel.Place"

/** Each screen, with what it needs to open again if the phone closes the app. */
@Serializable
sealed interface Place {
    /** Something to fill in: it covers the bar, and opening it again starts over. `openedAt` is on the clock that starts with the phone. */
    @Serializable
    sealed interface Form : Place {
        val openedAt: Long
    }

    @Serializable
    @SerialName("$NAMED.Accounts")
    data object Accounts : Place

    @Serializable
    @SerialName("$NAMED.AccountPage")
    data class AccountPage(val id: String) : Place

    /** `kind` is the one proposed for a new one. */
    @Serializable
    @SerialName("$NAMED.EditAccount")
    data class EditAccount(val id: String, val isNew: Boolean, val kind: AccountKind, override val openedAt: Long) : Form

    /** Its balance against that of the bank. */
    @Serializable
    @SerialName("$NAMED.Reconcile")
    data class Reconcile(val id: String) : Place

    @Serializable
    @SerialName("$NAMED.Categories")
    data object Categories : Place

    @Serializable
    @SerialName("$NAMED.EditCategory")
    data class EditCategory(val id: String?, val kind: CategoryKind, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.Backups")
    data object Backups : Place

    @Serializable
    @SerialName("$NAMED.WidgetStyles")
    data object WidgetStyles : Place

    /** Its colors, and its name if it is one of the person. */
    @Serializable
    @SerialName("$NAMED.EditLook")
    data class EditLook(val id: String, override val openedAt: Long) : Form

    /** Statements, the history of another app or a CSV. */
    @Serializable
    @SerialName("$NAMED.Import")
    data object Import : Place

    /** The provider, the key and the limit of the Banker. */
    @Serializable
    @SerialName("$NAMED.SetUpBanker")
    data class SetUpBanker(override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.Discord")
    data object Discord : Place

    @Serializable
    @SerialName("$NAMED.Telegram")
    data object Telegram : Place

    /** The notices of what others made and Keel uses. */
    @Serializable
    @SerialName("$NAMED.Licenses")
    data object Licenses : Place

    /** What the bank charged in a cutoff of a card. */
    @Serializable
    @SerialName("$NAMED.Statement")
    data class Statement(val card: String, val cutoff: String, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.Movements")
    data class Movements(val filter: Filter = Filter()) : Place

    @Serializable
    @SerialName("$NAMED.Panel")
    data class Panel(val period: Period = Period.monthOf()) : Place

    /** What was spent inside a main category. */
    @Serializable
    @SerialName("$NAMED.CategoryPage")
    data class CategoryPage(val period: Period, val currency: Currency, val id: String) : Place

    @Serializable
    @SerialName("$NAMED.Banker")
    data class Banker(val conversation: String? = null, /** The one of the bank to be explained. */ val notice: String? = null) : Place

    @Serializable
    @SerialName("$NAMED.Settings")
    data object Settings : Place

    @Serializable
    @SerialName("$NAMED.SettingsPage")
    data class SettingsPage(val part: SettingsPart) : Place

    @Serializable
    @SerialName("$NAMED.ChangePassword")
    data class ChangePassword(override val openedAt: Long) : Form

    /** Those who use this Keel. Only for the administrator, like the next two. */
    @Serializable
    @SerialName("$NAMED.Users")
    data object Users : Place

    @Serializable
    @SerialName("$NAMED.UserPage")
    data class UserPage(val id: String) : Place

    @Serializable
    @SerialName("$NAMED.Invite")
    data class Invite(override val openedAt: Long) : Form

    /** What the banks notified, still to be reviewed. */
    @Serializable
    @SerialName("$NAMED.Notices")
    data object Notices : Place

    /** Which apps are read. */
    @Serializable
    @SerialName("$NAMED.Banks")
    data object Banks : Place

    /** Which account each notification of an app belongs to. */
    @Serializable
    @SerialName("$NAMED.EditBank")
    data class EditBank(val id: String, override val openedAt: Long) : Form

    /** The country of the person, its currency and what depends on them. */
    @Serializable
    @SerialName("$NAMED.EditRegion")
    data class EditRegion(override val openedAt: Long) : Form

    /** What Keel learned about them. */
    @Serializable
    @SerialName("$NAMED.Learned")
    data object Learned : Place

    /** When it was opened also measures how long it takes. */
    @Serializable
    @SerialName("$NAMED.Record")
    data class Record(val form: Typed, override val openedAt: Long) : Form

    /** The limits of the cards and what they charge. */
    @Serializable
    @SerialName("$NAMED.Cards")
    data object Cards : Place

    @Serializable
    @SerialName("$NAMED.Installments")
    data object Installments : Place

    @Serializable
    @SerialName("$NAMED.CardPage")
    data class CardPage(val id: String) : Place

    @Serializable
    @SerialName("$NAMED.Configure")
    data class Configure(val card: String, override val openedAt: Long) : Form

    /** What repeats: subscriptions, bills, the salary. */
    @Serializable
    @SerialName("$NAMED.Schedules")
    data object Schedules : Place

    @Serializable
    @SerialName("$NAMED.SchedulePage")
    data class SchedulePage(val id: String) : Place

    /** `due` is the date being answered, even if it was paid another day. */
    @Serializable
    @SerialName("$NAMED.Confirm")
    data class Confirm(val schedule: String, val due: String, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.NewPrice")
    data class NewPrice(val schedule: String, override val openedAt: Long) : Form

    /** `id` is the one it is born with, so saving it twice does not repeat it. */
    @Serializable
    @SerialName("$NAMED.EditSchedule")
    data class EditSchedule(val id: String, val isNew: Boolean, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.Calendar")
    data object Calendar : Place

    /** What the user saves for. */
    @Serializable
    @SerialName("$NAMED.Goals")
    data object Goals : Place

    @Serializable
    @SerialName("$NAMED.GoalPage")
    data class GoalPage(val id: String) : Place

    @Serializable
    @SerialName("$NAMED.EditGoal")
    data class EditGoal(val id: String, val isNew: Boolean, override val openedAt: Long) : Form

    /** Which part of each account is for it. */
    @Serializable
    @SerialName("$NAMED.ShareGoal")
    data class ShareGoal(val id: String, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.CloseGoal")
    data class CloseGoal(val id: String, override val openedAt: Long) : Form

    /** By the first day of the month. */
    @Serializable
    @SerialName("$NAMED.Budgets")
    data class Budgets(val month: String = monthOffset(today(), 0)) : Place

    /** Without a category, a new one. */
    @Serializable
    @SerialName("$NAMED.EditBudget")
    data class EditBudget(val month: String, val category: String?, val currency: Currency, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.Loans")
    data object Loans : Place

    @Serializable
    @SerialName("$NAMED.LoanPage")
    data class LoanPage(val id: String) : Place

    @Serializable
    @SerialName("$NAMED.EditLoan")
    data class EditLoan(val id: String, val isNew: Boolean, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.PayLoan")
    data class PayLoan(val id: String, override val openedAt: Long) : Form

    /** How much of a payment was interest. */
    @Serializable
    @SerialName("$NAMED.LoanInterest")
    data class LoanInterest(val loan: String, val payment: String, override val openedAt: Long) : Form

    /** Everything invested. */
    @Serializable
    @SerialName("$NAMED.Investments")
    data object Investments : Place

    /** What a single account has. */
    @Serializable
    @SerialName("$NAMED.InvestmentPage")
    data class InvestmentPage(val account: String) : Place

    @Serializable
    @SerialName("$NAMED.CdtPage")
    data class CdtPage(val id: String) : Place

    /** Opens one, corrects it or renews it: `id` is that of the one that is seen afterwards. */
    @Serializable
    @SerialName("$NAMED.EditCdt")
    data class EditCdt(val id: String, val before: String?, val account: String?, override val openedAt: Long) : Form

    /** The interest of a date or, without one, the end. */
    @Serializable
    @SerialName("$NAMED.ReceiveCdt")
    data class ReceiveCdt(val cdt: String, val payment: String?, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.AssetPage")
    data class AssetPage(val id: String) : Place

    /** `kind` is the one proposed for a new one. */
    @Serializable
    @SerialName("$NAMED.EditAsset")
    data class EditAsset(val id: String, val isNew: Boolean, val account: String?, override val openedAt: Long, val kind: AssetKind = AssetKind.Fund) : Form

    /** A purchase, a sale or a dividend. Without `operation`, a new one. */
    @Serializable
    @SerialName("$NAMED.Operate")
    data class Operate(val asset: String, val kind: OperationKind, val operation: String?, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.WritePrice")
    data class WritePrice(val asset: String, override val openedAt: Long) : Form

    @Serializable
    @SerialName("$NAMED.WriteRate")
    data class WriteRate(val currency: Currency, override val openedAt: Long) : Form

    /** The cash of an investment account. */
    @Serializable
    @SerialName("$NAMED.CorrectCash")
    data class CorrectCash(val account: String, override val openedAt: Long) : Form
}

val Place.isForm get() = this is Place.Form

/** Tells apart two of the same kind. Those that change while open, as the month of the panel, are still the same one. */
val Place.opening: String?
    get() = when (this) {
        is Place.Record -> form.id
        is Place.Form -> "$openedAt"
        is Place.SettingsPage -> part.name
        is Place.AccountPage -> id
        is Place.Reconcile -> id
        is Place.CategoryPage -> "$currency $id"
        is Place.UserPage -> id
        is Place.CardPage -> id
        is Place.SchedulePage -> id
        is Place.GoalPage -> id
        is Place.LoanPage -> id
        is Place.InvestmentPage -> account
        is Place.CdtPage -> id
        is Place.AssetPage -> id
        else -> null
    }

/** The clock that starts with the phone: each time a form opens is another one. */
fun now() = SystemClock.elapsedRealtime()
