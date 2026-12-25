package io.creies.keel.categories.data

import io.creies.keel.categories.domain.Category
import io.creies.keel.categories.domain.CategoryKind
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.json
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

class CategoriesApi(private val http: Http) {
    suspend fun categories() = http.get(ListSerializer(Category.serializer()), "/categories")

    suspend fun addCategory(name: String, kind: CategoryKind, parent: String?) = http.write(
        Category.serializer(), "POST", "/categories",
        buildJsonObject {
            put("name", name)
            put("kind", json.encodeToJsonElement(CategoryKind.serializer(), kind))
            put("parent_id", parent)
        },
    )

    suspend fun changeCategory(id: String, name: String, archived: Boolean, parent: String?) = http.write(
        Category.serializer(), "PUT", "/categories/$id",
        buildJsonObject {
            put("name", name)
            put("archived", archived)
            putJsonObject("place") { put("parent_id", parent) }
        },
    )
}
