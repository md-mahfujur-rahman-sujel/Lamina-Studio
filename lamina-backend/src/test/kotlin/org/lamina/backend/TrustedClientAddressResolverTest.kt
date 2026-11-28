package org.lamina.backend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.lamina.backend.security.TrustedClientAddressResolver

class TrustedClientAddressResolverTest {
    @Test
    fun `ignores forwarded address headers from untrusted peers`() {
        val resolver = TrustedClientAddressResolver("10.0.0.0/8")
        assertEquals("203.0.113.4", resolver.resolve("203.0.113.4", "198.51.100.99"))
    }

    @Test
    fun `walks trusted proxy chain from the network edge to the first untrusted client`() {
        val resolver = TrustedClientAddressResolver("10.0.0.0/8,192.0.2.0/24")
        assertEquals(
            "198.51.100.27",
            resolver.resolve("10.2.3.4", "198.51.100.27, 192.0.2.14"),
        )
    }

    @Test
    fun `falls back to the socket peer when proxy header contains no valid addresses`() {
        val resolver = TrustedClientAddressResolver("10.0.0.0/8")
        assertEquals("10.1.1.1", resolver.resolve("10.1.1.1", "forged.example, !bad"))
    }
}
