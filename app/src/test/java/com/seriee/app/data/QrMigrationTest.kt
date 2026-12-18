package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.ServerSocket
import kotlin.concurrent.thread

class QrMigrationTest {

    private val now = 1_800_000_000_000L

    @Test
    fun pairingRoundTripsThroughQrPayload() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        val decoded = QrMigration.decode(pairing.encode(), now + 1000)
        assertEquals(pairing, decoded)
        assertEquals(32, pairing.token.length)
    }

    @Test
    fun decodeRejectsForeignExpiredAndPublicPayloads() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        assertNull(QrMigration.decode("https://example.com", now))
        assertNull(QrMigration.decode(null, now))
        assertNull(QrMigration.decode("", now))
        // Expired token.
        assertNull(
            QrMigration.decode(
                pairing.encode(), now + QrMigration.PAIRING_TTL_MS + 1
            )
        )
        // Public host must never be dialled from a crafted QR.
        assertNull(
            QrMigration.decode(
                pairing.copy(host = "8.8.8.8").encode(), now
            )
        )
        // Far-future expiry is not a pairing we issued.
        assertNull(
            QrMigration.decode(
                pairing.copy(expiresAtMs = now + 86_400_000).encode(), now
            )
        )
        // Tampered token shape.
        assertNull(
            QrMigration.decode(pairing.copy(token = "zz").encode(), now)
        )
        assertNull(
            QrMigration.decode(pairing.copy(port = 0).encode(), now)
        )
    }

    @Test
    fun privateIpv4Validation() {
        assertTrue(QrMigration.isPrivateIpv4("192.168.43.1"))
        assertTrue(QrMigration.isPrivateIpv4("10.0.0.5"))
        assertTrue(QrMigration.isPrivateIpv4("172.16.0.9"))
        assertTrue(QrMigration.isPrivateIpv4("169.254.1.2"))
        assertFalse(QrMigration.isPrivateIpv4("172.32.0.9"))
        assertFalse(QrMigration.isPrivateIpv4("8.8.8.8"))
        assertFalse(QrMigration.isPrivateIpv4("192.168.1"))
        assertFalse(QrMigration.isPrivateIpv4("192.168.01.1"))
        assertFalse(QrMigration.isPrivateIpv4("example.com"))
    }

    @Test
    fun confirmationCodeIsStableGroupedAndTokenBound() {
        val a = QrMigration.confirmationCodeFor("0123456789abcdef0123456789abcdef")
        val b = QrMigration.confirmationCodeFor("0123456789abcdef0123456789abcdef")
        val other = QrMigration.confirmationCodeFor("fedcba9876543210fedcba9876543210")
        assertEquals(a, b)
        assertNotEquals(a, other)
        assertTrue(a.matches(Regex("\\d{3} \\d{3}")))
    }

    @Test
    fun gateIsSingleUseAndExpires() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        val gate = QrMigration.PairingGate(pairing.token, pairing.expiresAtMs)
        assertFalse(gate.tryConsume("0".repeat(32), now))
        assertTrue(gate.tryConsume(pairing.token, now))
        // Replay of the same token is rejected.
        assertFalse(gate.tryConsume(pairing.token, now))

        val expired = QrMigration.PairingGate(pairing.token, pairing.expiresAtMs)
        assertFalse(
            expired.tryConsume(
                pairing.token, now + QrMigration.PAIRING_TTL_MS
            )
        )
    }

    @Test
    fun gateCapsWrongAttempts() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        val gate = QrMigration.PairingGate(pairing.token, pairing.expiresAtMs)
        repeat(QrMigration.MAX_AUTH_ATTEMPTS) {
            assertFalse(gate.tryConsume("f".repeat(32), now))
        }
        assertTrue(gate.attemptsExhausted())
        // Even the right token is refused after the cap.
        assertFalse(gate.tryConsume(pairing.token, now))
    }

    @Test
    fun passwordRulesMatchEncryptedBackup() {
        assertEquals(
            QrMigration.PasswordCheck.TooShort,
            QrMigration.checkPassword("short", "short")
        )
        assertEquals(
            QrMigration.PasswordCheck.Mismatch,
            QrMigration.checkPassword("longenough", "different1")
        )
        assertEquals(
            QrMigration.PasswordCheck.Ok,
            QrMigration.checkPassword("longenough", "longenough")
        )
    }

    @Test
    fun mergeIsDefaultApplyMode() {
        assertFalse(QrMigration.ApplyMode.Merge.replace)
        assertTrue(QrMigration.ApplyMode.Replace.replace)
    }

    @Test
    fun localAddressPrefersWifiPrivateAddress() {
        val picked = QrMigration.pickLocalAddress(
            listOf(
                QrMigration.AddressCandidate("rmnet0", "10.12.0.2"),
                QrMigration.AddressCandidate("wlan0", "192.168.1.20"),
                QrMigration.AddressCandidate("eth0", "8.8.8.8")
            )
        )
        assertEquals("192.168.1.20", picked)
        assertNull(
            QrMigration.pickLocalAddress(
                listOf(QrMigration.AddressCandidate("eth0", "8.8.8.8"))
            )
        )
    }

    @Test
    fun encryptedPayloadRoundTripsOverLocalSocket() {
        val plain = "library-bytes".toByteArray(Charsets.UTF_8)
        val encrypted = BackupCrypto.encrypt(
            plain, "migration-password".toCharArray(), iterations = 10_000
        )
        val payloadFile = File.createTempFile("seriee-mig-send", ".enc")
        val receivedFile = File.createTempFile("seriee-mig-recv", ".enc")
        try {
            payloadFile.writeBytes(encrypted)
            ServerSocket(0).use { server ->
                val pairing = QrMigration.newPairing(
                    "127.0.0.1", server.localPort, System.currentTimeMillis()
                )
                val gate = QrMigration.PairingGate(
                    pairing.token, pairing.expiresAtMs
                )
                var received = -1L
                var failure: Throwable? = null
                val receiver = thread {
                    try {
                        received = QrMigration.receivePayload(
                            server, gate, receivedFile
                        )
                    } catch (error: Throwable) {
                        failure = error
                    }
                }
                val sent = QrMigration.sendPayload(pairing, payloadFile)
                receiver.join(10_000)
                assertNull(failure?.message, failure)
                assertEquals(encrypted.size.toLong(), sent)
                assertEquals(encrypted.size.toLong(), received)
                assertTrue(gate.isConsumed())
                val decrypted = BackupCrypto.decrypt(
                    receivedFile.readBytes(),
                    "migration-password".toCharArray()
                )
                assertTrue(plain.contentEquals(decrypted))
            }
        } finally {
            payloadFile.delete()
            receivedFile.delete()
        }
    }
}
