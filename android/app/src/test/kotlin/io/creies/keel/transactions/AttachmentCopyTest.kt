package io.creies.keel.transactions

import io.creies.keel.transactions.data.copyAttachment
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentCopyTest {
    @Test
    fun copiesExactlyTheLimitButRejectsEmptyAndOversizedFiles() {
        val bytes = ByteArray(65537) { it.toByte() }
        val output = ByteArrayOutputStream()
        assertFalse(copyAttachment(byteArrayOf().inputStream(), output, 65537))
        assertTrue(copyAttachment(bytes.inputStream(), output, 65537))
        assertArrayEquals(bytes, output.toByteArray())
        output.reset()
        assertFalse(copyAttachment(bytes.inputStream(), output, 65536))
        assertArrayEquals(bytes.copyOf(65536), output.toByteArray())
    }
}
