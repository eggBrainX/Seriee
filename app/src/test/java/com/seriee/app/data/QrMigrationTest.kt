package com.seriee.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class QrMigrationTest {

    private val now = 1_800_000_000_000L

    @Test
    fun pairingRoundTripsThroughQrPayload() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        val decoded = QrMigration.decode(pairing.encode(), now + 1000)
        assertEquals(pairing, decoded)
        assertEquals(32, pairing.token.length)
        assertTrue(pairing.encode().startsWith("seriee-migrate:2;"))
    }

    @Test
    fun decodeRejectsForeignExpiredPublicAndV1Payloads() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        assertNull(QrMigration.decode("https://example.com", now))
        assertNull(QrMigration.decode(null, now))
        assertNull(QrMigration.decode("", now))
        // Version-1 codes came from builds without mutual auth.
        assertNull(
            QrMigration.decode(
                pairing.encode().replace("seriee-migrate:2", "seriee-migrate:1"),
                now
            )
        )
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
        // Well-known LAN service ports are never a Seriee receiver.
        assertNull(
            QrMigration.decode(pairing.copy(port = 80).encode(), now)
        )
        assertNull(
            QrMigration.decode(pairing.copy(port = 443).encode(), now)
        )
    }

    @Test
    fun privateIpv4ValidationIsRfc1918Only() {
        assertTrue(QrMigration.isPrivateIpv4("192.168.43.1"))
        assertTrue(QrMigration.isPrivateIpv4("10.0.0.5"))
        assertTrue(QrMigration.isPrivateIpv4("172.16.0.9"))
        assertTrue(QrMigration.isPrivateIpv4("172.31.255.254"))
        // Network/broadcast addresses are never a phone (hunt9 L4).
        assertFalse(QrMigration.isPrivateIpv4("192.168.1.0"))
        assertFalse(QrMigration.isPrivateIpv4("192.168.1.255"))
        assertFalse(QrMigration.isPrivateIpv4("172.15.0.1"))
        assertFalse(QrMigration.isPrivateIpv4("172.32.0.9"))
        assertFalse(QrMigration.isPrivateIpv4("8.8.8.8"))
        assertFalse(QrMigration.isPrivateIpv4("192.168.1"))
        assertFalse(QrMigration.isPrivateIpv4("192.168.01.1"))
        assertFalse(QrMigration.isPrivateIpv4("example.com"))
        // Carrier CGNAT and link-local are not same-Wi-Fi peers.
        assertFalse(QrMigration.isPrivateIpv4("100.64.0.1"))
        assertFalse(QrMigration.isPrivateIpv4("100.127.0.1"))
        assertFalse(QrMigration.isPrivateIpv4("169.254.1.2"))
    }

    @Test
    fun loopbackAndReservedHostsAreRejected() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        for (host in listOf("127.0.0.1", "0.0.0.0", "224.0.0.1", "255.255.255.255")) {
            assertNull(host, QrMigration.decode(pairing.copy(host = host).encode(), now))
            assertFalse(host, QrMigration.isPrivateIpv4(host))
        }
    }

    @Test
    fun confirmationCodeIsSessionBound() {
        val token = "0123456789abcdef0123456789abcdef"
        val a = QrMigration.confirmationCodeFor(token, "aa".repeat(16), "bb".repeat(16))
        val b = QrMigration.confirmationCodeFor(token, "aa".repeat(16), "bb".repeat(16))
        val otherSession =
            QrMigration.confirmationCodeFor(token, "cc".repeat(16), "bb".repeat(16))
        val otherToken = QrMigration.confirmationCodeFor(
            "fedcba9876543210fedcba9876543210", "aa".repeat(16), "bb".repeat(16)
        )
        assertEquals(a, b)
        assertNotEquals(a, otherSession)
        assertNotEquals(a, otherToken)
        assertTrue(a.matches(Regex("\\d{3} \\d{3}")))
    }

    @Test
    fun gateConsumesOnlyOnCompletedTransfer() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        val gate = QrMigration.PairingGate(pairing.expiresAtMs)
        // A wrong proof burns an attempt but not the pairing.
        assertFalse(gate.authenticate(proofValid = false, now))
        // Authentication alone does not consume: retry stays possible.
        assertTrue(gate.authenticate(proofValid = true, now))
        assertFalse(gate.isConsumed())
        assertTrue(gate.authenticate(proofValid = true, now + 1000))
        gate.markConsumed()
        assertTrue(gate.isConsumed())
        assertFalse(gate.authenticate(proofValid = true, now + 2000))
    }

    @Test
    fun gateExpiresAndCapsAttempts() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        val expired = QrMigration.PairingGate(pairing.expiresAtMs)
        assertFalse(
            expired.authenticate(
                proofValid = true, now + QrMigration.PAIRING_TTL_MS
            )
        )

        val gate = QrMigration.PairingGate(pairing.expiresAtMs)
        repeat(QrMigration.MAX_AUTH_ATTEMPTS) {
            assertFalse(gate.authenticate(proofValid = false, now))
        }
        assertTrue(gate.attemptsExhausted())
        // Even a valid proof is refused after the cap.
        assertFalse(gate.authenticate(proofValid = true, now))

        // Junk connections no longer burn the real auth attempts
        // (hunt10 M7): five garbage connections cannot kill pairing,
        // but the separate junk cap still bounds abuse.
        val junk = QrMigration.PairingGate(pairing.expiresAtMs)
        repeat(QrMigration.MAX_AUTH_ATTEMPTS) { junk.recordHandshakeFailure() }
        assertFalse(junk.attemptsExhausted())
        assertTrue(junk.authenticate(proofValid = true, now))
        repeat(QrMigration.MAX_JUNK_CONNECTIONS) { junk.recordHandshakeFailure() }
        assertTrue(junk.attemptsExhausted())
    }

    @Test
    fun gateRetryWindowExtendsOnlyAfterAuthentication() {
        val pairing = QrMigration.newPairing("192.168.1.20", 45678, now)
        val gate = QrMigration.PairingGate(pairing.expiresAtMs)
        assertEquals(pairing.expiresAtMs, gate.deadlineMs())
        gate.recordHandshakeFailure()
        assertEquals(pairing.expiresAtMs, gate.deadlineMs())
        val authAt = pairing.expiresAtMs - 1000
        assertTrue(gate.authenticate(proofValid = true, authAt))
        assertEquals(authAt + QrMigration.RETRY_WINDOW_MS, gate.deadlineMs())
        // Post-auth failures are capped too.
        repeat(QrMigration.MAX_TRANSFER_ATTEMPTS) { gate.recordTransferFailure() }
        assertTrue(gate.attemptsExhausted())
        assertFalse(gate.authenticate(proofValid = true, authAt + 1000))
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
    fun localAddressPrefersWifiAndNeverPicksCellular() {
        val picked = QrMigration.pickLocalAddress(
            listOf(
                QrMigration.AddressCandidate("rmnet0", "10.12.0.2"),
                QrMigration.AddressCandidate("wlan0", "192.168.1.20"),
                QrMigration.AddressCandidate("eth0", "8.8.8.8")
            )
        )
        assertEquals("192.168.1.20", picked)
        // A cellular-only phone has no migration address at all,
        // instead of advertising an unreachable carrier address.
        assertNull(
            QrMigration.pickLocalAddress(
                listOf(
                    QrMigration.AddressCandidate("rmnet0", "10.12.0.2"),
                    QrMigration.AddressCandidate("ccmni1", "192.168.9.2"),
                    QrMigration.AddressCandidate("tun0", "10.8.0.2")
                )
            )
        )
        assertNull(
            QrMigration.pickLocalAddress(
                listOf(QrMigration.AddressCandidate("eth0", "8.8.8.8"))
            )
        )
    }

    // ---------------------------------------------------------- transport

    /** Receiver thread whose confirm callback reads the sender's code. */
    private class ReceiverRun(
        val server: ServerSocket,
        val pairing: QrMigration.Pairing,
        val gate: QrMigration.PairingGate,
        val destination: File,
        confirm: (attempt: Int) -> String?
    ) {
        @Volatile var received = -1L
        @Volatile var failure: Throwable? = null
        @Volatile var accepted: Socket? = null
        val thread = thread {
            try {
                received = QrMigration.receivePayload(
                    server, pairing, gate, destination,
                    onAcceptedSocket = { accepted = it },
                    confirmCode = confirm
                )
            } catch (error: Throwable) {
                failure = error
            }
        }
    }

    private fun loopbackPairing(server: ServerSocket): QrMigration.Pairing =
        QrMigration.newPairing(
            "127.0.0.1", server.localPort, System.currentTimeMillis()
        )

    /** Code channel mirroring the two operators: sender shows, receiver types. */
    private class CodeChannel {
        private val latch = CountDownLatch(1)
        private val code = AtomicReference<String?>()
        fun show(value: String) {
            code.set(value)
            latch.countDown()
        }
        fun typed(): String? {
            latch.await(10, TimeUnit.SECONDS)
            return code.get()
        }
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
                val pairing = loopbackPairing(server)
                val gate = QrMigration.PairingGate(pairing.expiresAtMs)
                val channel = CodeChannel()
                val receiver = ReceiverRun(server, pairing, gate, receivedFile) {
                    channel.typed()
                }
                val sent = QrMigration.sendPayload(
                    pairing, payloadFile,
                    onConfirmationCode = channel::show
                )
                receiver.thread.join(10_000)
                assertNull(receiver.failure?.message, receiver.failure)
                assertEquals(encrypted.size.toLong(), sent)
                assertEquals(encrypted.size.toLong(), receiver.received)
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

    @Test
    fun wrongConfirmationCodeDoesNotBurnPairingAndRetrySucceeds() {
        val payloadFile = File.createTempFile("seriee-mig-send", ".enc")
        val receivedFile = File.createTempFile("seriee-mig-recv", ".enc")
        try {
            payloadFile.writeBytes(ByteArray(4096) { it.toByte() })
            ServerSocket(0).use { server ->
                val pairing = loopbackPairing(server)
                val gate = QrMigration.PairingGate(pairing.expiresAtMs)
                val channel = CodeChannel()
                var confirmCalls = 0
                val receiver = ReceiverRun(server, pairing, gate, receivedFile) {
                    confirmCalls++
                    if (confirmCalls <= QrMigration.MAX_CONFIRM_ATTEMPTS) {
                        // Deliberately wrong for the whole first attempt.
                        val actual = channel.typed()?.filter { it.isDigit() }
                        if (actual == "000000") "111111" else "000000"
                    } else {
                        channel.typed()
                    }
                }
                try {
                    QrMigration.sendPayload(
                        pairing, payloadFile,
                        onConfirmationCode = channel::show
                    )
                    fail("wrong code must not transfer")
                } catch (error: QrMigration.MigrationException) {
                    assertTrue(error.authenticated)
                }
                assertFalse("token must survive a failed attempt", gate.isConsumed())
                // Same pairing, second try: succeeds.
                val sent = QrMigration.sendPayload(
                    pairing, payloadFile,
                    onConfirmationCode = channel::show
                )
                receiver.thread.join(10_000)
                assertNull(receiver.failure?.message, receiver.failure)
                assertEquals(4096L, sent)
                assertEquals(4096L, receiver.received)
                assertTrue(gate.isConsumed())
            }
        } finally {
            payloadFile.delete()
            receivedFile.delete()
        }
    }

    @Test
    fun junkConnectionsDoNotHoldListenerAndRealSenderStillWorks() {
        val payloadFile = File.createTempFile("seriee-mig-send", ".enc")
        val receivedFile = File.createTempFile("seriee-mig-recv", ".enc")
        try {
            payloadFile.writeBytes("payload".toByteArray())
            ServerSocket(0).use { server ->
                val pairing = loopbackPairing(server)
                val gate = QrMigration.PairingGate(pairing.expiresAtMs)
                val channel = CodeChannel()
                val receiver = ReceiverRun(server, pairing, gate, receivedFile) {
                    channel.typed()
                }
                // Incomplete handshake, then a garbage line: both count
                // as attempts, neither holds the listener.
                Socket("127.0.0.1", server.localPort).use { junk ->
                    junk.getOutputStream().write("SE".toByteArray())
                    junk.getOutputStream().flush()
                }
                Socket("127.0.0.1", server.localPort).use { junk ->
                    val reader = BufferedReader(
                        InputStreamReader(junk.getInputStream())
                    )
                    reader.readLine() // hello
                    junk.getOutputStream().write("HELLO\n".toByteArray())
                    junk.getOutputStream().flush()
                    reader.readLine() // ERR
                }
                val sent = QrMigration.sendPayload(
                    pairing, payloadFile,
                    onConfirmationCode = channel::show
                )
                receiver.thread.join(10_000)
                assertNull(receiver.failure?.message, receiver.failure)
                assertEquals(7L, sent)
                assertTrue(gate.isConsumed())
            }
        } finally {
            payloadFile.delete()
            receivedFile.delete()
        }
    }

    @Test
    fun listenerExpiresAtDeadlineInsteadOfLivingForever() {
        val destination = File.createTempFile("seriee-mig-exp", ".enc")
        try {
            ServerSocket(0).use { server ->
                val pairing = QrMigration.newPairing(
                    "127.0.0.1", server.localPort,
                    System.currentTimeMillis() - QrMigration.PAIRING_TTL_MS + 300
                )
                val gate = QrMigration.PairingGate(pairing.expiresAtMs)
                val started = System.currentTimeMillis()
                try {
                    QrMigration.receivePayload(
                        server, pairing, gate, destination
                    )
                    fail("expired pairing must stop listening")
                } catch (error: QrMigration.MigrationExpiredException) {
                    // expected
                }
                assertTrue(
                    "must expire promptly",
                    System.currentTimeMillis() - started < 5_000
                )
            }
        } finally {
            destination.delete()
        }
    }

    @Test
    fun closingAcceptedSocketCancelsMidTransfer() {
        val destination = File.createTempFile("seriee-mig-cancel", ".enc")
        try {
            ServerSocket(0).use { server ->
                val pairing = loopbackPairing(server)
                val gate = QrMigration.PairingGate(pairing.expiresAtMs)
                val channel = CodeChannel()
                val receiver = ReceiverRun(server, pairing, gate, destination) {
                    channel.typed()
                }
                // Raw sender: authenticates, confirms, starts a large
                // DATA body, then stalls mid-transfer.
                val senderNonce = "ab".repeat(16)
                Socket("127.0.0.1", server.localPort).use { client ->
                    val reader = BufferedReader(
                        InputStreamReader(client.getInputStream())
                    )
                    val out = client.getOutputStream()
                    val hello = reader.readLine().split(' ')
                    val receiverNonce = hello[1]
                    out.write(
                        ("AUTH $senderNonce " + QrMigration.senderProof(
                            pairing.token, receiverNonce, senderNonce
                        ) + "\n").toByteArray()
                    )
                    out.flush()
                    assertTrue(reader.readLine().startsWith("AUTHOK "))
                    val code = QrMigration.confirmationCodeFor(
                        pairing.token, receiverNonce, senderNonce
                    )
                    channel.show(code)
                    // Receiver sends the confirm proof; sender answers GO.
                    assertEquals(
                        "CONFIRM " + QrMigration.confirmProof(
                            pairing.token,
                            code.filter { it.isDigit() },
                            receiverNonce, senderNonce
                        ),
                        reader.readLine()
                    )
                    out.write("GO\n".toByteArray())
                    out.flush()
                    out.write(
                        "DATA 1000000 ${"00".repeat(12)}\n".toByteArray()
                    )
                    out.write(ByteArray(1024))
                    out.flush()
                    // Cancel exactly like the UI: close listener + peer.
                    Thread.sleep(200)
                    server.close()
                    receiver.accepted?.close()
                    receiver.thread.join(5_000)
                    assertFalse(
                        "receiver must stop after cancel",
                        receiver.thread.isAlive
                    )
                    assertTrue(receiver.failure != null)
                    assertFalse(gate.isConsumed())
                }
            }
        } finally {
            destination.delete()
        }
    }

    @Test
    fun senderRefusesFakeReceiverAndSendsNoPayload() {
        val payloadFile = File.createTempFile("seriee-mig-send", ".enc")
        try {
            payloadFile.writeBytes("secret-payload".toByteArray())
            ServerSocket(0).use { server ->
                val pairing = loopbackPairing(server)
                val captured = AtomicReference<String>("")
                val fake = thread {
                    server.accept().use { client ->
                        val reader = BufferedReader(
                            InputStreamReader(client.getInputStream())
                        )
                        val out = client.getOutputStream()
                        // Fake receiver: does not know the token, guesses
                        // its proof.
                        out.write("SERIEEMIG2 ${"cd".repeat(16)}\n".toByteArray())
                        out.flush()
                        captured.set(reader.readLine().orEmpty())
                        out.write("AUTHOK ${"00".repeat(32)}\n".toByteArray())
                        out.flush()
                        // Anything else the sender sends would land here.
                        client.soTimeout = 2_000
                        val extra = runCatching { reader.readLine() }
                            .getOrNull().orEmpty()
                        captured.set(captured.get() + "|" + extra)
                    }
                }
                try {
                    QrMigration.sendPayload(pairing, payloadFile)
                    fail("fake receiver must be refused")
                } catch (error: QrMigration.MigrationException) {
                    assertFalse(error.authenticated)
                }
                fake.join(5_000)
                val wire = captured.get()
                assertTrue(wire.startsWith("AUTH "))
                // Token never crosses the wire, and no DATA follows.
                assertFalse(wire.contains(pairing.token))
                assertFalse(wire.contains("DATA"))
                assertFalse(wire.contains("secret-payload"))
            }
        } finally {
            payloadFile.delete()
        }
    }

    @Test
    fun oversizedDeclaredPayloadIsRejectedAndPairingSurvives() {
        val destination = File.createTempFile("seriee-mig-oversize", ".enc")
        try {
            ServerSocket(0).use { server ->
                val pairing = loopbackPairing(server)
                val gate = QrMigration.PairingGate(pairing.expiresAtMs)
                val channel = CodeChannel()
                val receiver = ReceiverRun(server, pairing, gate, destination) {
                    channel.typed()
                }
                val senderNonce = "ab".repeat(16)
                Socket("127.0.0.1", server.localPort).use { client ->
                    val reader = BufferedReader(
                        InputStreamReader(client.getInputStream())
                    )
                    val out = client.getOutputStream()
                    val receiverNonce = reader.readLine().split(' ')[1]
                    out.write(
                        ("AUTH $senderNonce " + QrMigration.senderProof(
                            pairing.token, receiverNonce, senderNonce
                        ) + "\n").toByteArray()
                    )
                    out.flush()
                    assertTrue(reader.readLine().startsWith("AUTHOK "))
                    val code = QrMigration.confirmationCodeFor(
                        pairing.token, receiverNonce, senderNonce
                    )
                    channel.show(code)
                    // Receiver sends the confirm proof; sender answers GO.
                    assertEquals(
                        "CONFIRM " + QrMigration.confirmProof(
                            pairing.token,
                            code.filter { it.isDigit() },
                            receiverNonce, senderNonce
                        ),
                        reader.readLine()
                    )
                    out.write("GO\n".toByteArray())
                    out.flush()
                    out.write(
                        ("DATA ${QrMigration.MAX_PAYLOAD_BYTES + 100} " +
                            "${"00".repeat(12)}\n").toByteArray()
                    )
                    out.flush()
                    assertEquals("ERRDATA", reader.readLine())
                }
                assertFalse(gate.isConsumed())
                // Listener is still alive for a retry; cancel it like UI.
                server.close()
                receiver.accepted?.close()
                receiver.thread.join(5_000)
                assertFalse(receiver.thread.isAlive)
            }
        } finally {
            destination.delete()
        }
    }

    @Test
    fun expiredPairingIsRefusedBeforeConnecting() {
        val payloadFile = File.createTempFile("seriee-mig-send", ".enc")
        try {
            payloadFile.writeBytes("payload".toByteArray())
            val pairing = QrMigration.newPairing(
                "192.168.1.20", 45678,
                System.currentTimeMillis() - QrMigration.PAIRING_TTL_MS - 1
            )
            try {
                QrMigration.sendPayload(pairing, payloadFile)
                fail("expired pairing must not connect")
            } catch (error: QrMigration.MigrationExpiredException) {
                // expected
            }
        } finally {
            payloadFile.delete()
        }
    }
}
