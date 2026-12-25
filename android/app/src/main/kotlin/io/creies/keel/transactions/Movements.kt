package io.creies.keel.transactions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.creies.keel.api.Filter
import io.creies.keel.api.TransactionKind
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.inOrder
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.DateEntry
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.design.effects.below
import io.creies.keel.core.format.today
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.settings.rememberDownload
import io.creies.keel.transactions.data.exportPath

/** Those of a list, with the subcategories under their main one. */
fun categoryOptions(categories: List<Category>): List<Option<String?>> = categories.map { Option(it.id, it.name, indent = it.parentId != null) }

@Composable
fun MovementsScreen(filter: Filter) {
    val navigator = LocalNavigator.current
    var choosing by rememberSaveable { mutableStateOf(false) }
    val connection by LocalSession.current.connection.state.collectAsState()
    val export = rememberDownload("text/csv", "Movimientos exportados")
    val change = { f: Filter -> navigator.replace(Place.Movements(f)) }
    if (choosing) return Filters(filter, change) { choosing = false }
    // From the panel or an account there is a way back; from the bar there is not.
    Header("Movimientos", onBack = if (navigator.places.size > 2) navigator::back else null) {
        if (connection.online) IconAction(Pictures.Export, "Exportar los que se ven", Modifier.testTag("export-these")) { export("keel-${today()}.csv", exportPath(filter)) }
        Action(if (filter.active > 0) "Filtros (${filter.active})" else "Filtros", Modifier.testTag("filters"), Look.Quiet) { choosing = true }
    }
    Row(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(6.dp), Alignment.Bottom) {
        TextEntry(
            "Buscar en descripciones y notas", filter.text, { change(filter.copy(text = it)) }, "search", Modifier.weight(1f),
            keyboard = KeyboardOptions(imeAction = ImeAction.Search),
        )
        if (!filter.isEmpty) Action("Quitar", look = Look.Quiet) { change(Filter()) }
    }
    TransactionList(filter)
}

@Composable
private fun Filters(f: Filter, onChange: (Filter) -> Unit, onDone: () -> Unit) {
    val session = LocalSession.current
    val accounts by session.accounts.collectAsState(null)
    val categories by session.categories.all.collectAsState()
    val suggestions by session.suggestions.collectAsState()
    BackHandler(onBack = onDone)
    Header("Filtros", onBack = onDone, close = true)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Edge, vertical = 8.dp).padding(bottom = below), Arrangement.spacedBy(16.dp)) {
        Pick("Cuenta", listOf(Option<String?>(null, "Todas")) + accounts.orEmpty().map { Option(it.id, it.name) }, f.account, { onChange(f.copy(account = it)) }, "filter-account")
        Pick(
            "Categoría",
            listOf(Option(null, "Todas"), Option(Filter.NO_CATEGORY, "Sin categoría")) + categoryOptions(inOrder(categories.orEmpty().filter { !it.archived })),
            f.category, { onChange(f.copy(category = it, direct = false)) }, "filter-category",
        )
        Pick("Tipo", listOf(Option<TransactionKind?>(null, "Todos")) + TransactionKind.entries.map { Option(it, it.label) }, f.kind, { onChange(f.copy(kind = it)) }, "filter-kind")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DateEntry("Desde", f.from, { onChange(f.copy(from = it)) }, "filter-from", Modifier.weight(1f)) { onChange(f.copy(from = null)) }
            DateEntry("Hasta", f.to, { onChange(f.copy(to = it)) }, "filter-to", Modifier.weight(1f)) { onChange(f.copy(to = null)) }
        }
        val tags = suggestions?.tags.orEmpty()
        if (tags.isNotEmpty()) Pick("Etiqueta", listOf(Option<String?>(null, "Todas")) + tags.map { Option(it, it) }, f.tag, { onChange(f.copy(tag = it)) }, "filter-tag")
        Action("Ver movimientos", Modifier.fillMaxWidth(), Look.Strong, onClick = onDone)
        if (f.active > 0) Action("Quitar filtros", Modifier.fillMaxWidth(), Look.Quiet) { onChange(Filter(text = f.text)) }
    }
}
