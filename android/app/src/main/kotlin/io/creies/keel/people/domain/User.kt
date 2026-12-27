package io.creies.keel.people.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What is set up in Keel. As in `web/src/api/types`. */

/** A phone or a browser that is logged in. */
@Serializable
data class Device(
    val id: String,
    /** Empty in the browsers. */
    val name: String,
    /** To the day. */
    @SerialName("seen_at") val seenAt: Long,
    /** Whether it is a phone with the app. */
    val app: Boolean,
    /** The one that is asking. */
    val current: Boolean,
)

@Serializable
data class User(
    val id: String,
    val name: String,
    val admin: Boolean,
    val active: Boolean,
    /** Has a code that was not used yet. */
    val invited: Boolean,
)

/** The only time the code is told. */
@Serializable
data class Invitation(val user: User, val code: String, /** Seconds since 1970. */ @SerialName("expires_at") val expiresAt: Long)
