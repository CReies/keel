package io.creies.keel.importing.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.design.components.Action
import io.creies.keel.core.design.components.Check
import io.creies.keel.core.design.components.Edge
import io.creies.keel.core.design.components.Empty
import io.creies.keel.core.design.components.Loading
import io.creies.keel.core.design.components.Look
import io.creies.keel.core.design.components.Muted
import io.creies.keel.core.design.components.Problem
import io.creies.keel.core.design.components.Title
import io.creies.keel.core.design.theme.Strong
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.language.tr
import io.creies.keel.importing.domain.ImportPart
import io.creies.keel.importing.domain.choose
import io.creies.keel.importing.domain.key
import io.creies.keel.session.form.rememberSaving

/** The categories of Cashew that are missing. */
@Composable
fun ReviewCategories(part: ImportPart.Categories, left: LazyListScope.() -> Unit, hasNext: Boolean, onDone: () -> Unit) {
    val model = importModel()
    val saving = rememberSaving()
    val open = rememberOpen()
    var changed by remember { mutableStateOf<Set<String>>(emptySet()) }
    val preview = rememberPreview(part.id) { model.preview(part) }
    val found = preview.value
    if (found == null) return preview.error?.let { Empty(it.message.orEmpty(), action = tr("Reintentar"), onClick = preview.retry) } ?: Loading()
    val groups = found.filter { c -> c.children.any { !it.exists } }
    val alone = found.filter { !it.exists && it.children.isEmpty() }
    if (groups.isEmpty() && alone.isEmpty()) return Empty(tr("Keel ya tiene todas las categorías de ese archivo."), action = if (hasNext) tr("Seguir") else tr("Listo"), look = Look.Strong, onClick = onDone)
    val chosen = remember(found, changed) { choose(found, changed) }
    val count = chosen.sumOf { it.children.size.coerceAtLeast(1) }
    fun flip(key: String) {
        changed = if (key in changed) changed - key else changed + key
    }
    ReviewPage({
        saving.error?.let { Problem(it) }
        Action(if (saving.busy) tr("Creando…") else if (count > 0) tr("Crear {count}", "count" to pluralize(count, "categoría")) else tr("Elige alguna"), Modifier.fillMaxWidth().testTag("import-now"), Look.Strong, count > 0 && !saving.busy) {
            saving.save(isReady = true, onDone) {
                model.saveCategories(chosen)
            }
        }
        if (hasNext) Action(tr("Seguir sin crearlas"), look = Look.Quiet, onClick = onDone)
    }) {
        left()
        item("title") {
            Column(Modifier.padding(horizontal = Edge), Arrangement.spacedBy(6.dp)) {
                Title(tr("Categorías de Cashew"))
                Muted(tr("Solo entran las categorías. Los movimientos de Cashew no se importan."))
            }
        }
        items(groups, { it.key() }) { c ->
            Column(Modifier.padding(start = Edge, end = Edge, top = 16.dp), Arrangement.spacedBy(4.dp)) {
                val missing = c.children.filter { !it.exists }
                Text(c.name, fontWeight = Strong)
                if (c.inside != null && missing.any { c.key(it.name) !in changed }) Muted(tr("Saldrá de {inside} y será una categoría principal. Sus movimientos no cambian.", "inside" to c.inside))
                if (!c.exists) Muted(tr("También se crea esta categoría principal."))
                missing.forEach { h -> Check(h.name, c.key(h.name) !in changed) { flip(c.key(h.name)) } }
            }
        }
        group("alone", tr("Otras sin subcategorías"), alone, open) { c ->
            Check(c.name + if (c.kind == CategoryKind.Income) " (ingreso)" else "", c.key() in changed, Modifier.padding(horizontal = Edge)) { flip(c.key()) }
        }
    }
}
