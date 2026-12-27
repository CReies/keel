package io.creies.keel.people.domain

import kotlinx.serialization.Serializable

/** Who is using Keel. */
@Serializable
data class Person(val id: String, val name: String, /** Invites the others. */ val admin: Boolean)

@Serializable
data class SessionStatus(
    val configured: Boolean,
    val active: Boolean,
    /** Servers before 0.12.5 have a single user, and do not say it. */
    val user: Person? = null,
    /** Servers before 0.11 do not say it. */
    val version: String? = null,
)
