package io.creies.keel.bank.data

import io.creies.keel.bank.domain.Memory
import io.creies.keel.bank.domain.MemoryChange
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.json

class BankMemoryApi(private val http: Http) {
    /** What was explained about the banks, with what was learned on the phone. */
    suspend fun memory(change: MemoryChange) =
        if (change.isEmpty) http.get(Memory.serializer(), "/concepts")
        else http.write(Memory.serializer(), "PUT", "/concepts", json.encodeToJsonElement(MemoryChange.serializer(), change))
}
