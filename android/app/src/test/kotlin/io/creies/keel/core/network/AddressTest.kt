package io.creies.keel.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddressTest {
    @Test
    fun `reads the address, and without encryption only a private one`() {
        fun url(text: String) = (readAddress(text) as? Address.Valid)?.url
        assertEquals("https://keel.example.com", url(" keel.example.com/ "))
        assertEquals("https://keel.example.com:8443", url("https://keel.example.com:8443/cuentas?x=1"))
        assertEquals("http://192.168.1.20:8080", url("http://192.168.1.20:8080"))
        assertEquals("http://10.0.2.2:8080", url("http://10.0.2.2:8080"))
        assertNull(url("http://keel.example.com"))
        assertNull(url("http://172.32.0.1"))
        assertNull(url("http://10.example.com"))
        assertNull(url("http://192.168.1.1.example.com"))
        assertNull(url("http://127.example.net"))
        assertEquals("http://172.31.255.1", url("http://172.31.255.1"))
        assertEquals("http://keel.local:8080", url("http://keel.local:8080"))
        assertNull(url(""))
        assertNull(url("two words"))
    }
}
