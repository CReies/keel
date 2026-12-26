package io.creies.keel.accounts.ui

import androidx.compose.ui.graphics.vector.ImageVector
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.design.components.Pictures

fun iconOf(kind: AccountKind): ImageVector = when (kind) {
    AccountKind.Bank -> Pictures.Bank
    AccountKind.Wallet -> Pictures.Phone
    AccountKind.Cash -> Pictures.Cash
    AccountKind.Platform -> Pictures.Wallet
    AccountKind.Card -> Pictures.Card
    AccountKind.Investment -> Pictures.Growth
    AccountKind.Loan -> Pictures.Loan
}
