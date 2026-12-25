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
)
