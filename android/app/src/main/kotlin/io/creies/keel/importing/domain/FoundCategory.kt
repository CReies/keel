package io.creies.keel.importing.domain

import io.creies.keel.categories.domain.CategoryKind
import kotlinx.serialization.Serializable

@Serializable
data class FoundChild(val name: String, val exists: Boolean)

@Serializable
data class FoundCategory(
    val name: String,
    val kind: CategoryKind,
    /** Whether Keel already has it, at any level. */
    val exists: Boolean,
    /** The one it is inside of today. It would have to leave it to have subcategories. */
    val inside: String? = null,
    val children: List<FoundChild>,
)

@Serializable
data class ChosenCategory(val name: String, val kind: CategoryKind, val children: List<String>)

@Serializable
data class SavedCategories(val created: Int, /** The ones that became main ones. */ val moved: List<String>)
