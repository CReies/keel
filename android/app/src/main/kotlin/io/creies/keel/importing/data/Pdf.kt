package io.creies.keel.importing.data

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import io.creies.keel.core.network.json
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

/** A made-up address: nothing leaves the phone. */
private const val HOME = "https://keel.invalid"
private const val PATIENCE = 60_000L

@Serializable
class PdfText(val lines: List<String> = emptyList(), /** It asks for another password. */ val locked: Boolean = false, val broken: Boolean = false)

/**
 * The PDF reader of the web, in a page of the app that has no screen and no network: whatever it asks for is
 * answered from here, and only its own files and the PDF exist. All of it runs on the main thread, but the reading.
 */
@SuppressLint("SetJavaScriptEnabled")
class PdfReader(context: Context) {
    private val assets = context.applicationContext.assets
    private val files = ConcurrentHashMap<String, ByteArray>()
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<PdfText>>()
    private val ready = CompletableDeferred<Boolean>()
    private var count = 0

    private inner class Bridge {
        @JavascriptInterface
        fun ready() {
            ready.complete(true)
        }

        @JavascriptInterface
        fun done(id: String, result: String) {
            waiting[id]?.complete(runCatching { json.decodeFromString(PdfText.serializer(), result) }.getOrElse { PdfText(broken = true) })
        }
    }

    private inner class Inside : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse = answer(request.url)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            ready.complete(false)
            waiting.values.forEach { it.complete(PdfText(broken = true)) }
            return true
        }
    }

    private val web = WebView(context.applicationContext).apply {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.setGeolocationEnabled(false)
        // It would ask Google about the address.
        settings.safeBrowsingEnabled = false
        webViewClient = Inside()
        addJavascriptInterface(Bridge(), "Keel")
        loadUrl("$HOME/index.html")
    }

    private fun answer(url: Uri): WebResourceResponse {
        val path = url.path.orEmpty().trimStart('/')
        val body = when {
            "${url.scheme}://${url.host}" != HOME -> null
            path.startsWith("file/") -> files[path.removePrefix("file/")]?.inputStream()
            else -> try {
                assets.open("pdf/$path")
            } catch (_: IOException) {
                null
            }
        } ?: return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        val type = when (path.substringAfterLast('.', "")) {
            "html" -> "text/html"
            "js", "mjs" -> "text/javascript"
            "wasm" -> "application/wasm"
            else -> "application/octet-stream"
        }
        return WebResourceResponse(type, "utf-8", body)
    }

    suspend fun read(data: ByteArray, password: String?): PdfText = withContext(Dispatchers.Main) {
        if (withTimeoutOrNull(PATIENCE) { ready.await() } != true) return@withContext PdfText(broken = true)
        val id = "${count++}"
        val result = CompletableDeferred<PdfText>()
        files[id] = data
        waiting[id] = result
        try {
            web.evaluateJavascript("read(${JsonPrimitive(id)}, ${JsonPrimitive(password)})", null)
            withTimeoutOrNull(PATIENCE) { result.await() } ?: PdfText(broken = true)
        } finally {
            files -= id
            waiting -= id
        }
    }

    fun close() = web.destroy()
}
