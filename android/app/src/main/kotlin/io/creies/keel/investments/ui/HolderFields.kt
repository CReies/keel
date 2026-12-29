package io.creies.keel.investments.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.creies.keel.accounts.domain.cashAccounts
import io.creies.keel.core.design.components.CurrencyPick
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.NumberEntry
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.PLACES
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.HolderForm
import io.creies.keel.investments.domain.HolderReading
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.session.LocalSession

/** Something of an investment that may not be known yet, or no longer exist. */
@Composable
fun MissingForm(title: String, isKnown: Boolean) {
    val navigator = LocalNavigator.current
    Header(title, onBack = navigator::back, close = true)
    if (isKnown) Empty(tr("Esa inversión no existe.")) else Loading()
}

@Composable
fun HolderFields(read: HolderReading, onChange: (HolderForm) -> Unit, error: String?, /** Whether it can be in another currency. */ foreign: Boolean = false) {
    val form = read.form
    if (read.options.isNotEmpty()) Pick(
        tr("Cuenta de inversión"), read.options.map { Option<String?>(it.id, it.name) } + Option(null, tr("Otra…")), read.chosen?.id,
        { v -> onChange(form.copy(account = v, isNew = v == null)) }, "holder",
    )
    if (read.chosen != null) return
    TextEntry(
        tr("Banco o plataforma"), form.name, { onChange(form.copy(name = it)) }, "holder-name", help = tr("Keel le crea su cuenta de inversión."), error = error,
        limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Words),
    )
    if (foreign) CurrencyPick(form.currency) { onChange(form.copy(currency = it)) }
}

/** Which account the money leaves from or arrives at. Empty: it is in the investment account. */
@Composable
fun MoneyAccount(label: String, stays: String, currency: Currency, chosen: String?, onChange: (String?) -> Unit) {
    val accounts by LocalSession.current.accounts.collectAsState(null)
    Pick(label, cashAccounts(accounts.orEmpty(), currency).map { Option<String?>(it.id, it.name) } + Option(null, stays), chosen, onChange, "money")
}

/** With up to eight decimals. */
@Composable
fun DecimalEntry(label: String, value: String, onChange: (String) -> Unit, tag: String, help: String? = null, error: String? = null, large: Boolean = false) =
    NumberEntry(label, value, onChange, tag, help = help, error = error, large = large, places = PLACES)
