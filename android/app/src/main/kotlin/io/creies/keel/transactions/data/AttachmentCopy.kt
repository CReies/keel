package io.creies.keel.transactions.data

import java.io.InputStream
import java.io.OutputStream

/** Stop at the first oversized chunk instead of reading the rest of a long video. */
internal fun copyAttachment(source: InputStream, to: OutputStream, limit: Long): Boolean {
    val piece = ByteArray(64 * 1024)
    var size = 0L
    while (true) {
        val n = source.read(piece)
        if (n < 0) return size > 0
        size += n
        if (size > limit) return false
        to.write(piece, 0, n)
    }
}
