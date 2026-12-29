package io.creies.keel.categories.domain

import io.creies.keel.core.language.tr
import kotlinx.serialization.Serializable

/** What is typed of a category. */
@Serializable
data class CategoryForm(val name: String, val kind: CategoryKind, val parent: String? = null) {
    val nameError get() = tr("Escribe el nombre de la categoría.").takeIf { name.isBlank() }
}

/** `kind` is the one proposed for a new one. */
fun formOf(c: Category?, kind: CategoryKind) = CategoryForm(c?.name.orEmpty(), c?.kind ?: kind, c?.parentId)

/** Those it may go inside of. The one it already has stays, although it is archived. */
fun parentsFor(all: List<Category>, form: CategoryForm, id: String?) =
    all.filter { it.kind == form.kind && it.parentId == null && it.id != id && (!it.archived || it.id == form.parent) }
