package io.creies.keel.importing.data

import io.creies.keel.core.network.Http
import io.creies.keel.core.network.JSON_TYPE
import io.creies.keel.core.network.json
import io.creies.keel.importing.domain.ActualImport
import io.creies.keel.importing.domain.ActualOptions
import io.creies.keel.importing.domain.ChosenCategory
import io.creies.keel.importing.domain.CsvOptions
import io.creies.keel.importing.domain.FoundCategory
import io.creies.keel.importing.domain.ImportRecord
import io.creies.keel.importing.domain.ParsedCsv
import io.creies.keel.importing.domain.ParsedStatements
import io.creies.keel.importing.domain.PlatformReading
import io.creies.keel.importing.domain.PlatformResult
import io.creies.keel.importing.domain.ReadingResult
import io.creies.keel.importing.domain.Readings
import io.creies.keel.importing.domain.SavedCategories
import io.creies.keel.importing.domain.StatementText
import io.creies.keel.importing.domain.Undone
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

class ImportsApi(private val http: Http) {
    suspend fun imports() = http.get(ListSerializer(ImportRecord.serializer()), "/imports")

    suspend fun undoImport(id: String) = http.decode(Undone.serializer(), http.send("POST", "/imports/$id/undo", isSlow = true).body)

    suspend fun parseStatements(texts: List<StatementText>) = http.bring(ParsedStatements.serializer(), "/imports/statements", ListSerializer(StatementText.serializer()), texts)

    suspend fun previewReading(d: Readings) = http.bring(ListSerializer(ReadingResult.serializer()), "/imports/reading/preview", Readings.serializer(), d)

    suspend fun confirmReading(d: Readings) = http.bring(ListSerializer(ReadingResult.serializer()), "/imports/reading", Readings.serializer(), d)

    suspend fun previewPlatform(d: PlatformReading) = http.bring(PlatformResult.serializer(), "/imports/investments/preview", PlatformReading.serializer(), d)

    suspend fun confirmPlatform(d: PlatformReading) = http.bring(PlatformResult.serializer(), "/imports/investments", PlatformReading.serializer(), d)

    /** Without options, the saved template is used, or they are inferred. */
    suspend fun parseCsv(text: String, options: CsvOptions?) = http.bring(
        ParsedCsv.serializer(), "/imports/csv", JsonObject.serializer(),
        buildJsonObject {
            put("text", text)
            put("options", options?.let { json.encodeToJsonElement(CsvOptions.serializer(), it) } ?: JsonNull)
        },
    )

    /** What it answers is of no use here. */
    suspend fun saveTemplate(name: String, headers: List<String>, options: CsvOptions) {
        val path = "http://keel/".toHttpUrl().newBuilder().addPathSegment(name).build().encodedPath
        val body = buildJsonObject {
            put("headers", json.encodeToJsonElement(ListSerializer(String.serializer()), headers))
            put("options", json.encodeToJsonElement(CsvOptions.serializer(), options))
        }
        http.send("PUT", "/csv-templates$path", body.toString().toRequestBody(JSON_TYPE))
    }

    suspend fun previewCategories(text: String) =
        http.bring(ListSerializer(FoundCategory.serializer()), "/imports/categories/preview", JsonObject.serializer(), buildJsonObject { put("text", text) })

    suspend fun saveCategories(d: List<ChosenCategory>) = http.bring(SavedCategories.serializer(), "/imports/categories", ListSerializer(ChosenCategory.serializer()), d)

    /** The history of Actual. Without confirming, only what would happen. */
    suspend fun actual(file: ByteArray, options: ActualOptions, confirm: Boolean): ActualImport {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "actual.zip", file.toRequestBody("application/zip".toMediaType()))
            .addFormDataPart("options", json.encodeToString(ActualOptions.serializer(), options))
        return http.decode(ActualImport.serializer(), http.send("POST", "/imports/actual${if (confirm) "" else "/preview"}", form.build(), isSlow = true).body)
    }
}
