package io.creies.keel.banker

import io.creies.keel.banker.domain.AssistantStatus
import io.creies.keel.banker.domain.KnownModel
import io.creies.keel.banker.domain.ModelPrice
import io.creies.keel.banker.domain.Provider
import io.creies.keel.banker.domain.SetupReading
import io.creies.keel.banker.domain.formOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupTest {
    private val home = "http://192.168.1.5:11434/v1"
    private val known = KnownModel(Provider.OpenAi, "https://api.openai.com/v1", "made-up", ModelPrice(1, 1, 1))
    private val status = AssistantStatus(ready = false, listens = false, spent = 0, stopped = false, models = listOf(known), local = listOf(home))

    @Test
    fun `a model of the network needs neither a key nor a permission nor a price`() {
        val form = formOf(status).withLocal(status.local).copy(model = "small", limit = "")
        val read = SetupReading(form, "", "", status)
        assertTrue(read.isReady && read.staysHome)
        val sent = read.input()
        assertEquals(home, sent.url)
        assertEquals(ModelPrice(0, 0, 0), sent.price)
        assertTrue(sent.accepted && sent.key == null && sent.voice == null)
    }

    @Test
    fun `what listens somewhere else still needs its key and the permission`() {
        val form = formOf(status).withLocal(status.local).copy(model = "small", listens = true)
        val read = SetupReading(form, "", "", status)
        assertFalse(read.staysHome)
        assertEquals(listOf("api.openai.com"), read.leavesTo)
        assertNotNull(read.voiceKeyError)
        assertNotNull(read.acceptedError)
    }

    @Test
    fun `any other provider asks for everything, also after having seen a local one`() {
        val form = formOf(status).withLocal(status.local).withProvider(Provider.OpenAi, status.models)
        val read = SetupReading(form, "", "", status)
        assertFalse(form.isLocal)
        assertNotNull(read.keyError)
        assertNotNull(read.acceptedError)
    }
}
