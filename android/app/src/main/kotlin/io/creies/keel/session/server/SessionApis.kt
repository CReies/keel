package io.creies.keel.session.server

import io.creies.keel.accounts.data.AccountsApi
import io.creies.keel.bank.data.BankMemoryApi
import io.creies.keel.banker.data.AssistantApi
import io.creies.keel.banker.data.BotApi
import io.creies.keel.banker.domain.BotService
import io.creies.keel.budgets.data.BudgetsApi
import io.creies.keel.cards.data.CardsApi
import io.creies.keel.core.network.Http
import io.creies.keel.goals.data.GoalsApi
import io.creies.keel.importing.data.ImportsApi
import io.creies.keel.investments.data.InvestmentsApi
import io.creies.keel.investments.data.RatesApi
import io.creies.keel.language.data.LanguageApi
import io.creies.keel.loans.data.LoansApi
import io.creies.keel.look.data.LookApi
import io.creies.keel.panel.data.PanelApi
import io.creies.keel.people.data.PeopleApi
import io.creies.keel.people.data.SessionApi
import io.creies.keel.plugins.data.PluginsApi
import io.creies.keel.region.data.RegionApi
import io.creies.keel.schedules.data.SchedulesClient
import io.creies.keel.settings.data.BackupsApi
import io.creies.keel.transactions.data.TransactionsClient

/** All feature APIs of a session share its credentials and HTTP connection pool. */
class SessionApis(val http: Http) {
    val session = SessionApi(http)
    val people = PeopleApi(http)
    val transactions = TransactionsClient(http)
    val accounts = AccountsApi(http)
    val rates = RatesApi(http)
    val cards = CardsApi(http)
    val schedules = SchedulesClient(http)
    val goals = GoalsApi(http)
    val budgets = BudgetsApi(http)
    val loans = LoansApi(http)
    val investments = InvestmentsApi(http)
    val panel = PanelApi(http)
    val memory = BankMemoryApi(http)
    val look = LookApi(http)
    val region = RegionApi(http)
    val language = LanguageApi(http)
    val assistant = AssistantApi(http)
    val imports = ImportsApi(http)
    val plugins = PluginsApi(http)
    val backups = BackupsApi(http)

    fun bot(service: BotService) = BotApi(http, service)
}
