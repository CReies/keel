package io.creies.keel.proof

import java.util.UUID
import kotlin.time.measureTime
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

private const val API = "https://www.googleapis.com/drive/v3/files"
private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id"
private val http = OkHttpClient()

private fun call(token: String, r: Request.Builder): ByteArray =
    http.newCall(r.header("Authorization", "Bearer $token").build()).execute().use {
        val said = it.body.bytes()
        check(it.isSuccessful) { "Drive ${it.code}: ${said.decodeToString().take(300)}" }
        said
    }

/** Leaves a file in the hidden folder, reads it and removes it. What was there is not touched. */
fun measureDrive(token: String): String {
    val name = "proof-${UUID.randomUUID()}"
    val bytes = ByteArray(2000) { it.toByte() }
    val about = JSONObject(mapOf("name" to name, "parents" to listOf("appDataFolder"))).toString()
    val form = MultipartBody.Builder().setType("multipart/related".toMediaType())
        .addPart(about.toRequestBody("application/json; charset=UTF-8".toMediaType()))
        .addPart(bytes.toRequestBody("application/octet-stream".toMediaType())).build()
    val id: String
    val up = measureTime { id = JSONObject(call(token, Request.Builder().url(UPLOAD).post(form)).decodeToString()).getString("id") }
    val list = JSONObject(call(token, Request.Builder().url("$API?spaces=appDataFolder&pageSize=1000&fields=files(name)")).decodeToString())
    val down = measureTime { check(call(token, Request.Builder().url("$API/$id?alt=media")).contentEquals(bytes)) { "no es lo mismo" } }
    call(token, Request.Builder().url("$API/$id").delete())
    return "Drive: subir $up\nleer $down\narchivos de Keel que ya había: ${list.getJSONArray("files").length() - 1}"
}
