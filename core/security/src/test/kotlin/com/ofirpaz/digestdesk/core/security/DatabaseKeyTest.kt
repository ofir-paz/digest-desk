package com.ofirpaz.digestdesk.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DatabaseKeyTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val vault = Vault.forTesting()
    private fun keyFile() = File(tmp.root, "nested/db.key")

    @Test
    fun `creates a 32 byte key and returns the same one next time`() {
        val key = DatabaseKey(keyFile(), vault)
        val first = key.passphrase()
        assertEquals(32, first.size)
        assertArrayEquals(first, key.passphrase())
        assertArrayEquals(first, DatabaseKey(keyFile(), vault).passphrase())
    }

    @Test
    fun `different installs get different keys`() {
        val a = DatabaseKey(File(tmp.root, "a.key"), vault).passphrase()
        val b = DatabaseKey(File(tmp.root, "b.key"), vault).passphrase()
        assertNotEquals(a.toList(), b.toList())
    }

    @Test
    fun `the key file does not contain the raw key`() {
        val key = DatabaseKey(keyFile(), vault)
        val raw = key.passphrase()
        val onDisk = keyFile().readBytes()
        assertEquals(false, onDisk.toList().windowed(raw.size).any { it == raw.toList() })
        assertTrue(onDisk.size > raw.size)
    }

    @Test
    fun `no temp file is left behind`() {
        DatabaseKey(keyFile(), vault).passphrase()
        assertFalse(File(tmp.root, "nested/db.key.tmp").exists())
    }

    @Test
    fun `destroy removes the key so a new one is generated`() {
        val key = DatabaseKey(keyFile(), vault)
        val old = key.passphrase()
        key.destroy()
        assertFalse(keyFile().exists())
        assertNotEquals(old.toList(), key.passphrase().toList())
    }
}
