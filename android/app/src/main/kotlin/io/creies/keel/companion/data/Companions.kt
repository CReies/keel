package io.creies.keel.companion.data

import io.creies.keel.companion.domain.OwnPet
import io.creies.keel.companion.domain.PetPreview
import io.creies.keel.core.database.Kept
import io.creies.keel.core.database.Store
import io.creies.keel.core.network.Http
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/** The ones that the person brought, also kept on the phone. */
class Companions(store: Store, private val http: Http) {
    private val kept = Kept(store, "companions", ListSerializer(OwnPet.serializer())) { http.get(ListSerializer(OwnPet.serializer()), "/companions") }

    val all: StateFlow<List<OwnPet>?> = kept.value

    fun restore() = kept.restore()

    suspend fun refresh() {
        kept.refresh()
    }

    fun forget() = kept.forget()

    suspend fun preview(file: ByteArray) = http.decode(PetPreview.serializer(), http.send("POST", "/companions/preview", file.toRequestBody(FILE), isSlow = true).body)

    suspend fun add(file: ByteArray): OwnPet {
        val pet = http.decode(OwnPet.serializer(), http.send("POST", "/companions", file.toRequestBody(FILE), isSlow = true).body)
        kept.refresh()
        return pet
    }

    suspend fun remove(pet: OwnPet) {
        http.send("DELETE", "/companions/${pet.id}")
        kept.change { all -> all.filter { it.id != pet.id } }
    }

    private companion object {
        val FILE = "application/octet-stream".toMediaType()
    }
}
