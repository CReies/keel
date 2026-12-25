package io.creies.keel.categories.ui

import io.creies.keel.categories.domain.Category
import io.creies.keel.core.design.components.Option

/** Those of a list, with the subcategories under their main one. */
fun categoryOptions(categories: List<Category>): List<Option<String?>> = categories.map { Option(it.id, it.name, indent = it.parentId != null) }
