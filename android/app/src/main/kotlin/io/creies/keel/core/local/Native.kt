package io.creies.keel.core.local

/** What Keel answers without a server. It is made from `crates/phone`, which names it too. */
class Answer(val status: Int, val kind: String, val disposition: String, val body: ByteArray)

/** The same Keel of the server, inside the app. It writes to the disk: never from the main thread. */
object Native {
    init {
        System.loadLibrary("keel_phone")
    }

    /** Opens what there is in that folder, or starts from nothing. */
    @JvmStatic
    external fun start(folder: String)

    @JvmStatic
    external fun answer(method: String, path: String, kind: String?, body: ByteArray): Answer
}
