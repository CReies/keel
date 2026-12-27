package io.creies.keel.people.data

import io.creies.keel.core.network.Http
import io.creies.keel.people.domain.Device
import io.creies.keel.people.domain.Invitation
import io.creies.keel.people.domain.Person
import io.creies.keel.people.domain.User
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Who is in, and the others. */
class PeopleApi(private val http: Http) {
    suspend fun rename(name: String) = http.write(Person.serializer(), "PUT", "/me", buildJsonObject { put("name", name) })

    /** Closes the other sessions. */
    suspend fun changePassword(current: String, password: String) = http.write(
        ListSerializer(Device.serializer()), "PUT", "/me/password",
        buildJsonObject {
            put("current", current)
            put("password", password)
        },
    )

    suspend fun sessions() = http.get(ListSerializer(Device.serializer()), "/sessions")

    suspend fun closeSession(id: String) = http.write(ListSerializer(Device.serializer()), "DELETE", "/sessions/$id")

    suspend fun users() = http.get(ListSerializer(User.serializer()), "/users")

    suspend fun invite(name: String) = http.write(Invitation.serializer(), "POST", "/users", buildJsonObject { put("name", name) })

    /** Whoever had a password stops getting in with it. */
    suspend fun renewCode(user: String) = http.write(Invitation.serializer(), "POST", "/users/$user/code")

    suspend fun setActive(user: String, active: Boolean) = http.write(ListSerializer(User.serializer()), "PUT", "/users/$user", buildJsonObject { put("active", active) })
}
