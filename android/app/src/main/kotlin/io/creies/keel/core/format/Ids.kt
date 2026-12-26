package io.creies.keel.core.format

import java.security.SecureRandom
import java.util.UUID

private val random = SecureRandom()

/** UUID v7: it starts with the time, so transactions of the same day stay in order. */
fun newId(now: Long = System.currentTimeMillis()): String {
    val high = (now shl 16) or 0x7000L or (random.nextLong() and 0x0fff)
    val low = (random.nextLong() ushr 2) or Long.MIN_VALUE
    return UUID(high, low).toString()
}
