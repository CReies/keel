package io.creies.keel.core.network

import io.creies.keel.core.language.tr
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

private const val COOKIE = "keel_session"
private const val USER = "X-Keel-User"

/** Where Keel is and the key to get in. */
interface Credentials {
    val address: String?
    val token: String?
    /** Whose data the phone shows and sends. If the session were of someone else, Keel does nothing. */
    val user: String?
}

/** Beyond this it is taken as out of reach. */
private const val PATIENCE = 8L
/** A photo over a slow network. */
private const val UPLOAD = 90L

/** How the app talks to Keel. Failures are always an [ApiError]. */
class Http(private val credentials: Credentials, private val onAnswer: (reached: Boolean) -> Unit = {}) {
    val address get() = credentials.address

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .callTimeout(PATIENCE, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    private val patient by lazy {
        http.newBuilder().callTimeout(UPLOAD, TimeUnit.SECONDS).writeTimeout(UPLOAD, TimeUnit.SECONDS).build()
    }

    class Reply(val body: String, val token: String?)

    suspend fun send(method: String, path: String, body: RequestBody? = null, address: String? = this.address, isSlow: Boolean = false, retry: Boolean = true): Reply {
        val base = address ?: throw ApiError(ErrorDetail("no_session"))
        val request = Request.Builder().url("$base/api$path").method(method, body ?: EMPTY.takeIf { method != "GET" && method != "DELETE" })
        val client = if (isSlow) patient else http
        val delivery = if (retry) client else client.newBuilder().retryOnConnectionFailure(false).build()
        val call = delivery.newCall(request.signed())
        return suspendCancellableCoroutine { waiting ->
            waiting.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (waiting.isCancelled) return
                    onAnswer(false)
                    waiting.resumeWithException(outOfReach(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use(::read) }
                    if (waiting.isCancelled) return
                    onAnswer((result.exceptionOrNull() as? ApiError)?.code !in listOf(OFFLINE, CERTIFICATE))
                    waiting.resumeWith(result)
                }
            })
        }
    }

    /** The request with the key to get in, only if it may travel there. */
    private fun Request.Builder.signed(): Request {
        credentials.token?.let { header("Cookie", "$COOKIE=$it") }
        credentials.user?.let { header(USER, it) }
        return build().also { requireSafe(it.url) }
    }

    private fun read(r: Response): Reply {
        val isJson = r.header("Content-Type")?.contains("json") == true
        // Something else answered: a proxy with Keel stopped, or the login page of a public network.
        if (!isJson && (r.code < 400 || r.code >= 502)) throw outOfReach()
        val body = try {
            r.body.string()
        } catch (e: IOException) {
            throw outOfReach(e)
        }
        if (!r.isSuccessful) {
            throw ApiError(runCatching { json.decodeFromString<ErrorDetail>(body) }.getOrElse { ErrorDetail("internal") })
        }
        val cookie = r.headers("Set-Cookie").firstOrNull { it.startsWith("$COOKIE=") }
        return Reply(body, cookie?.substringAfter('=')?.substringBefore(';'))
    }

    private fun outOfReach(e: IOException? = null) =
        if (e is SSLException) ApiError(CERTIFICATE, tr("La conexión no es segura: el celular no confía en el certificado de esa dirección. Si es de una autoridad tuya, instala su certificado raíz."))
        else ApiError(OFFLINE, tr("No hay conexión con Keel. Revisa tu red e intenta de nuevo."))

    fun <T> decode(type: KSerializer<T>, body: String): T = try {
        json.decodeFromString(type, body)
    } catch (_: SerializationException) {
        throw ApiError("mismatch", tr("Keel respondió algo que esta versión de la app no entiende. Actualiza la app o el servidor."))
    }

    suspend fun <T> get(type: KSerializer<T>, path: String): T = decode(type, send("GET", path).body)

    suspend fun <T> write(type: KSerializer<T>, method: String, path: String, body: JsonElement? = null): T =
        decode(type, send(method, path, body?.toString()?.toRequestBody(JSON_TYPE)).body)

    suspend fun <T, D> write(type: KSerializer<T>, method: String, path: String, sent: KSerializer<D>, d: D): T =
        write(type, method, path, json.encodeToJsonElement(sent, d))

    /** Files are long, and Keel makes a copy before. */
    suspend fun <T, D> bring(type: KSerializer<T>, path: String, sent: KSerializer<D>, d: D): T =
        decode(type, send("POST", path, json.encodeToString(sent, d).toRequestBody(JSON_TYPE), isSlow = true).body)

    /** Brings a file as it is, without holding it in memory. */
    suspend fun download(path: String, to: () -> OutputStream): Unit = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("${credentials.address}/api$path")
        try {
            patient.newCall(request.signed()).execute().use { r ->
                if (!r.isSuccessful) read(r)
                if (r.header("Content-Disposition") == null) throw outOfReach()
                to().use { r.body.byteStream().copyTo(it) }
            }
        } catch (e: IOException) {
            throw outOfReach(e)
        }
    }

    private companion object {
        val EMPTY = ByteArray(0).toRequestBody()
    }
}
