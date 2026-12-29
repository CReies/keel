package io.creies.keel.bank.domain

import io.creies.keel.accounts.domain.Account
import io.creies.keel.core.language.tr
import io.creies.keel.plugins.domain.NoticeRules
import kotlinx.serialization.Serializable

/** The words go together, separated by commas. */
@Serializable
data class RuleForm(val words: String = "", val account: String? = null, /** Of one that was already there. */ val source: String? = null) {
    val says get() = words.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val error get() = tr("Escribe qué dice el aviso.").takeIf { says.isEmpty() }
}

/** What is chosen about the notifications of an app. Without an account, it is asked the first time. */
@Serializable
data class BankForm(val rules: List<RuleForm>, val ignoresRest: Boolean, val rest: String?) {
    val readsNothing get() = ignoresRest && rules.isEmpty()
    val isReady get() = !readsNothing && rules.all { it.error == null }
}

fun formOf(app: BankApp, accounts: List<Account>, memory: Memory): BankForm {
    fun account(source: String) = accountOf(source, accounts, memory)?.id
    return BankForm(app.rules.map { RuleForm(it.says.joinToString(", "), account(it.source), it.source) }, app.ignoresRest, account(app.label))
}

/** A name for each product that is new, different from those of [others]: Keel remembers its account by it. */
fun BankForm.on(app: BankApp, others: List<BankApp>): BankApp {
    val taken = (others.filter { it.id != app.id } + app).flatMap { a -> a.rules.map { it.source } + a.label }.toMutableSet()
    return app.copy(
        ignoresRest = ignoresRest,
        rules = rules.map { r ->
            val name = "${app.label} ${r.says.first().take(60)}"
            Rule(r.says, r.source ?: generateSequence(1) { it + 1 }.map { if (it == 1) name else "$name $it" }.first { it !in taken }.also { taken += it })
        },
    )
}

/** Two apps may be called the same, and each one has its account. What a plugin says of its notifications comes with it, unless another app already has those names. */
fun newBank(id: String, name: String, others: List<BankApp>, said: List<NoticeRules> = emptyList()): BankApp {
    val label = name.trim().take(60).ifEmpty { id }
    val taken = others.flatMap { a -> a.rules.map { it.source } + a.label }.map { it.lowercase() }
    val rules = said.find { it.app == id }
    if (rules != null && (rules.rules.map { it.source } + rules.label).none { it.lowercase() in taken }) {
        return BankApp(id, rules.label, rules.rules.map { Rule(it.says, it.source) }, rules.ignoresRest)
    }
    return BankApp(id, generateSequence(1) { it + 1 }.map { if (it == 1) label else "$label $it" }.first { it.lowercase() !in taken })
}
