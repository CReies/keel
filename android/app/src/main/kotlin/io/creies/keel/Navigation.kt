package io.creies.keel

import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import io.creies.keel.api.AccountKind
import io.creies.keel.api.Calendar
import io.creies.keel.api.CategoryKind
import io.creies.keel.api.Currency
import io.creies.keel.api.Filter
import io.creies.keel.api.OperationKind
import io.creies.keel.api.Statement
import io.creies.keel.api.json
import io.creies.keel.panel.Period
import io.creies.keel.settings.SettingsPart
import io.creies.keel.shared.monthOffset
import io.creies.keel.shared.today
import io.creies.keel.transactions.Form as Typed
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** Each screen, with what it needs to open again if the phone closes the app. */
@Serializable
sealed interface Place {
    /** Something to fill in: it covers the bar, and opening it again starts over. `openedAt` is on the clock that starts with the phone. */
    @Serializable
    sealed interface Form : Place {
        val openedAt: Long
    }

    @Serializable
    data object Accounts : Place

    @Serializable
    data class AccountPage(val id: String) : Place

    /** `kind` is the one proposed for a new one. */
    @Serializable
    data class EditAccount(val id: String, val isNew: Boolean, val kind: AccountKind, override val openedAt: Long) : Form

    /** Its balance against that of the bank. */
    @Serializable
    data class Reconcile(val id: String) : Place

    @Serializable
    data object Categories : Place

    @Serializable
    data class EditCategory(val id: String?, val kind: CategoryKind, override val openedAt: Long) : Form

    @Serializable
    data object Backups : Place

    @Serializable
    data object WidgetStyles : Place

    /** Its colors, and its name if it is one of the person. */
    @Serializable
    data class EditLook(val id: String, override val openedAt: Long) : Form

    /** Statements, the history of another app or a CSV. */
    @Serializable
    data object Import : Place

    /** The provider, the key and the limit of the Banker. */
    @Serializable
    data class SetUpBanker(override val openedAt: Long) : Form

    @Serializable
    data object Discord : Place

    /** What the bank charged in a cutoff of a card. */
    @Serializable
    data class Statement(val card: String, val cutoff: String, override val openedAt: Long) : Form

    @Serializable
    data class Movements(val filter: Filter = Filter()) : Place

    @Serializable
    data class Panel(val period: Period = Period.monthOf()) : Place

    /** What was spent inside a main category. */
    @Serializable
    data class CategoryPage(val period: Period, val currency: Currency, val id: String) : Place

    @Serializable
    data class Banker(val conversation: String? = null, /** The one of the bank to be explained. */ val notice: String? = null) : Place

    @Serializable
    data object Settings : Place

    @Serializable
    data class SettingsPage(val part: SettingsPart) : Place

    @Serializable
    data class ChangePassword(override val openedAt: Long) : Form

    /** Those who use this Keel. Only for the administrator, like the next two. */
    @Serializable
    data object Users : Place

    @Serializable
    data class UserPage(val id: String) : Place

    @Serializable
    data class Invite(override val openedAt: Long) : Form

    /** What the banks notified, still to be reviewed. */
    @Serializable
    data object Notices : Place

    /** What Keel learned about them. */
    @Serializable
    data object Learned : Place

    /** When it was opened also measures how long it takes. */
    @Serializable
    data class Record(val form: Typed, override val openedAt: Long) : Form

    /** The limits of the cards and what they charge. */
    @Serializable
    data object Cards : Place

    @Serializable
    data object Installments : Place

    @Serializable
    data class CardPage(val id: String) : Place

    @Serializable
    data class Configure(val card: String, override val openedAt: Long) : Form

    /** What repeats: subscriptions, bills, the salary. */
    @Serializable
    data object Schedules : Place

    @Serializable
    data class SchedulePage(val id: String) : Place

    /** `due` is the date being answered, even if it was paid another day. */
    @Serializable
    data class Confirm(val schedule: String, val due: String, override val openedAt: Long) : Form

    @Serializable
    data class NewPrice(val schedule: String, override val openedAt: Long) : Form

    /** `id` is the one it is born with, so saving it twice does not repeat it. */
    @Serializable
    data class EditSchedule(val id: String, val isNew: Boolean, override val openedAt: Long) : Form

    @Serializable
    data object Calendar : Place

    /** What the user saves for. */
    @Serializable
    data object Goals : Place

    @Serializable
    data class GoalPage(val id: String) : Place

    @Serializable
    data class EditGoal(val id: String, val isNew: Boolean, override val openedAt: Long) : Form

    /** Which part of each account is for it. */
    @Serializable
    data class ShareGoal(val id: String, override val openedAt: Long) : Form

    @Serializable
    data class CloseGoal(val id: String, override val openedAt: Long) : Form

    /** By the first day of the month. */
    @Serializable
    data class Budgets(val month: String = monthOffset(today(), 0)) : Place

    /** Without a category, a new one. */
    @Serializable
    data class EditBudget(val month: String, val category: String?, val currency: Currency, override val openedAt: Long) : Form

    @Serializable
    data object Loans : Place

    @Serializable
    data class LoanPage(val id: String) : Place

    @Serializable
    data class EditLoan(val id: String, val isNew: Boolean, override val openedAt: Long) : Form

    @Serializable
    data class PayLoan(val id: String, override val openedAt: Long) : Form

    /** How much of a payment was interest. */
    @Serializable
    data class LoanInterest(val loan: String, val payment: String, override val openedAt: Long) : Form

    /** Everything invested. */
    @Serializable
    data object Investments : Place

    /** What a single account has. */
    @Serializable
    data class InvestmentPage(val account: String) : Place

    @Serializable
    data class CdtPage(val id: String) : Place

    /** Opens one, corrects it or renews it: `id` is that of the one that is seen afterwards. */
    @Serializable
    data class EditCdt(val id: String, val before: String?, val account: String?, override val openedAt: Long) : Form

    /** The interest of a date or, without one, the end. */
    @Serializable
    data class ReceiveCdt(val cdt: String, val payment: String?, override val openedAt: Long) : Form

    @Serializable
    data class AssetPage(val id: String) : Place

    @Serializable
    data class EditAsset(val id: String, val isNew: Boolean, val account: String?, override val openedAt: Long) : Form

    /** A purchase, a sale or a dividend. Without `operation`, a new one. */
    @Serializable
    data class Operate(val asset: String, val kind: OperationKind, val operation: String?, override val openedAt: Long) : Form

    @Serializable
    data class WritePrice(val asset: String, override val openedAt: Long) : Form

    @Serializable
    data class WriteRate(val currency: Currency, override val openedAt: Long) : Form

    /** The cash of an investment account. */
    @Serializable
    data class CorrectCash(val account: String, override val openedAt: Long) : Form
}

val Place.isForm get() = this is Place.Form

/** Tells apart two of the same kind. */
val Place.opening: String?
    get() = when (this) {
        is Place.Record -> form.id
        is Place.Form -> "$openedAt"
        is Place.SettingsPage -> part.name
        else -> null
    }

/** The clock that starts with the phone: each time a form opens is another one. */
fun now() = SystemClock.elapsedRealtime()

fun <T> jsonSaver(type: KSerializer<T>) = Saver<T, String>(
    save = { json.encodeToString(type, it) },
    restore = { text -> runCatching { json.decodeFromString(type, text) }.getOrNull() },
)

class Navigator(places: List<Place> = listOf(Place.Accounts)) {
    var places by mutableStateOf(places)
        private set
    val here get() = places.last()
    val canGoBack get() = places.size > 1

    fun open(p: Place) {
        places = places + p
    }

    /** The one open, with something changed. */
    fun replace(p: Place) {
        places = places.dropLast(1) + p
    }

    fun back() {
        if (canGoBack) places = places.dropLast(1)
    }

    /** Only if it is still open: saving may end after going back. */
    fun leave(p: Place) {
        if (here == p) back()
    }

    /** From the bar: there is nothing under it but the first screen. */
    fun tab(p: Place) {
        places = if (p == Place.Accounts) listOf(p) else listOf(Place.Accounts, p)
    }

    companion object {
        private val list = ListSerializer(Place.serializer())
        val saver = Saver<Navigator, String>(
            save = { json.encodeToString(list, it.places) },
            restore = { text -> runCatching { Navigator(json.decodeFromString(list, text)) }.getOrNull() },
        )
    }
}
