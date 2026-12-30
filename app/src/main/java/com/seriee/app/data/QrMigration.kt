package com.seriee.app.data

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Offline phone-to-phone migration pairing + transfer (issue #503,
 * hardened after hunt round 5).
 *
 * The receiver listens on the one local address it advertises and shows
 * a QR code carrying that address/port plus a one-time pairing token.
 * The sender scans it and the phones run a mutual challenge-response:
 * the token itself never crosses the network (only HMAC proofs over
 * fresh nonces from both sides), and the sender refuses to send a byte
 * of payload until the receiver has proved it holds the token from the
 * scanned QR. The sender then displays a 6-digit code derived from the
 * session transcript; the person holding the receiving phone must type
 * that code in before any data moves. That defeats a blind QR photo
 * forward (the stock app on the far side asks a human to type it), but it
 * is not authentication against a malicious receiver app: whichever peer
 * generated the scanned QR knows the token and both nonces and can derive
 * the code itself. The payload
 * (already password-encrypted with [BackupCrypto]) additionally travels
 * inside an AES-256-GCM session keyed from the token, so a passive
 * listener on shared Wi-Fi captures neither the token nor the
 * password-encrypted backup it could otherwise brute-force offline.
 *
 * Security rules enforced here, not in the UI:
 * - QR payloads are strictly parsed; the host must be an RFC1918 IPv4
 *   address, so a crafted QR cannot point the sender at an internet,
 *   carrier (CGNAT), link-local or loopback host. Cellular/VPN
 *   interfaces are never advertised.
 * - The token is 128 random bits and expires after [PAIRING_TTL_MS].
 *   It is consumed only when a complete, tag-verified transfer has
 *   landed — a truncated/failed attempt may retry inside a bounded
 *   window instead of burning the pairing.
 * - Every accepted connection counts: malformed, incomplete or
 *   wrong-proof handshakes burn one of [MAX_AUTH_ATTEMPTS], handshakes
 *   have an absolute deadline (a trickling peer cannot hold the
 *   listener), and the listener itself dies at the pairing deadline
 *   instead of resetting its timeout on every rejected connection.
 * - Post-auth failures (wrong confirmation code, truncated or
 *   unauthentic payload) are capped at [MAX_TRANSFER_ATTEMPTS].
 * - The transferred payload is capped just above the 200 MB restore
 *   limit (encrypted container overhead), checked before a byte of the
 *   body is read, and the GCM tag is verified before success.
 */
internal object QrMigration {

    const val QR_PREFIX = "seriee-migrate:2"
    const val PAIRING_TTL_MS = 5 * 60 * 1000L

    /** Longest a decoded QR may claim to stay valid (clock-skew slack). */
    const val MAX_TTL_MS = 15 * 60 * 1000L

    /** 200 MB restore cap + encrypted-container overhead headroom. */
    const val MAX_PAYLOAD_BYTES = 200L * 1024 * 1024 + 1024 * 1024

    const val MAX_AUTH_ATTEMPTS = 5

    /** Junk (malformed/incomplete) connections tolerated before the
     *  pairing dies (hunt10 M7): they no longer burn the 5 real auth
     *  attempts, so five garbage connections cannot kill pairing. */
    const val MAX_JUNK_CONNECTIONS = 50

    /** Absolute transfer budget: trickling below the per-read
     *  timeout cannot hold a session forever (hunt9 L4). */
    const val TRANSFER_TIMEOUT_MS = 15 * 60 * 1000L
    const val MAX_TRANSFER_ATTEMPTS = 3
    const val MAX_CONFIRM_ATTEMPTS = 3
    const val SOCKET_TIMEOUT_MS = 30_000

    /** Absolute budget for the whole pre-auth handshake, per connection. */
    const val HANDSHAKE_TIMEOUT_MS = 10_000L

    /** How long the receiver operator gets to type the sender's code. */
    const val CONFIRM_TIMEOUT_MS = 120_000L

    /**
     * After a successful authentication the pairing stays retryable for
     * this long, so a dropped transfer does not force a fresh QR.
     */
    const val RETRY_WINDOW_MS = 5 * 60 * 1000L

    const val MIN_PASSWORD_LENGTH = 8

    private const val MAGIC = "SERIEEMIG2"
    private const val MAX_LINE_BYTES = 256
    private const val TOKEN_BYTES = 16
    private const val NONCE_BYTES = 16
    private const val GCM_TAG_BYTES = 16
    private const val GCM_IV_BYTES = 12
    private const val CHUNK_BYTES = 64 * 1024

    data class Pairing(
        val host: String,
        val port: Int,
        val token: String,
        val expiresAtMs: Long
    ) {
        fun encode(): String =
            "$QR_PREFIX;host=$host;port=$port;token=$token;exp=$expiresAtMs"
    }

    /** Fresh pairing for [host]/[port] with a random single-use token. */
    fun newPairing(host: String, port: Int, nowMs: Long): Pairing {
        val bytes = ByteArray(TOKEN_BYTES).also(SecureRandom()::nextBytes)
        return Pairing(host, port, bytes.toHex(), nowMs + PAIRING_TTL_MS)
    }

    /**
     * Strictly parses a scanned QR payload. Anything that is not exactly
     * a live Seriee migration pairing for a private address is null —
     * foreign QR codes keep the scanner armed instead of connecting.
     * Version-1 codes (pre-hardening builds) are rejected on purpose:
     * both phones must run the mutual-auth protocol.
     */
    fun decode(raw: String?, nowMs: Long): Pairing? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text.length > 512) return null
        val parts = text.split(';')
        if (parts.size != 5 || parts[0] != QR_PREFIX) return null
        val fields = HashMap<String, String>()
        for (part in parts.drop(1)) {
            val eq = part.indexOf('=')
            if (eq <= 0) return null
            val key = part.substring(0, eq)
            if (fields.put(key, part.substring(eq + 1)) != null) return null
        }
        if (fields.keys != setOf("host", "port", "token", "exp")) return null
        val host = fields.getValue("host")
        if (!isPrivateIpv4(host)) return null
        val port = fields.getValue("port").toIntOrNull() ?: return null
        // Ephemeral ports only (hunt9 L4): the receiver binds port 0,
        // so a crafted QR pointing at a LAN service's well-known port
        // (router admin, printer) is never a Seriee receiver.
        if (port !in 1024..65535) return null
        val token = fields.getValue("token")
        if (token.length != TOKEN_BYTES * 2 ||
            !token.all { it in '0'..'9' || it in 'a'..'f' }
        ) return null
        val exp = fields.getValue("exp").toLongOrNull() ?: return null
        if (exp <= nowMs || exp > nowMs + MAX_TTL_MS) return null
        return Pairing(host, port, token, exp)
    }

    /**
     * RFC1918 IPv4 only — never a public, carrier-CGNAT (100.64/10),
     * link-local (169.254/16) or loopback host. A same-Wi-Fi/hotspot
     * peer always has an RFC1918 address; the wider ranges only ever
     * named carrier or auto-configured addresses the other phone
     * cannot legitimately be reached at.
     */
    fun isPrivateIpv4(host: String): Boolean {
        val octets = host.split('.')
        if (octets.size != 4) return false
        val nums = octets.map { part ->
            if (part.isEmpty() || part.length > 3 ||
                !part.all { it.isDigit() } ||
                (part.length > 1 && part[0] == '0')
            ) return false
            part.toInt()
        }
        if (nums.any { it > 255 }) return false
        val (a, b) = nums
        // Network/broadcast addresses are never a phone.
        if (nums[3] == 0 || nums[3] == 255) return false
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168)
    }

    /**
     * 6-digit code for one session, bound to the token and both
     * nonces. The sender displays it; the receiver operator types it.
     * It is never sent in the clear — only an HMAC of the typed digits.
     */
    fun confirmationCodeFor(
        token: String,
        receiverNonce: String,
        senderNonce: String
    ): String {
        val digest = hmac(
            token.hexToBytes(),
            "code\n$receiverNonce\n$senderNonce"
        )
        val value = ((digest[0].toInt() and 0xFF) shl 24) or
            ((digest[1].toInt() and 0xFF) shl 16) or
            ((digest[2].toInt() and 0xFF) shl 8) or
            (digest[3].toInt() and 0xFF)
        val code = (value.toLong() and 0xFFFF_FFFFL) % 1_000_000L
        return "%03d %03d".format(code / 1000, code % 1000)
    }

    enum class PasswordCheck { Ok, TooShort, Mismatch }

    fun checkPassword(password: String, confirm: String): PasswordCheck = when {
        password.length < MIN_PASSWORD_LENGTH -> PasswordCheck.TooShort
        password != confirm -> PasswordCheck.Mismatch
        else -> PasswordCheck.Ok
    }

    /**
     * Receiver-side gate for one pairing. Authentication alone does
     * not consume the token: only a completed transfer does
     * ([markConsumed]), so a dropped connection can retry. Abuse is
     * still bounded — every failed handshake counts toward
     * [MAX_AUTH_ATTEMPTS], every post-auth failure toward
     * [MAX_TRANSFER_ATTEMPTS], and the listener deadline only ever
     * extends to [RETRY_WINDOW_MS] past a successful authentication.
     */
    class PairingGate(
        private val expiresAtMs: Long
    ) {
        private var consumed = false
        private var authFailures = 0
        private var junkConnections = 0
        private var transferFailures = 0
        private var deadlineMs = expiresAtMs

        /** Absolute time after which the listener must give up. */
        @Synchronized
        fun deadlineMs(): Long = deadlineMs

        @Synchronized
        fun isConsumed(): Boolean = consumed

        @Synchronized
        fun attemptsExhausted(): Boolean =
            authFailures >= MAX_AUTH_ATTEMPTS ||
                junkConnections >= MAX_JUNK_CONNECTIONS ||
                transferFailures >= MAX_TRANSFER_ATTEMPTS

        /**
         * Records one handshake outcome. A valid proof inside the
         * deadline authenticates (and opens the retry window) without
         * consuming the token; anything else burns an auth attempt.
         */
        @Synchronized
        fun authenticate(proofValid: Boolean, nowMs: Long): Boolean {
            if (consumed || attemptsExhausted() || nowMs >= deadlineMs) {
                return false
            }
            if (!proofValid) {
                authFailures++
                return false
            }
            deadlineMs = maxOf(deadlineMs, nowMs + RETRY_WINDOW_MS)
            return true
        }

        /** A connection that never produced a well-formed proof line:
         *  junk, counted separately from real auth failures. */
        @Synchronized
        fun recordHandshakeFailure() {
            if (!consumed) junkConnections++
        }

        /** Wrong code, truncated/unauthentic payload, dropped peer. */
        @Synchronized
        fun recordTransferFailure() {
            if (!consumed) transferFailures++
        }

        /** The one and only consumption point: transfer verified. */
        @Synchronized
        fun markConsumed() {
            consumed = true
        }
    }

    /** How the receiver applies the payload; Merge is always default. */
    enum class ApplyMode(val replace: Boolean) {
        Merge(replace = false),
        Replace(replace = true)
    }

    // ------------------------------------------------------------ address

    data class AddressCandidate(
        val interfaceName: String,
        val address: String
    )

    private fun isCellularOrVpnInterface(name: String): Boolean {
        val lower = name.lowercase()
        return lower.startsWith("rmnet") || lower.startsWith("ccmni") ||
            lower.startsWith("tun") || lower.startsWith("ppp") ||
            lower.contains("cellular") || lower.contains("radio")
    }

    /** Picks the address most likely reachable from the other phone. */
    fun pickLocalAddress(candidates: List<AddressCandidate>): String? {
        val usable = candidates.filter {
            isPrivateIpv4(it.address) && !isCellularOrVpnInterface(it.interfaceName)
        }
        if (usable.isEmpty()) return null
        fun score(candidate: AddressCandidate): Int {
            val name = candidate.interfaceName.lowercase()
            var value = when {
                name.startsWith("wlan") || name.contains("wifi") -> 40
                name.startsWith("ap") || name.contains("hotspot") -> 35
                name.startsWith("eth") -> 20
                else -> 0
            }
            value += when {
                candidate.address.startsWith("192.168.") -> 10
                candidate.address.startsWith("10.") -> 8
                candidate.address.startsWith("172.") -> 6
                else -> 0
            }
            return value
        }
        return usable.maxByOrNull(::score)?.address
    }

    /** This phone's private IPv4 on Wi-Fi/hotspot, or null when offline. */
    fun localAddress(): String? {
        val candidates = mutableListOf<AddressCandidate>()
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }
            .getOrNull() ?: return null
        for (iface in interfaces) {
            val usable = runCatching {
                iface.isUp && !iface.isLoopback && !iface.isVirtual
            }.getOrDefault(false)
            if (!usable) continue
            for (address in iface.inetAddresses) {
                if (address is Inet4Address && !address.isLoopbackAddress) {
                    address.hostAddress?.let {
                        candidates += AddressCandidate(iface.name.orEmpty(), it)
                    }
                }
            }
        }
        return pickLocalAddress(candidates)
    }

    // ------------------------------------------------------------ transfer

    /**
     * [authenticated] tells the sender UI whether the receiver proved
     * itself before the failure, i.e. whether a same-code retry inside
     * the retry window is possible after the QR expiry.
     */
    class MigrationException(
        message: String,
        val authenticated: Boolean = false
    ) : IOException(message)

    class MigrationExpiredException : IOException("pairing expired")

    /**
     * Receiver side: accepts authenticated senders until one transfer
     * completes and verifies, the pairing deadline passes, or the
     * attempt caps are hit. Blocks; call on IO. Closing [server] and
     * the socket handed to [onAcceptedSocket] from another thread
     * cancels promptly, including mid-transfer. [confirmCode] blocks
     * for the operator to type the sender's code (attempt is 1-based);
     * return null to abort that attempt. Returns payload byte count.
     */
    fun receivePayload(
        server: ServerSocket,
        pairing: Pairing,
        gate: PairingGate,
        destination: File,
        nowMs: () -> Long = System::currentTimeMillis,
        onAcceptedSocket: (Socket) -> Unit = {},
        confirmCode: (attempt: Int) -> String? = { null },
        onConfirmed: () -> Unit = {},
        onWaitingForRetry: () -> Unit = {},
        onProgress: (received: Long, total: Long) -> Unit = { _, _ -> }
    ): Long {
        while (true) {
            val remaining = gate.deadlineMs() - nowMs()
            if (remaining <= 0) throw MigrationExpiredException()
            if (gate.attemptsExhausted()) {
                throw MigrationException("pairing attempts exhausted")
            }
            server.soTimeout = remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val socket = try {
                server.accept()
            } catch (error: SocketTimeoutException) {
                throw MigrationExpiredException()
            }
            onAcceptedSocket(socket)
            try {
                return receiveOne(
                    socket, pairing, gate, destination, nowMs,
                    confirmCode, onConfirmed, onProgress
                )
            } catch (error: MigrationExpiredException) {
                throw error
            } catch (error: Throwable) {
                // Cancel closes the server (and the accepted socket):
                // never loop back into accept() for a dead generation.
                if (server.isClosed) throw error
                destination.delete()
                if (gate.attemptsExhausted()) {
                    throw MigrationException("pairing attempts exhausted")
                }
                if (nowMs() >= gate.deadlineMs()) {
                    throw MigrationExpiredException()
                }
                // Token is not burned by a failed attempt: keep
                // listening so the real sender can retry in-window.
                onWaitingForRetry()
            } finally {
                runCatching { socket.close() }
            }
        }
    }

    private fun receiveOne(
        socket: Socket,
        pairing: Pairing,
        gate: PairingGate,
        destination: File,
        nowMs: () -> Long,
        confirmCode: (attempt: Int) -> String?,
        onConfirmed: () -> Unit,
        onProgress: (received: Long, total: Long) -> Unit
    ): Long {
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        val tokenBytes = pairing.token.hexToBytes()
        var authenticated = false
        try {
            // tokenBytes wiped in the finally below.
            val handshakeDeadline = nowMs() + HANDSHAKE_TIMEOUT_MS
            val receiverNonce = randomHex(NONCE_BYTES)
            socket.soTimeout = HANDSHAKE_TIMEOUT_MS.toInt()
            writeLine(output, "$MAGIC $receiverNonce")
            val authLine = readLineBefore(input, socket, handshakeDeadline, nowMs)
            val parts = authLine?.split(' ').orEmpty()
            val senderNonce = parts.getOrNull(1)
            val proof = parts.getOrNull(2)
            val wellFormed = parts.size == 3 && parts[0] == "AUTH" &&
                senderNonce != null && senderNonce.isHex(NONCE_BYTES * 2) &&
                proof != null && proof.isHex(64)
            if (!wellFormed) {
                gate.recordHandshakeFailure()
                runCatching { writeLine(output, "ERR") }
                throw MigrationException("malformed handshake")
            }
            val expectedProof = senderProof(
                pairing.token, receiverNonce, senderNonce
            )
            val proofValid = MessageDigest.isEqual(
                expectedProof.toByteArray(Charsets.UTF_8),
                proof.toByteArray(Charsets.UTF_8)
            )
            if (!gate.authenticate(proofValid, nowMs())) {
                runCatching { writeLine(output, "ERR") }
                if (nowMs() >= gate.deadlineMs() && !gate.attemptsExhausted()) {
                    throw MigrationExpiredException()
                }
                throw MigrationException("pairing rejected")
            }
            authenticated = true
            writeLine(
                output,
                "AUTHOK ${receiverProof(pairing.token, receiverNonce, senderNonce)}"
            )

            // The operator types the code shown on the sending phone.
            // Only an HMAC of the digits crosses the wire, and the
            // sender allows a few tries before dropping the attempt.
            var confirmed = false
            for (attempt in 1..MAX_CONFIRM_ATTEMPTS) {
                val entered = confirmCode(attempt)
                    ?: throw MigrationException(
                        "confirmation aborted", authenticated = true
                    )
                val digits = entered.filter { it.isDigit() }
                writeLine(
                    output,
                    "CONFIRM ${confirmProof(pairing.token, digits, receiverNonce, senderNonce)}"
                )
                socket.soTimeout = HANDSHAKE_TIMEOUT_MS.toInt()
                when (readLine(input)) {
                    "GO" -> {
                        confirmed = true
                        break
                    }
                    "BADCODE" -> Unit // re-prompt while attempts remain
                    else -> throw MigrationException(
                        "sender dropped during confirmation",
                        authenticated = true
                    )
                }
            }
            if (!confirmed) {
                throw MigrationException(
                    "confirmation code did not match", authenticated = true
                )
            }
            onConfirmed()

            socket.soTimeout = SOCKET_TIMEOUT_MS
            val dataLine = readLine(input)
                ?: throw MigrationException(
                    "sender dropped before data", authenticated = true
                )
            val dataParts = dataLine.split(' ')
            val cipherTotal = dataParts.getOrNull(1)?.toLongOrNull()
            val ivHex = dataParts.getOrNull(2)
            if (dataParts.size != 3 || dataParts[0] != "DATA" ||
                cipherTotal == null || ivHex == null ||
                !ivHex.isHex(GCM_IV_BYTES * 2) ||
                cipherTotal <= GCM_TAG_BYTES ||
                cipherTotal > MAX_PAYLOAD_BYTES + GCM_TAG_BYTES
            ) {
                throw MigrationException(
                    "payload size out of range", authenticated = true
                )
            }
            val plainTotal = cipherTotal - GCM_TAG_BYTES
            // Free-space check before writing up to ~201 MB (L4).
            val usable = destination.parentFile?.usableSpace ?: Long.MAX_VALUE
            if (usable < plainTotal + 32L * 1024 * 1024) {
                throw MigrationException(
                    "not enough free space", authenticated = true
                )
            }
            val transferDeadline = nowMs() + TRANSFER_TIMEOUT_MS
            val cipher = sessionCipher(
                Cipher.DECRYPT_MODE, tokenBytes, receiverNonce, senderNonce,
                ivHex.hexToBytes()
            )
            var cipherReceived = 0L
            var plainWritten = 0L
            destination.outputStream().buffered().use { fileOut ->
                val buffer = ByteArray(CHUNK_BYTES)
                while (cipherReceived < cipherTotal) {
                    val remainingMs = transferDeadline - nowMs()
                    if (remainingMs <= 0) {
                        throw MigrationException(
                            "transfer deadline exceeded", authenticated = true
                        )
                    }
                    socket.soTimeout = minOf(
                        SOCKET_TIMEOUT_MS.toLong(), remainingMs
                    ).toInt().coerceAtLeast(1)
                    val read = input.read(
                        buffer, 0,
                        minOf(buffer.size.toLong(), cipherTotal - cipherReceived)
                            .toInt()
                    )
                    if (read < 0) {
                        throw MigrationException(
                            "transfer truncated", authenticated = true
                        )
                    }
                    cipherReceived += read
                    val plain = cipher.update(buffer, 0, read)
                    if (plain != null && plain.isNotEmpty()) {
                        fileOut.write(plain)
                        plainWritten += plain.size
                        onProgress(plainWritten, plainTotal)
                    }
                }
                // Verifies the GCM tag; a tampered or truncated stream
                // throws here and the partial file is deleted below.
                val tail = cipher.doFinal()
                if (tail.isNotEmpty()) {
                    fileOut.write(tail)
                    plainWritten += tail.size
                }
            }
            if (plainWritten != plainTotal) {
                throw MigrationException(
                    "payload length mismatch", authenticated = true
                )
            }
            onProgress(plainWritten, plainTotal)
            gate.markConsumed()
            runCatching { writeLine(output, "DONE") }
            return plainWritten
        } catch (error: Throwable) {
            if (authenticated) {
                gate.recordTransferFailure()
                destination.delete()
                runCatching { writeLine(output, "ERRDATA") }
            } else if (error !is MigrationException &&
                error !is MigrationExpiredException
            ) {
                // Incomplete/trickling handshake (timeout, EOF, reset):
                // it still burns an attempt, so junk connections
                // cannot hold or probe the listener forever.
                gate.recordHandshakeFailure()
                runCatching { writeLine(output, "ERR") }
            }
            throw error
        } finally {
            tokenBytes.fill(0)
        }
    }

    /**
     * Sender side: proves possession of the pairing token, verifies
     * the receiver's proof before sending anything, shows the session
     * code via [onConfirmationCode] for the receiver operator to type,
     * then streams [payload] (already password-encrypted) inside the
     * token-keyed session cipher. Blocks; call on IO. Closing the
     * socket handed to [onSocket] cancels. [allowExpiredRetry] is for
     * a same-code retry after an authenticated attempt already opened
     * the receiver's retry window.
     */
    fun sendPayload(
        pairing: Pairing,
        payload: File,
        nowMs: () -> Long = System::currentTimeMillis,
        allowExpiredRetry: Boolean = false,
        onSocket: (Socket) -> Unit = {},
        onConfirmationCode: (String) -> Unit = {},
        onConfirmationRejected: () -> Unit = {},
        onProgress: (sent: Long, total: Long) -> Unit = { _, _ -> }
    ): Long {
        val total = payload.length()
        if (total <= 0 || total > MAX_PAYLOAD_BYTES) {
            throw MigrationException("payload size out of range")
        }
        if (!allowExpiredRetry && nowMs() >= pairing.expiresAtMs) {
            throw MigrationExpiredException()
        }
        val socket = Socket()
        onSocket(socket)
        socket.use { client ->
            client.connect(
                InetSocketAddress(pairing.host, pairing.port),
                HANDSHAKE_TIMEOUT_MS.toInt()
            )
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            val handshakeDeadline = nowMs() + HANDSHAKE_TIMEOUT_MS
            val hello = readLineBefore(input, client, handshakeDeadline, nowMs)
            val helloParts = hello?.split(' ').orEmpty()
            val receiverNonce = helloParts.getOrNull(1)
            if (helloParts.size != 2 || helloParts[0] != MAGIC ||
                receiverNonce == null || !receiverNonce.isHex(NONCE_BYTES * 2)
            ) {
                throw MigrationException("not a Seriee migration receiver")
            }
            val senderNonce = randomHex(NONCE_BYTES)
            writeLine(
                output,
                "AUTH $senderNonce " +
                    senderProof(pairing.token, receiverNonce, senderNonce)
            )
            val authOk = readLineBefore(input, client, handshakeDeadline, nowMs)
            val authOkParts = authOk?.split(' ').orEmpty()
            val expectedReceiverProof = receiverProof(
                pairing.token, receiverNonce, senderNonce
            )
            val receiverProved = authOkParts.size == 2 &&
                authOkParts[0] == "AUTHOK" &&
                MessageDigest.isEqual(
                    expectedReceiverProof.toByteArray(Charsets.UTF_8),
                    authOkParts[1].toByteArray(Charsets.UTF_8)
                )
            if (!receiverProved) {
                // A fake receiver that does not hold the scanned token
                // gets nothing: no code, no payload.
                throw MigrationException("receiver did not prove pairing")
            }
            val code = confirmationCodeFor(
                pairing.token, receiverNonce, senderNonce
            )
            onConfirmationCode(code)
            val expectedConfirm = confirmProof(
                pairing.token, code.filter { it.isDigit() },
                receiverNonce, senderNonce
            )
            var confirmed = false
            for (attempt in 1..MAX_CONFIRM_ATTEMPTS) {
                client.soTimeout = CONFIRM_TIMEOUT_MS.toInt()
                val line = readLine(input)
                    ?: throw MigrationException(
                        "receiver dropped during confirmation",
                        authenticated = true
                    )
                val lineParts = line.split(' ')
                val matches = lineParts.size == 2 &&
                    lineParts[0] == "CONFIRM" &&
                    MessageDigest.isEqual(
                        expectedConfirm.toByteArray(Charsets.UTF_8),
                        lineParts[1].toByteArray(Charsets.UTF_8)
                    )
                if (matches) {
                    writeLine(output, "GO")
                    confirmed = true
                    break
                }
                writeLine(output, "BADCODE")
                onConfirmationRejected()
            }
            if (!confirmed) {
                throw MigrationException(
                    "confirmation code did not match", authenticated = true
                )
            }
            val iv = ByteArray(GCM_IV_BYTES).also(SecureRandom()::nextBytes)
            val tokenBytes = pairing.token.hexToBytes()
            val cipher = try {
                sessionCipher(
                    Cipher.ENCRYPT_MODE, tokenBytes,
                    receiverNonce, senderNonce, iv
                )
            } finally {
                tokenBytes.fill(0)
            }
            client.soTimeout = SOCKET_TIMEOUT_MS
            writeLine(output, "DATA ${total + GCM_TAG_BYTES} ${iv.toHex()}")
            var sent = 0L
            payload.inputStream().buffered().use { fileIn ->
                val buffer = ByteArray(CHUNK_BYTES)
                while (true) {
                    val read = fileIn.read(buffer)
                    if (read < 0) break
                    val encrypted = cipher.update(buffer, 0, read)
                    if (encrypted != null && encrypted.isNotEmpty()) {
                        output.write(encrypted)
                    }
                    sent += read
                    onProgress(sent, total)
                }
            }
            if (sent != total || payload.length() != total) {
                throw MigrationException(
                    "payload changed during send", authenticated = true
                )
            }
            output.write(cipher.doFinal())
            output.flush()
            client.soTimeout = CONFIRM_TIMEOUT_MS.toInt()
            if (readLine(input) != "DONE") {
                throw MigrationException(
                    "receiver did not confirm", authenticated = true
                )
            }
            return sent
        }
    }

    // ------------------------------------------------------------ crypto

    internal fun senderProof(
        token: String,
        receiverNonce: String,
        senderNonce: String
    ): String = hmac(
        token.hexToBytes(), "sender\n$receiverNonce\n$senderNonce"
    ).toHex()

    internal fun receiverProof(
        token: String,
        receiverNonce: String,
        senderNonce: String
    ): String = hmac(
        token.hexToBytes(), "receiver\n$receiverNonce\n$senderNonce"
    ).toHex()

    internal fun confirmProof(
        token: String,
        digits: String,
        receiverNonce: String,
        senderNonce: String
    ): String = hmac(
        token.hexToBytes(), "confirm\n$digits\n$receiverNonce\n$senderNonce"
    ).toHex()

    private fun hmac(key: ByteArray, message: String): ByteArray =
        hmac(key, message.toByteArray(Charsets.UTF_8))

    private fun hmac(key: ByteArray, message: ByteArray): ByteArray {
        try {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            return mac.doFinal(message)
        } finally {
            key.fill(0) // derived/token bytes never linger (hunt10 L3)
        }
    }

    /** HKDF-SHA256 session key: token is the IKM, nonces bind the session. */
    private fun sessionCipher(
        mode: Int,
        tokenBytes: ByteArray,
        receiverNonce: String,
        senderNonce: String,
        iv: ByteArray
    ): Cipher {
        val prk = hmac(receiverNonce.hexToBytes(), tokenBytes)
        val info = "seriee-migrate-session\n$senderNonce"
            .toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info)
        mac.update(1.toByte())
        val key = mac.doFinal().copyOf(32)
        prk.fill(0)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        try {
            cipher.init(
                mode,
                SecretKeySpec(key, "AES"),
                GCMParameterSpec(GCM_TAG_BYTES * 8, iv)
            )
        } finally {
            key.fill(0)
        }
        cipher.updateAAD(
            "$MAGIC\n$receiverNonce\n$senderNonce".toByteArray(Charsets.UTF_8)
        )
        return cipher
    }

    private fun randomHex(bytes: Int): String =
        ByteArray(bytes).also(SecureRandom()::nextBytes).toHex()

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray {
        require(length % 2 == 0) { "odd hex length" }
        return ByteArray(length / 2) { index ->
            substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }

    private fun String.isHex(expectedLength: Int): Boolean =
        length == expectedLength &&
            all { it in '0'..'9' || it in 'a'..'f' }

    // ------------------------------------------------------------ framing

    private fun writeLine(output: OutputStream, line: String) {
        output.write(line.toByteArray(Charsets.UTF_8))
        output.write('\n'.code)
        output.flush()
    }

    /**
     * One capped line inside an absolute deadline: the per-read socket
     * timeout shrinks to whatever is left, so a peer trickling a byte
     * at a time cannot stretch the handshake past [deadlineMs].
     */
    private fun readLineBefore(
        input: InputStream,
        socket: Socket,
        deadlineMs: Long,
        nowMs: () -> Long
    ): String? {
        val bytes = mutableListOf<Byte>()
        while (true) {
            val remaining = deadlineMs - nowMs()
            if (remaining <= 0) throw SocketTimeoutException("handshake deadline")
            socket.soTimeout = remaining.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            val next = input.read()
            if (next < 0) return null
            if (next == '\n'.code) {
                return bytes.toByteArray().toString(Charsets.UTF_8).trim()
            }
            bytes.add(next.toByte())
            if (bytes.size > MAX_LINE_BYTES) return null
        }
    }

    /** One capped ASCII line, or null on EOF/oversize. */
    private fun readLine(input: InputStream): String? {
        val bytes = mutableListOf<Byte>()
        while (true) {
            val next = input.read()
            if (next < 0) return null
            if (next == '\n'.code) {
                return bytes.toByteArray().toString(Charsets.UTF_8).trim()
            }
            bytes.add(next.toByte())
            if (bytes.size > MAX_LINE_BYTES) return null
        }
    }
}
