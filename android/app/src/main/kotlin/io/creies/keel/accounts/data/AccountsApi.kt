package io.creies.keel.accounts.data

import io.creies.keel.accounts.domain.Account
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.accounts.domain.NewAccount
import io.creies.keel.accounts.domain.Reconciliation
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.json
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

class AccountsApi(private val http: Http) {
    suspend fun accounts() = http.get(ListSerializer(Account.serializer()), "/accounts")

    suspend fun addAccount(d: NewAccount) = http.write(Account.serializer(), "POST", "/accounts", NewAccount.serializer(), d)

    suspend fun changeAccount(a: Account, name: String, kind: AccountKind, chargesGmf: Boolean, archived: Boolean) = http.write(
        Account.serializer(), "PUT", "/accounts/${a.id}",
        buildJsonObject {
            put("version", a.version)
            put("name", name)
            put("kind", json.encodeToJsonElement(AccountKind.serializer(), kind))
            put("charges_gmf", chargesGmf)
            put("archived", archived)
        },
    )

    suspend fun reconcile(account: String, date: String, balance: Long?) =
        http.get(Reconciliation.serializer(), "/accounts/$account/reconciliation?date=$date${balance?.let { "&balance=$it" }.orEmpty()}")

    suspend fun close(account: String, date: String, balance: Long) = http.write(
        Account.serializer(), "POST", "/accounts/$account/closings",
        buildJsonObject {
            put("date", date)
            put("balance", balance)
        },
    )

    suspend fun reopenClosing(account: String, date: String) = http.write(Account.serializer(), "DELETE", "/accounts/$account/closings/$date")
}
