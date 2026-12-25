package io.creies.keel.core.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val PRIVATE_HOST = Regex("""localhost|127\..+|10\..+|192\.168\..+|172\.(1[6-9]|2\d|3[01])\..+|.+\.local""")

sealed interface Address {
    data class Valid(val url: String) : Address
    data class Wrong(val why: String) : Address
}

/** The address typed on the first use. Without encryption, only inside a private network. */
fun readAddress(text: String): Address {
    val typed = text.trim().trimEnd('/')
    val url: HttpUrl = (if ("://" in typed) typed else "https://$typed").toHttpUrlOrNull()
        ?: return Address.Wrong("Escribe la dirección con la que abres Keel, como keel.example.com.")
    if (!url.isHttps && !PRIVATE_HOST.matches(url.host)) {
        return Address.Wrong("Sin https, la contraseña viajaría sin cifrar. Solo se permite dentro de tu red local.")
    }
    return Address.Valid(url.newBuilder().encodedPath("/").query(null).fragment(null).username("").password("").build().toString().trimEnd('/'))
}
