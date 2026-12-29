package io.creies.keel.core.network

import io.creies.keel.core.language.tr
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private const val OCTET = """\.(25[0-5]|2[0-4]\d|1?\d?\d)"""

/** A whole private address: a public name may begin like one, such as `10.example.com`. */
private val PRIVATE_HOST = Regex("""localhost|(127|10)($OCTET){3}|(192\.168|172\.(1[6-9]|2\d|3[01]))($OCTET){2}|.+\.local""")

sealed interface Address {
    data class Valid(val url: String) : Address
    data class Wrong(val why: String) : Address
}

private val NOT_PRIVATE = tr("Sin https, la contraseña viajaría sin cifrar. Solo se permite dentro de tu red local.")

/** Without encryption, only inside a private network: also for an address accepted by an earlier version. */
internal fun requireSafe(url: HttpUrl) {
    if (!url.isHttps && !PRIVATE_HOST.matches(url.host)) throw ApiError(OFFLINE, NOT_PRIVATE)
}

/** The address typed on the first use. */
fun readAddress(text: String): Address {
    val typed = text.trim().trimEnd('/')
    val url: HttpUrl = (if ("://" in typed) typed else "https://$typed").toHttpUrlOrNull()
        ?: return Address.Wrong(tr("Escribe la dirección con la que abres Keel, como keel.example.com."))
    if (!url.isHttps && !PRIVATE_HOST.matches(url.host)) {
        return Address.Wrong(NOT_PRIVATE)
    }
    return Address.Valid(url.newBuilder().encodedPath("/").query(null).fragment(null).username("").password("").build().toString().trimEnd('/'))
}
