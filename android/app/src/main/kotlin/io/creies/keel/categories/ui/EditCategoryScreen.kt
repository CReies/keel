package io.creies.keel.categories.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import io.creies.keel.core.design.components.said
import io.creies.keel.navigation.LocalNavigator
import io.creies.keel.navigation.Place
import io.creies.keel.session.LocalSession
import io.creies.keel.session.rememberSaving

@Composable
fun EditCategoryScreen(place: Place.EditCategory) {
    val session = LocalSession.current
    val navigator = LocalNavigator.current
    val categories by session.categories.collectAsState()
    val connection by session.connection.state.collectAsState()
    val saving = rememberSaving()
    val all = categories.orEmpty()
    val c = place.id?.let { id -> all.find { it.id == id } }
    if (place.id != null && c == null) {
        Header("Editar categoría", onBack = navigator::back, close = true)
        return if (categories == null) Loading() else Empty("Esa categoría no existe.")
    }
    var name by rememberSaveable { mutableStateOf(c?.name.orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(c?.kind ?: place.kind) }
    var parent by rememberSaveable { mutableStateOf(c?.parentId) }
    val hasChildren = c != null && all.any { it.parentId == c.id }
    val parents = all.filter { it.kind == kind && it.parentId == null && it.id != c?.id && (!it.archived || it.id == parent) }
    val error = "Escribe el nombre de la categoría.".takeIf { name.isBlank() }
    fun send(archived: Boolean, notice: String) = saving.save(error == null, { navigator.leave(place) }) {
        if (c == null) session.client.categories.addCategory(name.trim(), kind, parent) else session.client.categories.changeCategory(c.id, name.trim(), archived, parent)
        session.notices.say(notice)
    }
    FormPage(
        if (c == null) "Agregar categoría" else "Editar categoría", "Guardar categoría", navigator::back, { send(c?.archived ?: false, "Categoría guardada") },
        saving.busy, saving.error, isIncomplete = saving.submitted && error != null, isOffline = !connection.online,
    ) {
        if (c == null) Segment(listOf(CategoryKind.Expense to "Gasto", CategoryKind.Income to "Ingreso"), kind, {
            kind = it
            parent = null
        })
        TextEntry("Nombre", name, { name = it }, "name", error = saving.said(error), limit = 60, keyboard = KeyboardOptions(KeyboardCapitalization.Sentences))
        Pick(
            "Dentro de", listOf(Option<String?>(null, "Ninguna, es principal")) + parents.map { Option<String?>(it.id, it.name) }, parent, { parent = it }, "parent", enabled = !hasChildren,
            help = when {
                hasChildren -> "Tiene subcategorías: para ponerla dentro de otra, muévelas antes."
                c != null && parent != c.parentId -> "Sus movimientos y saldos no cambian. Los gráficos y presupuestos de los meses anteriores también la muestran en su nuevo lugar."
                else -> null
            },
        )
        if (c != null) Action(if (c.archived) "Reactivar categoría" else "Archivar categoría", Modifier.testTag("archive"), Look.Quiet, !saving.busy && connection.online) {
            send(!c.archived, if (c.archived) "Categoría reactivada" else "Categoría archivada")
        }
    }
}
