package io.creies.keel.core.files

import java.io.InputStream

/** Up to a limit. `null` if there is more. */
fun InputStream.readUpTo(limit: Int): ByteArray? = readNBytes(limit + 1).takeIf { it.size <= limit }
