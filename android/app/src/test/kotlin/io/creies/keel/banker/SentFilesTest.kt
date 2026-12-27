package io.creies.keel.banker

import io.creies.keel.banker.data.Attached
import io.creies.keel.banker.data.SentFiles
import java.io.File
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SentFilesTest {
    @Test
    fun retryOnlyKnowsTheRecordingsOfThisSession() {
        val first = SentFiles()
        val second = SentFiles()
        val voice = Attached(voice = File("recording"), seconds = 2)
        first.keep("message", voice)
        first.keep("message", Attached())
        assertSame(voice, first["message"])
        assertNull(second["message"])
        first.close()
        first.keep("message", voice)
        assertNull(first["message"])
    }
}
