package io.creies.keel.settings.data

import io.creies.keel.core.network.Http
import io.creies.keel.settings.domain.BackupFile
import kotlinx.serialization.builtins.ListSerializer

class BackupsApi(private val http: Http) {
    suspend fun startOver() {
        // A backup can take time. Never repeat the removal after a connection failure.
        http.send("POST", "/start-over", isSlow = true, retry = false)
    }

    suspend fun backups() = http.get(ListSerializer(BackupFile.serializer()), "/backups")

    suspend fun backUp() = http.decode(ListSerializer(BackupFile.serializer()), http.send("POST", "/backups", isSlow = true).body)
}
