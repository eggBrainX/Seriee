package com.seriee.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class BackupCryptoTest {

    // Low work factor for tests; production writes DEFAULT_ITERATIONS.
    private val iterations = BackupCrypto.MIN_ITERATIONS
    private val password = "correct horse battery staple".toCharArray()
    private val plain = """{"items":[{"id":"1","title":"Frieren"}]}"""
        .toByteArray(Charsets.UTF_8)

    @Test
    fun roundTripRestoresPlaintext() {
        val encrypted = BackupCrypto.encrypt(plain, password, iterations)
        assertTrue(BackupCrypto.isEncrypted(encrypted))
        assertFalse(encrypted.contentEquals(plain))
        assertArrayEquals(plain, BackupCrypto.decrypt(encrypted, password))
    }

    @Test
    fun roundTripLargePayloadStreams() {
        val big = ByteArray(300_000) { (it % 251).toByte() }
        val encrypted = BackupCrypto.encrypt(big, password, iterations)
        assertArrayEquals(big, BackupCrypto.decrypt(encrypted, password))
    }

    @Test
    fun samePlaintextEncryptsDifferentlyEachTime() {
        // Random salt + IV: two exports of the same library must not
        // produce identical files (that would leak equality).
        val first = BackupCrypto.encrypt(plain, password, iterations)
        val second = BackupCrypto.encrypt(plain, password, iterations)
        assertFalse(first.contentEquals(second))
        assertArrayEquals(plain, BackupCrypto.decrypt(first, password))
        assertArrayEquals(plain, BackupCrypto.decrypt(second, password))
    }

    @Test
    fun wrongPasswordIsRejected() {
        val encrypted = BackupCrypto.encrypt(plain, password, iterations)
        assertThrows(BackupPasswordException::class.java) {
            BackupCrypto.decrypt(encrypted, "wrong password".toCharArray())
        }
    }

    @Test
    fun emptyPasswordIsRejected() {
        val encrypted = BackupCrypto.encrypt(plain, password, iterations)
        assertThrows(BackupPasswordException::class.java) {
            BackupCrypto.decrypt(encrypted, CharArray(0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.encrypt(plain, CharArray(0), iterations)
        }
    }

    @Test
    fun tamperedCiphertextIsRejected() {
        val encrypted = BackupCrypto.encrypt(plain, password, iterations)
        encrypted[encrypted.lastIndex] =
            (encrypted[encrypted.lastIndex].toInt() xor 1).toByte()
        assertThrows(BackupPasswordException::class.java) {
            BackupCrypto.decrypt(encrypted, password)
        }
    }

    @Test
    fun tamperedHeaderIsRejected() {
        // Header is GCM additional authenticated data: flipping a salt
        // byte must fail authentication, not silently derive another key
        // that "works".
        val encrypted = BackupCrypto.encrypt(plain, password, iterations)
        val saltOffset = BackupCrypto.MAGIC.size + 2 + 4 + 1
        encrypted[saltOffset] = (encrypted[saltOffset].toInt() xor 1).toByte()
        assertThrows(BackupPasswordException::class.java) {
            BackupCrypto.decrypt(encrypted, password)
        }
    }

    @Test
    fun truncatedFileIsRejected() {
        val encrypted = BackupCrypto.encrypt(plain, password, iterations)
        assertThrows(BackupPasswordException::class.java) {
            BackupCrypto.decrypt(encrypted.copyOf(encrypted.size - 4), password)
        }
        assertThrows(BackupCryptoFormatException::class.java) {
            BackupCrypto.decrypt(encrypted.copyOf(10), password)
        }
    }

    @Test
    fun plainBackupIsNotDetectedAsEncrypted() {
        assertFalse(BackupCrypto.isEncrypted(plain))
        assertFalse(BackupCrypto.isEncrypted(ByteArray(0)))
        assertFalse(BackupCrypto.isEncrypted("PK\u0003\u0004".toByteArray()))
        assertThrows(BackupCryptoFormatException::class.java) {
            BackupCrypto.decrypt(plain, password)
        }
    }

    @Test
    fun craftedIterationCountIsBounded() {
        // A header claiming an absurd work factor must be refused before
        // any key derivation burns CPU on restore.
        val encrypted = BackupCrypto.encrypt(plain, password, iterations)
        val iterationsOffset = BackupCrypto.MAGIC.size + 2
        encrypted[iterationsOffset] = 0x7F
        encrypted[iterationsOffset + 1] = 0xFF.toByte()
        encrypted[iterationsOffset + 2] = 0xFF.toByte()
        encrypted[iterationsOffset + 3] = 0xFF.toByte()
        assertThrows(BackupCryptoFormatException::class.java) {
            BackupCrypto.decrypt(encrypted, password)
        }
    }

    @Test
    fun decryptPlaintextCapIsEnforcedWhileStreaming() {
        // Issue #461: restore limits apply only after decryption, so the
        // decrypt stream itself must refuse oversized plaintext.
        val encrypted = BackupCrypto.encrypt(plain, password, iterations)
        assertThrows(BackupTooLargeException::class.java) {
            BackupCrypto.decrypt(
                ByteArrayInputStream(encrypted), ByteArrayOutputStream(),
                password, maxPlainBytes = (plain.size - 1).toLong()
            )
        }
        val out = ByteArrayOutputStream()
        BackupCrypto.decrypt(
            ByteArrayInputStream(encrypted), out, password,
            maxPlainBytes = plain.size.toLong()
        )
        assertArrayEquals(plain, out.toByteArray())
    }

    @Test
    fun unicodePasswordRoundTrips() {
        val unicode = "kata-sandi-🔑-pässwörd".toCharArray()
        val encrypted = BackupCrypto.encrypt(plain, unicode, iterations)
        assertArrayEquals(plain, BackupCrypto.decrypt(encrypted, unicode))
    }

    @Test
    fun defaultIterationsMeetOwaspGuidance() {
        assertEquals(600_000, BackupCrypto.DEFAULT_ITERATIONS)
        assertTrue(BackupCrypto.DEFAULT_ITERATIONS >= 600_000)
    }
}
