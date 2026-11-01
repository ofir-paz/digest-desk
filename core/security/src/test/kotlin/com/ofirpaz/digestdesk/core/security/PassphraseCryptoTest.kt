package com.ofirpaz.digestdesk.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PassphraseCryptoTest {
    private val fast = 2_000   // iterations: low only so the tests run quickly
    private val plain = "my reading state and notes".toByteArray()

    @Test
    fun `round trip`() {
        val locked = PassphraseCrypto.encrypt(plain, "correct horse".toCharArray(), fast)
        assertTrue(PassphraseCrypto.isEncrypted(locked))
        assertArrayEquals(plain, PassphraseCrypto.decrypt(locked, "correct horse".toCharArray()))
    }

    @Test
    fun `the file hides the content`() {
        val locked = PassphraseCrypto.encrypt(plain, "pw".toCharArray(), fast)
        assertFalse(String(locked, Charsets.ISO_8859_1).contains("reading state"))
    }

    @Test
    fun `the wrong passphrase is refused`() {
        val locked = PassphraseCrypto.encrypt(plain, "right".toCharArray(), fast)
        assertThrows(WrongPassphraseException::class.java) { PassphraseCrypto.decrypt(locked, "wrong".toCharArray()) }
    }

    @Test
    fun `any changed byte is refused, header included`() {
        val locked = PassphraseCrypto.encrypt(plain, "pw".toCharArray(), fast)
        for (i in locked.indices) {
            val copy = locked.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertThrows("byte $i", WrongPassphraseException::class.java) { PassphraseCrypto.decrypt(copy, "pw".toCharArray()) }
        }
    }

    @Test
    fun `the same input locks differently each time`() {
        val a = PassphraseCrypto.encrypt(plain, "pw".toCharArray(), fast)
        val b = PassphraseCrypto.encrypt(plain, "pw".toCharArray(), fast)
        assertNotEquals(a.toList(), b.toList())
    }

    @Test
    fun `junk, truncated files and absurd work factors are refused quickly`() {
        assertFalse(PassphraseCrypto.isEncrypted("PK\u0003\u0004zip".toByteArray()))
        assertThrows(WrongPassphraseException::class.java) { PassphraseCrypto.decrypt("not encrypted".toByteArray(), "pw".toCharArray()) }
        val locked = PassphraseCrypto.encrypt(plain, "pw".toCharArray(), fast)
        assertThrows(WrongPassphraseException::class.java) { PassphraseCrypto.decrypt(locked.copyOf(30), "pw".toCharArray()) }
        val hostile = locked.copyOf().also { it[4] = 0x7F }   // claims billions of iterations
        assertThrows(WrongPassphraseException::class.java) { PassphraseCrypto.decrypt(hostile, "pw".toCharArray()) }
    }

    @Test
    fun `an empty passphrase is not allowed`() {
        assertThrows(IllegalArgumentException::class.java) { PassphraseCrypto.encrypt(plain, CharArray(0), fast) }
    }
}
