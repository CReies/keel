package io.creies.keel.categories.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class CategoryKind {
    @SerialName("income") Income,
    @SerialName("expense") Expense,
}

@Serializable
data class Category(
    val id: String,
    val name: String,
    val kind: CategoryKind,
    @SerialName("parent_id") val parentId: String? = null,
    val archived: Boolean,
    val system: Boolean,
)

/** Each main one followed by those inside it. */
fun inTree(list: List<Category>): List<Category> = list.filter { it.parentId == null }.flatMap { c -> listOf(c) + list.filter { it.parentId == c.id } }

/** The main ones in order, each followed by its subcategories. */
fun inOrder(categories: List<Category>): List<Category> {
    val children = categories.groupBy { it.parentId }
    return children[null].orEmpty().flatMap { listOf(it) + children[it.id].orEmpty() }
}
