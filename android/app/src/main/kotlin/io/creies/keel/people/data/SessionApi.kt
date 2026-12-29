package io.creies.keel.people.data

import io.creies.keel.core.language.tr
import io.creies.keel.core.network.ApiError
import io.creies.keel.core.network.ErrorDetail
import io.creies.keel.core.network.Http
import io.creies.keel.core.network.JSON_TYPE
import io.creies.keel.people.domain.Person
import io.creies.keel.people.domain.SessionStatus
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.RequestBody.Companion.toRequestBody

/** What Keel answers to who gets in. */
class Access(val address: String, val token: String, val person: Person)

class SessionApi(private val http: Http) {
    suspend fun session(address: String? = http.address): SessionStatus =
        http.decode(SessionStatus.serializer(), http.send("GET", "/session", address = address).body)

    suspend fun login(address: String, name: String, password: String, device: String): Access {
        if (!session(address).configured) throw ApiError("password_not_set", tr("Ese Keel es nuevo. Ábrelo primero en el navegador para crear tu contraseña."))
        return enter(address, "/session", device) {
            put("name", name)
            put("password", password)
        }
    }

    /** The first time of who was invited, or of who forgot the password and was given another code. */
    suspend fun setUp(address: String, code: String, password: String, device: String): Access = enter(address, "/setup", device) {
        put("code", code)
        put("password", password)
    }

    private suspend fun enter(address: String, path: String, device: String, fields: JsonObjectBuilder.() -> Unit): Access {
        val body = buildJsonObject {
            fields()
            put("device", device)
        }
        val reply = http.send("POST", path, body.toString().toRequestBody(JSON_TYPE), address)
        val token = reply.token ?: throw ApiError(ErrorDetail("internal"))
        // A server from when there was a single user ignores the name: it would let anyone in as the owner.
        val person = http.decode(SessionStatus.serializer(), reply.body).user ?: throw ApiError("old_server", tr("Ese Keel tiene una versión anterior a la app. Actualiza primero el servidor."))
        return Access(address, token, person)
    }

    suspend fun logout() {
        http.send("DELETE", "/session")
    }
}
