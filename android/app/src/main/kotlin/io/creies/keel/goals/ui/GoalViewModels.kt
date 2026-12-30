package io.creies.keel.goals.ui

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.currenciesOf
import io.creies.keel.core.format.Currency
import io.creies.keel.core.language.tr
import io.creies.keel.goals.domain.CloseForm
import io.creies.keel.goals.domain.CloseReading
import io.creies.keel.goals.domain.Goal
import io.creies.keel.goals.domain.GoalAccount
import io.creies.keel.goals.domain.GoalData
import io.creies.keel.goals.domain.GoalForm
import io.creies.keel.goals.domain.GoalList
import io.creies.keel.goals.domain.GoalReading
import io.creies.keel.goals.domain.GoalShare
import io.creies.keel.goals.domain.Purchase
import io.creies.keel.goals.domain.ShareDraft
import io.creies.keel.goals.domain.closeFormOf
import io.creies.keel.goals.domain.draftOf
import io.creies.keel.goals.domain.find
import io.creies.keel.goals.domain.formOf
import io.creies.keel.goals.domain.readShares
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.DELETE
import io.creies.keel.session.form.FormModel
import io.creies.keel.session.form.PageModel
import io.creies.keel.session.form.Tools
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

const val REOPEN = "reopen"

/** What is done with a goal from its page. */
class GoalViewModel(tools: Tools, private val sendReopen: suspend (id: String) -> Unit, private val sendDelete: suspend (Goal) -> Unit) : PageModel(tools) {
    fun reopen(g: Goal) = tasks.run(REOPEN) {
        sendReopen(g.id)
        notices.say(tr("Objetivo abierto de nuevo"))
    }

    fun delete(g: Goal) = tasks.run(DELETE) {
        sendDelete(g)
        notices.say(tr("{name} eliminado", "name" to g.name))
    }
}

/** What the form of a goal means, with what is spent in a month in its currency. */
class EditGoalReading(val goal: Goal?, val read: GoalReading, val expenses: Long?, val currencies: List<Currency>)

class EditGoalViewModel(
    private val place: Place.EditGoal, private val goals: StateFlow<GoalList?>, accounts: Flow<List<Account>?>, tools: Tools, draft: String?,
    private val send: suspend (goal: Goal?, id: String, currency: Currency, data: GoalData) -> Unit,
) : FormModel<GoalForm, EditGoalReading>(tools, GoalForm.serializer(), draft, { formOf(goals.value?.find(place.id).takeIf { !place.isNew }) }) {
    private val accounts = accounts.whileOpen()

    init {
        follow(goals, this.accounts)
    }

    override fun read(form: GoalForm): EditGoalReading {
        val expenses = goals.value?.totals?.find { it.currency == form.currency }?.monthlyExpenses?.takeIf { it > 0 }
        // Once added it is in the list, but this is still the form of a new one.
        val goal = if (place.isNew) null else goals.value?.find(place.id)
        return EditGoalReading(goal, GoalReading(form, expenses), expenses, currenciesOf(accounts.value.orEmpty(), form.currency))
    }

    fun save() {
        val (goal, read) = state.value.read.let { it.goal to it.read }
        submit.save(read.isReady) {
            send(goal, place.id, read.form.currency, read.data(editing = goal != null))
            notices.say(tr("Objetivo guardado"))
        }
    }
}

/** What each account is asked for. Nothing if one of them cannot be read. */
class ShareReading(val accounts: List<GoalAccount>, val shares: List<GoalShare>?)

class ShareGoalViewModel(private val opened: Goal, private val goals: StateFlow<GoalList?>, tools: Tools, draft: String?, private val send: suspend (Goal, List<GoalShare>) -> Unit) :
    FormModel<Map<String, ShareDraft>, ShareReading>(
        tools, MapSerializer(String.serializer(), ShareDraft.serializer()), draft,
        { accountsOf(opened, goals.value).associate { a -> a.accountId to draftOf(opened.places.find { it.accountId == a.accountId }?.share) } },
    ) {
    init {
        follow(goals)
    }

    override fun read(form: Map<String, ShareDraft>) = ShareReading(accountsOf(opened, goals.value), readShares(form))

    fun change(account: String, to: ShareDraft) = edit { this + (account to to) }

    fun save() {
        val shares = state.value.read.shares
        val goal = goals.value?.find(opened.id) ?: opened
        submit.save(shares != null) {
            send(goal, shares!!)
            notices.say(tr("Reparto guardado"))
        }
    }
}

private fun accountsOf(g: Goal, all: GoalList?) = all?.accounts.orEmpty().filter { it.currency == g.currency }

class CloseGoalViewModel(
    private val opened: Goal, private val goals: StateFlow<GoalList?>, accounts: Flow<List<Account>?>, tools: Tools, draft: String?,
    private val send: suspend (id: String, date: String, purchase: Purchase?) -> Unit, private val reopen: suspend (id: String) -> Unit,
) : FormModel<CloseForm, CloseReading>(tools, CloseForm.serializer(), draft, { closeFormOf(opened) }) {
    private val accounts = accounts.whileOpen()

    init {
        follow(goals, this.accounts)
    }

    private fun goal() = goals.value?.find(opened.id) ?: opened

    override fun read(form: CloseForm) = CloseReading(form, goal(), accounts.value.orEmpty())

    fun save() {
        val (form, read) = state.value
        val goal = goal()
        submit.save(read.isReady) {
            send(goal.id, form.date, read.purchase())
            notices.say(tr("{name} terminado", "name" to goal.name)) {
                reopen(goal.id)
                notices.say(tr("Objetivo abierto de nuevo"))
            }
        }
    }
}
