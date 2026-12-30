package io.creies.keel.investments.ui.asset

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.formatDecimal
import io.creies.keel.core.format.shortDate
import io.creies.keel.core.format.symbol
import io.creies.keel.core.language.tr
import io.creies.keel.investments.domain.AssetQuote
import io.creies.keel.session.screen.rememberAsked

/** The plugin that knows the price, and how it calls what someone has. Without any, nothing is asked. */
@Composable
internal fun QuotePicker(value: AssetQuote?, currency: Currency, model: QuoteViewModel, error: String?, onChange: (AssetQuote?) -> Unit) {
    val state by model.state.collectAsState()
    rememberAsked { model.load() }
    val source = state.sources.find { it.id == value?.plugin }
    if (state.sources.isEmpty() && value == null) return
    fun change(next: AssetQuote?) {
        model.forget()
        onChange(next)
    }
    val gone = listOfNotNull(value?.takeIf { source == null }?.let { Option<String?>(it.plugin, tr("Un plugin que ya no está")) })
    Pick(
        tr("Precio"), listOf(Option<String?>(null, tr("Lo escribo yo"))) + state.sources.map { Option<String?>(it.id, tr("Lo trae {name}", "name" to it.name)) } + gone, value?.plugin,
        { v -> change(v?.let { AssetQuote(it, value?.code.orEmpty()) }) }, "quote-source",
    )
    if (value == null) return
    TextEntry(
        tr("Código"), value.code, { change(value.copy(code = it)) }, "quote-code", help = source?.prices?.let { tr("Como lo escribe su fuente. Por ejemplo, {example}.", "example" to it.example) }, error = error,
        limit = 40, keyboard = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false),
    )
    if (source != null) Action(if (state.busy) tr("Preguntando…") else tr("Probar el código"), Modifier.testTag("try-quote"), enabled = !state.busy && value.code.isNotBlank()) { model.tryIt(value, currency) }
    state.error?.let { Problem(it) }
    state.found?.let { Text(tr("Cada unidad vale {symbol}\u00a0{value} el {date}.", "symbol" to currency.symbol, "value" to formatDecimal(it.price), "date" to shortDate(it.date))) }
}
