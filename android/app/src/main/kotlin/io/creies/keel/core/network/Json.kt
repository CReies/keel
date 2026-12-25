package io.creies.keel.core.network

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType

@OptIn(ExperimentalSerializationApi::class)
val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = true
}

val JSON_TYPE = "application/json".toMediaType()

fun <D> fieldsOf(type: KSerializer<D>, d: D, vararg more: Pair<String, JsonElement>) =
    JsonObject((json.encodeToJsonElement(type, d) as JsonObject) + more)
