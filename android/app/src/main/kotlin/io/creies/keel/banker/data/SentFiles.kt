package io.creies.keel.banker.data


/** The recordings and photos sent during one session, to retry a message without choosing them again. */
class SentFiles {
    private var files: MutableMap<String, Attached>? = HashMap()

    @Synchronized
    fun keep(message: String, attached: Attached) {
        if (!attached.isEmpty) files?.put(message, attached)
    }

    @Synchronized
    operator fun get(message: String) = files?.get(message)

    /** A late send cannot restore the files of a closed session. */
    @Synchronized
    fun close() {
        files = null
    }
}
