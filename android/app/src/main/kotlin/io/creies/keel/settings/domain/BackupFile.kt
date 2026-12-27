package io.creies.keel.settings.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BackupFile(val name: String, val bytes: Long, /** Seconds since 1970. */ @SerialName("created_at") val createdAt: Long)
