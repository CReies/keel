package io.creies.keel.categories.data

import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryForm
import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.Store
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer

/** The categories of who is in, also kept on the phone. */
class Categories(store: Store, private val api: CategoriesApi) {
    private val kept = Kept(store, "categories", ListSerializer(Category.serializer()), api::all)

    /** `null` while there is nothing to show. */
    val all: StateFlow<List<Category>?> = kept.value

    fun restore() = kept.restore()
    suspend fun refresh() = kept.refresh()
    fun forget() = kept.forget()

    /** A new one if it has no [id]. The list changes when synchronizing. */
    suspend fun save(id: String?, form: CategoryForm, archived: Boolean) {
        val name = form.name.trim()
        if (id == null) api.add(name, form.kind, form.parent) else api.change(id, name, archived, form.parent)
    }
}
