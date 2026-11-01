package com.ofirpaz.digestdesk.core.security

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SecretTest {
    private val token = "ghp_exampleExampleExample1234567890"  // safety:ignore (fake test value)

    @Test
    fun `toString never reveals the value`() {
        val secret = Secret(token)
        assertEquals("Secret(***)", secret.toString())
        assertFalse("header: $secret".contains(token))
        assertFalse(listOf(secret).toString().contains(token))
        assertFalse(mapOf("auth" to secret).toString().contains(token))
    }

    @Test
    fun `reveal returns the value`() {
        assertEquals(token, Secret(token).reveal())
    }

    @Test
    fun `equality compares values`() {
        assertEquals(Secret("a"), Secret("a"))
    }
}
