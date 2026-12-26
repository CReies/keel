package io.creies.keel.loans.domain

import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.today
import kotlinx.serialization.Serializable

@Serializable
internal data class LoanForm(
    val direction: LoanDirection = LoanDirection.Borrowed,
    val name: String = "",
    val currency: Currency = Currency.COP,
    val amount: String = "",
    val date: String = today(),
    val annual: String = "",
    val due: String? = null,
    val money: MoneyForm = MoneyForm(),
    /** Null until edited: an older cached loan may not know its installment. */
    val installment: String? = null,
)
