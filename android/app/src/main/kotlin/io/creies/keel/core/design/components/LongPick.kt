package io.creies.keel.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.design.theme.finish
import io.creies.keel.core.design.theme.palette
import io.creies.keel.core.format.Currency
import io.creies.keel.core.format.fullLabel
import io.creies.keel.core.format.label
import io.creies.keel.core.format.mainCurrency
import io.creies.keel.core.format.sorted
import io.creies.keel.core.language.tr
import java.text.Normalizer

private val MARKS = Regex("""\p{M}+""")

/** Without accents nor capital letters: `bogota` finds Bogotá. */
fun bare(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(MARKS, "").lowercase()

/** Like [Pick], for a list too long to go through: it opens on its own and finds what is typed. The options are only made then. */
@Composable
fun <T> LongPick(label: String, name: String, chosen: T, options: () -> List<Option<T>>, onPick: (T) -> Unit, tag: String, help: String? = null) {
    var open by remember { mutableStateOf(false) }
    Labelled(label, help = help) { PickBox(label, name, open, tag) { open = true } }
    if (!open) return
    val all = remember { options().map { it to bare(it.name) } }
    var sought by remember { mutableStateOf("") }
    val found = remember(sought) { bare(sought.trim()).let { text -> all.filter { text in it.second }.map { it.first } } }
    // It opens where the chosen one is, and what is found starts at the top.
    val list = remember(sought) { LazyListState(if (sought.isBlank()) found.indexOfFirst { it.value == chosen }.coerceAtLeast(0) else 0) }
    Dialog({ open = false }) {
        // It is another window: the tests see the names of this one only if it also says so.
        Column(Modifier.semantics { testTagsAsResourceId = true }.fillMaxWidth().clip(finish.control).background(palette.sheet).padding(16.dp), Arrangement.spacedBy(12.dp)) {
            TextEntry(tr("Buscar"), sought, { sought = it }, "$tag-search", limit = 40)
            // Always as tall, not to move while typing. With the keyboard there is less room.
            LazyColumn(Modifier.weight(1f, fill = false).height(380.dp).testTag("$tag-options"), list) {
                if (found.isEmpty()) item { Muted(tr("Nada coincide.")) }
                items(found) { o ->
                    Text(
                        o.name,
                        Modifier.fillMaxWidth().clickable(role = Role.Button) {
                            open = false
                            onPick(o.value)
                        }.padding(vertical = 13.dp),
                        fontWeight = if (o.value == chosen) Strong else null,
                    )
                }
            }
        }
    }
}

/** The usual ones first, then all the others by name. */
@Composable
fun CurrencyPick(chosen: Currency, onPick: (Currency) -> Unit) = LongPick(
    tr("Moneda"), chosen.label, chosen,
    {
        val usual = setOf(mainCurrency(), Currency.USD, Currency.EUR)
        sorted(Currency.entries).map { Option(it, if (it in usual) it.label else it.fullLabel) }
    },
    onPick, "currency",
)
