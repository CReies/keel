package io.creies.keel.region.data

import android.content.Context
import androidx.core.content.edit
import io.creies.keel.core.format.RegionView
import io.creies.keel.core.network.json

/** The region of each person who uses this phone, to write every amount well from the first screen. */
class RegionShelf(context: Context, user: String?) {
    private val file = context.getSharedPreferences("device", Context.MODE_PRIVATE)
    private val key = "region-${user ?: "first"}"

    fun read(): RegionView? = file.getString(key, null)?.let { runCatching { json.decodeFromString(RegionView.serializer(), it) }.getOrNull() }

    fun write(v: RegionView) = file.edit { putString(key, json.encodeToString(RegionView.serializer(), v)) }
}
