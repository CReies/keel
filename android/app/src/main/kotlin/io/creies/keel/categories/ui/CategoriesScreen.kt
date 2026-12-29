package io.creies.keel.categories.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.domain.inOrder
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Fold
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.IconAction
import io.creies.keel.core.design.components.LineRow
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Page
import io.creies.keel.core.design.components.Pictures
import io.creies.keel.core.design.components.Rule
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.navigation.now
import io.creies.keel.session.LocalSession

@Composable
fun CategoriesScreen() {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val categories by session.categories.all.collectAsState()
    var kind by rememberSaveable { mutableStateOf(CategoryKind.Expense) }
    var showsArchived by rememberSaveable { mutableStateOf(false) }
    Header(tr("Categorías"), onBack = navigator::back) {
        IconAction(Pictures.Plus, tr("Agregar categoría"), Modifier.testTag("add-category")) { navigator.open(Place.EditCategory(null, kind, now())) }
    }
    val all = categories ?: return Loading()
    val marks = remember(all) { marksOf(all) }
    val list = remember(all, kind) { inOrder(all.filter { it.kind == kind }) }
    val archived = list.count { it.archived }
    Page(Modifier.fillMaxSize().testTag("category-list"), 32.dp) {
        item("kind") { Segment(listOf(CategoryKind.Expense to tr("Gastos"), CategoryKind.Income to tr("Ingresos")), kind, { kind = it }, Modifier.padding(start = Edge, end = Edge, bottom = 12.dp)) }
        items(list.filter { showsArchived || !it.archived }, { it.id }) { c ->
            Column(Modifier.animateItem().padding(start = if (c.parentId != null) 28.dp else 0.dp)) {
                Column(Modifier.padding(horizontal = Edge)) { Rule() }
                LineRow(
                    onClick = if (c.system) null else ({ navigator.open(Place.EditCategory(c.id, kind, now())) }),
                    icon = { MarkBadge(marks[c.id]) }, end = { if (c.archived) Muted(tr("Archivada")) },
                ) {
                    Text(c.name)
                    if (c.system) Muted(tr("La usa Keel"))
                }
            }
        }
        if (archived > 0) item("archived") { Fold(tr("Ver las archivadas ({count})", "count" to archived), tr("Ocultar las archivadas ({count})", "count" to archived), showsArchived) { showsArchived = it } }
    }
}
