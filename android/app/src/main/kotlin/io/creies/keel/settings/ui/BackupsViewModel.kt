package io.creies.keel.settings.ui

import androidx.compose.runtime.Composable
import io.creies.keel.core.language.tr
import io.creies.keel.core.network.Http
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.screenModel
import io.creies.keel.settings.data.BackupsApi
import io.creies.keel.settings.domain.BackupFile
import java.io.OutputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class BackupsViewModel(private val api: BackupsApi, private val http: Http, private val notices: Notices) : ScreenModel() {
    private val files = MutableStateFlow<List<BackupFile>?>(null)
    val state: StateFlow<List<BackupFile>?> = files

    suspend fun load() {
        files.value = api.backups()
    }

    suspend fun create() {
        files.value = api.backUp()
        notices.say(tr("Copia guardada"))
    }

    suspend fun download(path: String, to: () -> OutputStream) = http.download(path, to)
}

@Composable
internal fun backupsModel() = screenModel { BackupsViewModel(client.backups, client.http, notices) }
