package com.ofirpaz.digestdesk.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class VaultTest {
    private val vault = Vault.forTesting()

    @Test
    fun `sealed value opens back to the original`() {
        val sealed = vault.sealString("saved paper: arxiv:2606.31282", "notes")
        assertEquals("saved paper: arxiv:2606.31282", vault.openString(sealed, "notes"))
    }

    @Test
    fun `sealed bytes do not contain the plaintext`() {
        val sealed = vault.sealString("my-very-private-note", "notes")
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("private"))
    }

    @Test
    fun `sealing the same value twice gives different bytes`() {
        val a = vault.sealString("same", "p")
        val b = vault.sealString("same", "p")
        assertNotEquals(a.toList(), b.toList())
    }

    @Test
    fun `a flipped byte is rejected`() {
        val sealed = vault.sealString("hello", "p")
        for (i in sealed.indices) {
            val copy = sealed.copyOf()
            copy[i] = (copy[i].toInt() xor 1).toByte()
            assertThrows("byte $i", VaultException::class.java) { vault.open(copy, "p") }
        }
    }

    @Test
    fun `a value cannot be opened for another purpose`() {
        val sealed = vault.sealString("token", "secret:github")
        assertThrows(VaultException::class.java) { vault.open(sealed, "secret:zotero") }
    }

    @Test
    fun `another vault cannot open it`() {
        val sealed = vault.sealString("token", "p")
        assertThrows(VaultException::class.java) { Vault.forTesting().open(sealed, "p") }
    }

    @Test
    fun `truncated and empty input is rejected`() {
        val sealed = vault.sealString("hello", "p")
        assertThrows(VaultException::class.java) { vault.open(sealed.copyOf(5), "p") }
        assertThrows(VaultException::class.java) { vault.open(ByteArray(0), "p") }
    }

    @Test
    fun `empty and unicode values survive`() {
        assertEquals("", vault.openString(vault.sealString("", "p"), "p"))
        val text = "שלום · ∇L(θ) ≈ 0 · 学习"
        assertEquals(text, vault.openString(vault.sealString(text, "p"), "p"))
    }

    @Test
    fun `raw bytes round trip`() {
        val bytes = ByteArray(1000) { it.toByte() }
        assertArrayEquals(bytes, vault.open(vault.seal(bytes, "p"), "p"))
    }
}
