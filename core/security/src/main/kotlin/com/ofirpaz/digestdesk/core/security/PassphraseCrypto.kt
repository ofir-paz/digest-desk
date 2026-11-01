package com.ofirpaz.digestdesk.core.security

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Wrong passphrase, or the file was damaged or altered. The two cannot be told apart, on purpose. */
public class WrongPassphraseException : Exception("Wrong passphrase, or the file is damaged")

/**
 * Locks a backup file with a passphrase the user chooses: AES-256-GCM, key from PBKDF2-HMAC-SHA256 with a
 * random salt. This is for files that leave the phone (exports); data on the phone is protected by the
 * Keystore instead. File layout: `DDX1` | iterations (4 bytes) | salt (16) | iv (12) | ciphertext+tag.
 */
public object PassphraseCrypto {
    private val MAGIC = "DDX1".toByteArray(Charsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    public const val DEFAULT_ITERATIONS: Int = 310_000
    private const val MAX_ITERATIONS = 2_000_000

    /** True if [data] is a file made by [encrypt]. */
    public fun isEncrypted(data: ByteArray): Boolean =
        data.size > MAGIC.size && MAGIC.indices.all { data[it] == MAGIC[it] }

    public fun encrypt(plain: ByteArray, passphrase: CharArray, iterations: Int = DEFAULT_ITERATIONS): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase is empty" }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        val header = MAGIC + intBytes(iterations) + salt + iv
        cipher.updateAAD(header)               // the header can't be altered without detection
        return header + cipher.doFinal(plain)
    }

    /** @throws WrongPassphraseException if the passphrase is wrong or the file was changed. */
    public fun decrypt(data: ByteArray, passphrase: CharArray): ByteArray {
        val headerSize = MAGIC.size + 4 + SALT_BYTES + IV_BYTES
        if (!isEncrypted(data) || data.size < headerSize + TAG_BITS / 8) throw WrongPassphraseException()
        val iterations = bytesInt(data, MAGIC.size)
        if (iterations !in 1_000..MAX_ITERATIONS) throw WrongPassphraseException()   // a hostile file can't make us spin
        val salt = data.copyOfRange(MAGIC.size + 4, MAGIC.size + 4 + SALT_BYTES)
        val iv = data.copyOfRange(MAGIC.size + 4 + SALT_BYTES, headerSize)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
            cipher.updateAAD(data.copyOfRange(0, headerSize))
            cipher.doFinal(data, headerSize, data.size - headerSize)
        } catch (_: GeneralSecurityException) {
            throw WrongPassphraseException()
        }
    }

    private fun key(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        try {
            return SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun intBytes(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun bytesInt(b: ByteArray, at: Int) =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)
}
