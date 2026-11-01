package com.ofirpaz.digestdesk.core.data.files

import com.ofirpaz.digestdesk.core.security.Vault
import com.ofirpaz.digestdesk.core.security.VaultException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EditionFileStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val vault = Vault.forTesting()
    private fun store() = EditionFileStore(File(tmp.root, "editions"), vault)

    @Test
    fun `stage then commit makes the edition readable`() {
        val s = store()
        s.stage("issue-1", "<div>hello zebra</div>")
        assertNull("not visible until committed", s.read("issue-1"))
        s.commit("issue-1")
        assertEquals("<div>hello zebra</div>", s.read("issue-1"))
        assertEquals(setOf("issue-1"), s.ids())
    }

    @Test
    fun `the file on disk is ciphertext`() {
        val s = store()
        s.stage("issue-1", "<div>a very distinctive sentence</div>")
        s.commit("issue-1")
        val bytes = File(tmp.root, "editions/issue-1.html.enc").readBytes()
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("distinctive"))
    }

    @Test
    fun `discard keeps the previous copy`() {
        val s = store()
        s.stage("issue-1", "old"); s.commit("issue-1")
        s.stage("issue-1", "new"); s.discard("issue-1")
        assertEquals("old", s.read("issue-1"))
        assertEquals(emptyList<String>(), File(tmp.root, "editions").list()!!.filter { it.endsWith(".new") })
    }

    @Test
    fun `a tampered file is rejected`() {
        val s = store()
        s.stage("issue-1", "text"); s.commit("issue-1")
        val f = File(tmp.root, "editions/issue-1.html.enc")
        f.writeBytes(f.readBytes().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() })
        assertThrows(VaultException::class.java) { s.read("issue-1") }
    }

    @Test
    fun `one edition's file cannot be swapped in for another's`() {
        val s = store()
        s.stage("issue-1", "one"); s.commit("issue-1")
        s.stage("issue-2", "two"); s.commit("issue-2")
        val dir = File(tmp.root, "editions")
        File(dir, "issue-1.html.enc").copyTo(File(dir, "issue-2.html.enc"), overwrite = true)
        assertThrows(VaultException::class.java) { s.read("issue-2") }
    }

    @Test
    fun `ids that could escape the folder are refused`() {
        val s = store()
        for (bad in listOf("../evil", "a/b", "..", ".hidden", "", "x".repeat(65), "a b")) {
            assertThrows(bad, IllegalArgumentException::class.java) { s.stage(bad, "x") }
        }
        assertFalse(File(tmp.root, "evil.html.enc.new").exists())
    }

    @Test
    fun `delete and deleteAll`() {
        val s = store()
        s.stage("a", "1"); s.commit("a")
        s.stage("b", "2"); s.commit("b")
        s.delete("a")
        assertEquals(setOf("b"), s.ids())
        s.deleteAll()
        assertTrue(s.ids().isEmpty())
        assertNull(s.read("b"))
    }
}
