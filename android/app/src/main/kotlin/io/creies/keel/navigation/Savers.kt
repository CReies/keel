package io.creies.keel.navigation

import androidx.compose.runtime.saveable.Saver
import io.creies.keel.core.network.json
import kotlinx.serialization.KSerializer

fun <T> jsonSaver(type: KSerializer<T>) = Saver<T, String>(
    save = { json.encodeToString(type, it) },
    restore = { text -> runCatching { json.decodeFromString(type, text) }.getOrNull() },
)
