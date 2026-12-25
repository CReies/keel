package io.creies.keel.loans.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.format.Currency
import io.creies.keel.loans.domain.Loan
import io.creies.keel.loans.domain.MoneyForm
import io.creies.keel.loans.domain.MoneyReading
import io.creies.keel.loans.domain.Source
import io.creies.keel.loans.domain.label
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.TransactionKind
import io.creies.keel.transactions.ui.MovementPicker

/** The money may already be in an account: then it is said whether it is the same. */
internal const val ALREADY = "loan_money_recorded"

@Composable
internal fun loanOf(id: String, title: String): Loan? {
    val navigator = LocalNavigator.current
    val list by LocalSession.current.plans.loans.collectAsState()
    val l = list?.find { it.id == id }
    if (l == null) Column {
        Header(title, onBack = navigator::back, close = true)
        if (list == null) Loading() else Empty("Ese préstamo no existe.")
    }
    return l
}

/** Which account the money moved from or to, or which movement it already is. */
@Composable
internal fun MoneyFields(
    read: MoneyReading, onChange: (MoneyForm) -> Unit, label: String, currency: Currency, kind: TransactionKind, error: String?, isRepeated: Boolean,
    /** The answer when the money did not go through any account. */
    none: String? = null,
) {
    val form = read.form
    val options = read.options.map { Option<Pair<Source, String?>>(Source.Account to it.id, it.name) } +
        Option(Source.Existing to null, "Ya está en mis movimientos") +
        listOfNotNull(none?.let { Option(Source.None to null, it) })
    val chosen = if (form.source == Source.Account && read.account == null) null else form.source to read.account?.id
    Pick(label, listOfNotNull(Option<Pair<Source, String?>?>(null, "Elige…").takeIf { chosen == null }) + options, chosen, { v -> if (v != null) onChange(form.copy(source = v.first, account = v.second, repeated = false)) }, "money")
    if (read.isExisting) MovementPicker(kind, currency, form.movement?.id, { onChange(form.copy(movement = it)) }, error)
    else if (isRepeated || form.repeated) Check("Es otro movimiento distinto", form.repeated, Modifier.testTag("repeated")) { onChange(form.copy(repeated = it)) }
}
