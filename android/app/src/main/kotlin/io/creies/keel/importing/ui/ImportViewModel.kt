package io.creies.keel.importing.ui

import androidx.compose.runtime.Composable
import io.creies.keel.accounts.data.AccountsApi
import io.creies.keel.accounts.domain.NewAccount
import io.creies.keel.core.format.newId
import io.creies.keel.core.format.pluralize
import io.creies.keel.core.language.tr
import io.creies.keel.importing.data.ImportsApi
import io.creies.keel.importing.domain.ActualOptions
import io.creies.keel.importing.domain.ChosenCategory
import io.creies.keel.importing.domain.CsvOptions
import io.creies.keel.importing.domain.ImportPart
import io.creies.keel.importing.domain.ImportRecord
import io.creies.keel.importing.domain.PlatformReading
import io.creies.keel.importing.domain.ProductStatements
import io.creies.keel.importing.domain.Readings
import io.creies.keel.importing.domain.openingFor
import io.creies.keel.session.screen.Notices
import io.creies.keel.session.screen.ScreenModel
import io.creies.keel.session.screen.screenModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** One import can have many parts. A different part gets its own review, with the same history. */
class ImportViewModel(
    private val imports: ImportsApi, private val accounts: AccountsApi, private val notices: Notices,
) : ScreenModel() {
    private val records = MutableStateFlow<List<ImportRecord>?>(null)
    val history: StateFlow<List<ImportRecord>?> = records

    suspend fun load() {
        records.value = imports.imports()
    }

    suspend fun undo(id: String) {
        val u = imports.undoImport(id)
        notices.say(if (u.kept.isEmpty()) tr("Importación deshecha") else tr("Importación deshecha. Quedan en uso: {join}", "join" to u.kept.joinToString(", ")))
    }

    suspend fun preview(part: ImportPart.Actual, options: ActualOptions) = imports.actual(part.file.data, options, confirm = false)
    suspend fun confirm(part: ImportPart.Actual, options: ActualOptions) = imports.actual(part.file.data, options, confirm = true)

    suspend fun preview(part: ImportPart.Csv, options: CsvOptions?) = imports.parseCsv(part.text, options)
    suspend fun saveTemplate(template: String, headers: List<String>, options: CsvOptions) {
        if (template.isNotBlank()) imports.saveTemplate(template.trim(), headers, options)
    }

    suspend fun preview(part: ImportPart.Categories) = imports.previewCategories(part.text)
    suspend fun saveCategories(chosen: List<ChosenCategory>) {
        val saved = imports.saveCategories(chosen)
        notices.say(tr("{count} en Keel", "count" to pluralize(saved.created, "categoría")))
    }

    suspend fun preview(body: Readings) = if (body.readings.isEmpty()) emptyList() else imports.previewReading(body)
    suspend fun confirm(body: Readings) = imports.confirmReading(body)

    suspend fun preview(body: PlatformReading) = imports.previewPlatform(body)
    suspend fun confirm(body: PlatformReading) = imports.confirmPlatform(body)

    suspend fun createAccount(p: ProductStatements): String {
        val (balance, date) = openingFor(p.statements.first())
        val a = accounts.addAccount(NewAccount(newId(), p.name, p.kind, p.currency, chargesGmf = false, balance, date))
        notices.say(tr("Cuenta {name} creada", "name" to a.name))
        return a.id
    }
}

@Composable
internal fun importModel() = screenModel { ImportViewModel(client.imports, client.accounts, notices) }
