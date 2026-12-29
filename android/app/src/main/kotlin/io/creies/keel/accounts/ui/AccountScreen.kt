package io.creies.keel.accounts.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.creies.keel.accounts.domain.AccountKind
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.BigFigure
import io.creies.keel.core.design.components.Buttons
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession
import io.creies.keel.transactions.domain.Filter
import io.creies.keel.transactions.ui.TransactionList

@Composable
fun AccountScreen(id: String) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val accounts by session.accounts.collectAsState(null)
    val account = accounts?.find { it.id == id }
    Header(account?.name.orEmpty(), onBack = navigator::back)
    if (account == null) return if (accounts == null) Loading() else Empty(tr("Esa cuenta no existe."))
    TransactionList(Filter(account = id)) {
        Column(Modifier.padding(horizontal = Edge)) {
            BigFigure(account.value, account.currency)
            Reconciled(account)
            Buttons {
                Action(tr("Cuadrar"), Modifier.testTag("reconcile-link")) { navigator.open(Place.Reconcile(id)) }
                if (account.kind != AccountKind.Loan) Action(tr("Editar"), Modifier.testTag("edit-account"), Look.Quiet) { navigator.open(Place.EditAccount(id, isNew = false, account.kind, now())) }
            }
        }
    }
}
