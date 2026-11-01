package com.ofirpaz.digestdesk.core.data.files

import com.ofirpaz.digestdesk.core.model.EditionIds
import com.ofirpaz.digestdesk.core.security.Vault
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Keeps each edition's HTML on disk, encrypted with the [Vault]. A plain copy never exists on the
 * device, so a copied file or a backup shows only ciphertext. The reader decrypts into memory and
 * hands the text to the page.
 *
 * Writes are two steps ([stage] then [commit]) so the database and the file can change together: if the
 * database update fails, [discard] leaves the previous copy untouched.
 */
public class EditionFileStore(private val dir: File, private val vault: Vault) {

    /** Encrypts [html] into a pending file. The edition is not replaced until [commit]. */
    public fun stage(id: String, html: String) {
        dir.mkdirs()
        pending(id).writeBytes(vault.sealString(html, purpose(id)))
    }

    public fun commit(id: String) {
        Files.move(
            pending(id).toPath(),
            final(id).toPath(),
            StandardCopyOption.REPLACE_EXISTING,
            StandardCopyOption.ATOMIC_MOVE,
        )
    }

    public fun discard(id: String) {
        pending(id).delete()
    }

    /** The edition's HTML, or null if it isn't stored. Throws if the file was tampered with. */
    public fun read(id: String): String? {
        val file = final(id)
        if (!file.exists()) return null
        return vault.openString(file.readBytes(), purpose(id))
    }

    public fun delete(id: String) {
        final(id).delete()
        pending(id).delete()
    }

    public fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
    }

    /** IDs of the editions stored on disk. */
    public fun ids(): Set<String> =
        dir.listFiles { f -> f.name.endsWith(SUFFIX) }?.map { it.name.removeSuffix(SUFFIX) }?.toSet().orEmpty()

    private fun final(id: String) = File(dir, checked(id) + SUFFIX)
    private fun pending(id: String) = File(dir, checked(id) + SUFFIX + ".new")

    private fun checked(id: String): String {
        require(EditionIds.isValid(id)) { "Invalid edition id" }
        return id
    }

    // The id is part of the purpose, so one edition's file can't be swapped in for another's.
    private fun purpose(id: String) = "edition-html:$id"

    private companion object {
        const val SUFFIX = ".html.enc"
    }
}
