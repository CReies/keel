package io.creies.keel.settings.data

import io.creies.keel.api.BackupFile
import io.creies.keel.core.network.Http
import kotlinx.serialization.builtins.ListSerializer

class BackupsApi(private val http: Http) {
    suspend fun backups() = http.get(ListSerializer(BackupFile.serializer()), "/backups")

    suspend fun backUp() = http.decode(ListSerializer(BackupFile.serializer()), http.send("POST", "/backups", isSlow = true).body)
}
