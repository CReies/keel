package io.creies.keel.categories.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryForm
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.categories.domain.formOf
import io.creies.keel.categories.domain.parentsFor
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.json
import io.creies.keel.navigation.Place
import io.creies.keel.session.form.Attempt
import io.creies.keel.session.form.Submit
import io.creies.keel.session.form.Writer
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.server.Link
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Immutable
data class EditCategoryState(
    val category: Category?,
    /** `null` until the category is known. */
    val form: CategoryForm?,
    val isLoading: Boolean,
    val parents: List<Category>,
    val hasChildren: Boolean,
    val attempt: Attempt,
    val isOnline: Boolean,
)

sealed interface EditCategoryEvent {
    data class Name(val text: String) : EditCategoryEvent
    data class Kind(val kind: CategoryKind) : EditCategoryEvent
    data class Parent(val id: String?) : EditCategoryEvent
    data object Save : EditCategoryEvent
    data object Archive : EditCategoryEvent
}

class EditCategoryViewModel(
    private val place: Place.EditCategory, private val categories: StateFlow<List<Category>?>, private val connection: StateFlow<Link>,
    writer: Writer, private val notices: Notices, draft: String?, private val send: suspend (id: String?, form: CategoryForm, archived: Boolean) -> Unit,
) : ScreenModel() {
    val submit = Submit(writer)
    private val current = MutableStateFlow(stateOf(draft?.let { runCatching { json.decodeFromString(CategoryForm.serializer(), it) }.getOrNull() }))
    val state: StateFlow<EditCategoryState> = current

    init {
        for (source in listOf(categories, connection, submit.state)) viewModelScope.launch { source.collect { show(current.value.form) } }
    }

    override fun draft() = current.value.form?.let { json.encodeToString(CategoryForm.serializer(), it) }

    fun on(e: EditCategoryEvent) {
        val form = current.value.form ?: return
        when (e) {
            is EditCategoryEvent.Name -> show(form.copy(name = e.text))
            is EditCategoryEvent.Kind -> show(form.copy(kind = e.kind, parent = null))
            is EditCategoryEvent.Parent -> show(form.copy(parent = e.id))
            EditCategoryEvent.Save -> save(form, current.value.category?.archived ?: false, tr("Categoría guardada"))
            EditCategoryEvent.Archive -> current.value.category?.let { save(form, !it.archived, if (it.archived) tr("Categoría reactivada") else tr("Categoría archivada")) }
        }
    }

    private fun save(form: CategoryForm, archived: Boolean, notice: String) = submit.save(form.nameError == null) {
        send(place.id, form, archived)
        notices.say(notice)
    }

    /** At once, and not through another flow: a field that waits for what was typed in it loses letters. */
    private fun show(form: CategoryForm?) {
        current.value = stateOf(form)
    }

    private fun stateOf(typed: CategoryForm?): EditCategoryState {
        val all = categories.value.orEmpty()
        val category = all.find { it.id == place.id }
        // It starts with what the category had when it was opened, although it changes later.
        val form = typed ?: if (place.id == null || category != null) formOf(category, place.kind) else null
        return EditCategoryState(
            category, form, isLoading = place.id != null && categories.value == null,
            parents = form?.let { parentsFor(all, it, place.id) }.orEmpty(), hasChildren = category != null && all.any { it.parentId == category.id },
            submit.state.value, connection.value.online,
        )
    }
}
