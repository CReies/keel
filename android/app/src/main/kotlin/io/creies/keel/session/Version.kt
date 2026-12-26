package io.creies.keel.session

/** What to tell when the app and the server are not from the same release. */
fun mismatch(app: String, server: String?): String? {
    fun release(v: String) = v.split(".").let { (it.getOrNull(0)?.toIntOrNull() ?: 0) * 1000 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }
    val (here, there) = release(app) to release(server ?: return null)
    return when {
        here > there -> "El servidor tiene una versión anterior a la app ($server). Actualízalo para que todo funcione."
        here < there -> "Hay una versión nueva de la app ($server)."
        else -> null
    }
}
