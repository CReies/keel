package io.creies.keel.session.server

import io.creies.keel.core.language.tr

/** What to tell when the app and the server are not from the same release. */
fun mismatch(app: String, server: String?): String? {
    fun release(v: String) = v.split(".").let { (it.getOrNull(0)?.toIntOrNull() ?: 0) * 1000 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }
    val (here, there) = release(app) to release(server ?: return null)
    return when {
        here > there -> tr("El servidor tiene una versión anterior a la app ({server}). Actualízalo para que todo funcione.", "server" to server)
        here < there -> tr("Hay una versión nueva de la app ({server}).", "server" to server)
        else -> null
    }
}
