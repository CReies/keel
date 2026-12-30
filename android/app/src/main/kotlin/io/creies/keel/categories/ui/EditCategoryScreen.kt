package io.creies.keel.categories.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import io.creies.keel.categories.domain.CategoryForm
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.FormPage
import io.creies.keel.core.design.components.Header
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Option
import io.creies.keel.core.design.components.Pick
import io.creies.keel.core.design.components.Segment
import io.creies.keel.core.design.components.TextEntry
import io.creies.keel.core.language.tr
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.WhenSaved
import io.creies.keel.session.screen.screenModel

@Composable
fun EditCategoryScreen(place: Place.EditCategory) {
    val navigator = LocalNavigator.current
    val model = screenModel { draft -> EditCategoryViewModel(place, categories.all, connection.state, writer, notices, draft, categories::save) }
    val state by model.state.collectAsState()
    WhenSaved(model.submit) { navigator.leave(place) }
    val form = state.form
    if (form == null || (place.id != null && state.category == null)) {
        Header(tr("Editar categoría"), onBack = navigator::back, close = true)
        return if (state.isLoading) Loading() else Empty(tr("Esa categoría no existe."))
    }
    EditCategoryForm(state, form, model::on, navigator::back)
}

@Composable
private fun EditCategoryForm(state: EditCategoryState, form: CategoryForm, on: (EditCategoryEvent) -> Unit, onBack: () -> Unit) {
    val c = state.category
    val saving = state.attempt
    FormPage(
        if (c == null) tr("Agregar categoría") else tr("Editar categoría"), tr("Guardar categoría"), onBack, { on(EditCategoryEvent.Save) },
        saving.busy, saving.error, isIncomplete = saving.said(form.nameError) != null, isOffline = !state.isOnline,
    ) {
        if (c == null) Segment(listOf(CategoryKind.Expense to tr("Gasto"), CategoryKind.Income to tr("Ingreso")), form.kind, { on(EditCategoryEvent.Kind(it)) })
        TextEntry(tr("Nombre"), form.name, { on(EditCategoryEvent.Name(it)) }, "name", error = saving.said(form.nameError), limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        Pick(
            tr("Dentro de"), listOf(Option<String?>(null, tr("Ninguna, es principal"))) + state.parents.map { Option<String?>(it.id, it.name) }, form.parent, { on(EditCategoryEvent.Parent(it)) }, "parent", enabled = !state.hasChildren,
            help = when {
                state.hasChildren -> tr("Tiene subcategorías: para ponerla dentro de otra, muévelas antes.")
                c != null && form.parent != c.parentId -> tr("Sus movimientos y saldos no cambian. Los gráficos y presupuestos de los meses anteriores también la muestran en su nuevo lugar.")
                else -> null
            },
        )
        if (c != null) Action(if (c.archived) tr("Reactivar categoría") else tr("Archivar categoría"), Modifier.testTag("archive"), Look.Quiet, !saving.busy && state.isOnline) { on(EditCategoryEvent.Archive) }
    }
}
