package com.seriee.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Optional password encryption for backup files (issue #405).
 *
 * The user decides: no password keeps today's plain `.json` / `.zip`
 * backup byte-for-byte; with a password the same payload is wrapped in
 * this container so the file is safe in any cloud folder.
 *
 * Container layout (all integers big-endian):
 * ```
 * magic      8 bytes  "SERIEENC"
 * version    1 byte   1
 * kdfId      1 byte   1 = PBKDF2-HmacSHA256
 * iterations 4 bytes  PBKDF2 iteration count used for this file
 * saltLen    1 byte   followed by the random salt
 * ivLen      1 byte   followed by the random GCM IV
 * ciphertext rest     AES-256-GCM, 128-bit tag appended by the cipher
 * ```
 * The whole header is fed to GCM as additional authenticated data, so
 * tampering with the salt, IV or iteration count fails authentication
 * exactly like a wrong password does. The iteration count is read from
 * the file (bounded) so it can be raised later without breaking old
 * backups. Passwords are [CharArray]s and are wiped by callers after
 * use; nothing here persists a password anywhere.
 */
internal object BackupCrypto {

    val MAGIC = "SERIEENC".toByteArray(Charsets.US_ASCII)
    const val VERSION = 2
    private const val VERSION_1 = 1
    const val KDF_PBKDF2_SHA256 = 1

    /** OWASP-recommended PBKDF2-HmacSHA256 work factor for new files. */
    const val DEFAULT_ITERATIONS = 600_000

    // Bounds for values read back from an untrusted file header: a crafted
    // header must not be able to make restore burn unbounded CPU/memory.
    const val MIN_ITERATIONS = 10_000
    // 2x the current writer factor: a crafted header cannot make a
    // preview/import attempt burn 8x the intended CPU (hunt9 L5).
    const val MAX_ITERATIONS = 1_200_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val TAG_BITS = 128
    private const val CHUNK_BYTES = 64 * 1024

    /** True when [prefix] starts with the encrypted-backup magic. */
    fun isEncrypted(prefix: ByteArray): Boolean =
        prefix.size >= MAGIC.size &&
            MAGIC.indices.all { prefix[it] == MAGIC[it] }

    fun encrypt(
        plain: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS
    ): ByteArray {
        val out = ByteArrayOutputStream(plain.size + 64)
        encrypt(ByteArrayInputStream(plain), out, password, iterations)
        return out.toByteArray()
    }

    fun decrypt(encrypted: ByteArray, password: CharArray): ByteArray {
        val out = ByteArrayOutputStream(encrypted.size)
        decrypt(ByteArrayInputStream(encrypted), out, password)
        return out.toByteArray()
    }

    /** Streaming encrypt so a full ZIP backup never sits in memory twice. */
    fun encrypt(
        input: InputStream,
        output: OutputStream,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        onProgress: ((Long) -> Unit)? = null,
    ) {
        require(password.isNotEmpty()) { "password must not be empty" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "iterations out of range" }
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val verifierIv = ByteArray(IV_BYTES).also(random::nextBytes)
        val key = deriveKey(password, salt, iterations)
        // v2 header carries a password verifier (hunt10 L7): a known
        // constant encrypted under the derived key with its own IV, so
        // a wrong password fails immediately instead of after
        // decrypting the whole payload to the final tag check.
        val headerPrefix = buildHeader(iterations, salt, iv)
        val verifierCipher = Cipher.getInstance("AES/GCM/NoPadding")
        verifierCipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, verifierIv))
        verifierCipher.updateAAD(headerPrefix)
        val verifier = verifierCipher.doFinal(VERIFIER_PLAINTEXT)
        val header = headerPrefix + byteArrayOf(verifierIv.size.toByte()) + verifierIv +
            byteArrayOf(verifier.size.toByte()) + verifier
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        output.write(header)
        val buffer = ByteArray(CHUNK_BYTES)
        var processed = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) {
                cipher.update(buffer, 0, read)?.let(output::write)
                processed += read
                // Also the cancellation checkpoint: the callback may
                // throw CancellationException to stop mid-stream.
                onProgress?.invoke(processed)
            }
        }
        output.write(cipher.doFinal())
        output.flush()
    }

    /**
     * Streaming decrypt. Throws [BackupPasswordException] for a wrong
     * password or any tampering, [BackupCryptoFormatException] when the
     * file is not a well-formed encrypted backup at all. Plaintext
     * written before the tag check fails must be discarded by the
     * caller — restore decrypts into a staging temp file for exactly
     * this reason.
     */
    fun decrypt(
        input: InputStream,
        output: OutputStream,
        password: CharArray,
        maxPlainBytes: Long = Long.MAX_VALUE,
        onProgress: ((Long) -> Unit)? = null,
    ) {
        if (password.isEmpty()) throw BackupPasswordException()
        val header = readHeader(input)
        val key = deriveKey(password, header.salt, header.iterations)
        if (header.verifier != null && header.verifierIv != null) {
            val verifierCipher = Cipher.getInstance("AES/GCM/NoPadding")
            verifierCipher.init(
                Cipher.DECRYPT_MODE, key,
                GCMParameterSpec(TAG_BITS, header.verifierIv)
            )
            verifierCipher.updateAAD(header.prefixBytes)
            val ok = runCatching {
                verifierCipher.doFinal(header.verifier)
                    .contentEquals(VERIFIER_PLAINTEXT)
            }.getOrDefault(false)
            if (!ok) throw BackupPasswordException()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, header.iv))
        cipher.updateAAD(header.bytes)
        val buffer = ByteArray(CHUNK_BYTES)
        // Plaintext is capped while streaming (issue #461): restore
        // limits only apply after decryption, so without this a huge
        // crafted file fills storage before anything rejects it.
        var written = 0L
        fun writeCapped(bytes: ByteArray) {
            written += bytes.size
            if (written > maxPlainBytes) throw BackupTooLargeException()
            output.write(bytes)
        }
        var processed = 0L
        try {
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) {
                    cipher.update(buffer, 0, read)?.let(::writeCapped)
                    processed += read
                    onProgress?.invoke(processed)
                }
            }
            writeCapped(cipher.doFinal())
        } catch (e: AEADBadTagException) {
            throw BackupPasswordException(e)
        }
        output.flush()
    }

    private val VERIFIER_PLAINTEXT =
        "seriee-backup-verifier-v2".toByteArray(Charsets.US_ASCII)

    private class Header(
        val bytes: ByteArray,
        val iterations: Int,
        val salt: ByteArray,
        val iv: ByteArray,
        val prefixBytes: ByteArray = bytes,
        val verifierIv: ByteArray? = null,
        val verifier: ByteArray? = null
    )

    private fun buildHeader(iterations: Int, salt: ByteArray, iv: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        out.write(VERSION)
        out.write(KDF_PBKDF2_SHA256)
        out.write((iterations ushr 24) and 0xFF)
        out.write((iterations ushr 16) and 0xFF)
        out.write((iterations ushr 8) and 0xFF)
        out.write(iterations and 0xFF)
        out.write(salt.size)
        out.write(salt)
        out.write(iv.size)
        out.write(iv)
        return out.toByteArray()
    }

    private fun readHeader(input: InputStream): Header {
        val fixed = ByteArray(MAGIC.size + 2 + 4)
        if (!readFully(input, fixed)) throw BackupCryptoFormatException()
        if (!isEncrypted(fixed)) throw BackupCryptoFormatException()
        val version = fixed[MAGIC.size].toInt() and 0xFF
        val kdfId = fixed[MAGIC.size + 1].toInt() and 0xFF
        if ((version != VERSION && version != VERSION_1) ||
            kdfId != KDF_PBKDF2_SHA256
        ) {
            throw BackupCryptoFormatException()
        }
        var iterations = 0
        for (i in 0 until 4) {
            iterations = (iterations shl 8) or (fixed[MAGIC.size + 2 + i].toInt() and 0xFF)
        }
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw BackupCryptoFormatException()
        }
        val saltLen = input.read()
        if (saltLen !in 16..64) throw BackupCryptoFormatException()
        val salt = ByteArray(saltLen)
        if (!readFully(input, salt)) throw BackupCryptoFormatException()
        val ivLen = input.read()
        if (ivLen !in 12..16) throw BackupCryptoFormatException()
        val iv = ByteArray(ivLen)
        if (!readFully(input, iv)) throw BackupCryptoFormatException()
        val prefix = fixed + byteArrayOf(saltLen.toByte()) + salt +
            byteArrayOf(ivLen.toByte()) + iv
        if (version == VERSION_1) return Header(prefix, iterations, salt, iv)
        val verifierIvLen = input.read()
        if (verifierIvLen !in 12..16) throw BackupCryptoFormatException()
        val verifierIv = ByteArray(verifierIvLen)
        if (!readFully(input, verifierIv)) throw BackupCryptoFormatException()
        val verifierLen = input.read()
        if (verifierLen !in 16..64) throw BackupCryptoFormatException()
        val verifier = ByteArray(verifierLen)
        if (!readFully(input, verifier)) throw BackupCryptoFormatException()
        val bytes = prefix + byteArrayOf(verifierIvLen.toByte()) + verifierIv +
            byteArrayOf(verifierLen.toByte()) + verifier
        return Header(bytes, iterations, salt, iv, prefix, verifierIv, verifier)
    }

    private fun readFully(input: InputStream, into: ByteArray): Boolean {
        var offset = 0
        while (offset < into.size) {
            val read = input.read(into, offset, into.size - offset)
            if (read < 0) return false
            offset += read
        }
        return true
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            val keyBytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
            try {
                // SecretKeySpec clones; wipe our copy (hunt10 L3).
                return SecretKeySpec(keyBytes, "AES")
            } finally {
                keyBytes.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }
}

/** Wrong password, or the encrypted backup was modified after writing. */
internal class BackupPasswordException(cause: Throwable? = null) :
    Exception("wrong backup password or tampered file", cause)

/** The file claims to be an encrypted backup but its header is invalid. */
internal class BackupCryptoFormatException :
    Exception("invalid encrypted backup header")

/** Decrypted plaintext exceeded the caller's size cap while streaming. */
internal class BackupTooLargeException :
    Exception("encrypted backup exceeds the restore size limit")
