package com.seriee.app.data

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Offline phone-to-phone migration pairing + transfer (issue #503).
 *
 * The receiver listens on the local network and shows a QR code carrying
 * its local address/port plus a one-time pairing token. The sender scans
 * it, both phones display the same 6-digit confirmation code derived
 * from the token, and the sender streams the existing password-encrypted
 * full backup ([BackupCrypto]) over a plain local socket. The payload is
 * already AES-256-GCM encrypted with the migration password before it
 * touches the socket, so the transport itself needs no account, server
 * or internet — same Wi-Fi or a phone hotspot is enough.
 *
 * Security rules enforced here, not in the UI:
 * - QR payloads are strictly parsed; the host must be a private /
 *   link-local IPv4 address, so a crafted QR cannot point the sender at
 *   an internet host.
 * - The token is 128 random bits, expires after [PAIRING_TTL_MS], and
 *   is single-use: the first valid authentication burns it.
 * - Wrong-token attempts are capped, then the listener gives up.
 * - The transferred payload is capped just above the 200 MB restore
 *   limit (encrypted container overhead), checked before a byte of the
 *   body is read.
 */
internal object QrMigration {

    const val QR_PREFIX = "seriee-migrate:1"
    const val PAIRING_TTL_MS = 5 * 60 * 1000L

    /** Longest a decoded QR may claim to stay valid (clock-skew slack). */
    const val MAX_TTL_MS = 15 * 60 * 1000L

    /** 200 MB restore cap + encrypted-container overhead headroom. */
    const val MAX_PAYLOAD_BYTES = 200L * 1024 * 1024 + 1024 * 1024

    const val MAX_AUTH_ATTEMPTS = 5
    const val SOCKET_TIMEOUT_MS = 30_000
    const val MIN_PASSWORD_LENGTH = 8

    private const val MAGIC_LINE = "SERIEEMIG1"
    private const val MAX_LINE_BYTES = 256
    private const val TOKEN_BYTES = 16
    private const val CHUNK_BYTES = 64 * 1024

    data class Pairing(
        val host: String,
        val port: Int,
        val token: String,
        val expiresAtMs: Long
    ) {
        fun encode(): String =
            "$QR_PREFIX;host=$host;port=$port;token=$token;exp=$expiresAtMs"

        /** 6-digit code both phones show so the user can compare. */
        fun confirmationCode(): String = confirmationCodeFor(token)
    }

    /** Fresh pairing for [host]/[port] with a random single-use token. */
    fun newPairing(host: String, port: Int, nowMs: Long): Pairing {
        val bytes = ByteArray(TOKEN_BYTES).also(SecureRandom()::nextBytes)
        val token = bytes.joinToString("") { "%02x".format(it) }
        return Pairing(host, port, token, nowMs + PAIRING_TTL_MS)
    }

    /**
     * Strictly parses a scanned QR payload. Anything that is not exactly
     * a live Seriee migration pairing for a private address is null —
     * foreign QR codes keep the scanner armed instead of connecting.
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
        if (port !in 1..65535) return null
        val token = fields.getValue("token")
        if (token.length != TOKEN_BYTES * 2 ||
            !token.all { it in '0'..'9' || it in 'a'..'f' }
        ) return null
        val exp = fields.getValue("exp").toLongOrNull() ?: return null
        if (exp <= nowMs || exp > nowMs + MAX_TTL_MS) return null
        return Pairing(host, port, token, exp)
    }

    /** Private / link-local / CGNAT IPv4 only — never a public host. */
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
        return a == 10 ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168) ||
            (a == 169 && b == 254) ||
            (a == 100 && b in 64..127)
    }

    fun confirmationCodeFor(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("seriee-migrate:$token".toByteArray(Charsets.UTF_8))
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
     * Single-use gate for the receiver's token. The first valid
     * authentication consumes it; expiry and the attempt cap are
     * enforced here so a leaked QR photo is useless minutes later.
     */
    class PairingGate(
        private val token: String,
        private val expiresAtMs: Long
    ) {
        private var consumed = false
        private var attempts = 0

        @Synchronized
        fun tryConsume(candidate: String, nowMs: Long): Boolean {
            if (consumed || nowMs >= expiresAtMs) return false
            if (attempts >= MAX_AUTH_ATTEMPTS) return false
            attempts++
            val ok = MessageDigest.isEqual(
                token.toByteArray(Charsets.UTF_8),
                candidate.toByteArray(Charsets.UTF_8)
            )
            if (ok) consumed = true
            return ok
        }

        @Synchronized
        fun isConsumed(): Boolean = consumed

        @Synchronized
        fun attemptsExhausted(): Boolean = attempts >= MAX_AUTH_ATTEMPTS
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

    /** Picks the address most likely reachable from the other phone. */
    fun pickLocalAddress(candidates: List<AddressCandidate>): String? {
        val usable = candidates.filter { isPrivateIpv4(it.address) }
        if (usable.isEmpty()) return null
        fun score(candidate: AddressCandidate): Int {
            val name = candidate.interfaceName.lowercase()
            var value = when {
                name.startsWith("wlan") || name.contains("wifi") -> 40
                name.startsWith("ap") || name.contains("hotspot") -> 35
                name.startsWith("eth") -> 20
                name.startsWith("rmnet") || name.startsWith("ccmni") -> -20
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

    class MigrationException(message: String) : IOException(message)

    /**
     * Receiver side: accepts one authenticated sender and streams the
     * encrypted payload into [destination]. Blocks; call on IO. Closing
     * [server] from another thread cancels. Returns payload byte count.
     */
    fun receivePayload(
        server: ServerSocket,
        gate: PairingGate,
        destination: File,
        nowMs: () -> Long = System::currentTimeMillis,
        onProgress: (received: Long, total: Long) -> Unit = { _, _ -> }
    ): Long {
        while (true) {
            val socket = server.accept()
            socket.use { client ->
                client.soTimeout = SOCKET_TIMEOUT_MS
                val input = BufferedInputStream(client.getInputStream())
                val output = BufferedOutputStream(client.getOutputStream())
                val magic = readLine(input)
                val token = readLine(input)
                if (magic != MAGIC_LINE || token == null ||
                    !gate.tryConsume(token, nowMs())
                ) {
                    runCatching { writeLine(output, "ERR") }
                    if (gate.attemptsExhausted()) {
                        throw MigrationException("pairing attempts exhausted")
                    }
                    return@use // keep listening for the real sender
                }
                writeLine(output, "OK")
                val data = DataInputStream(input)
                val total = data.readLong()
                if (total <= 0 || total > MAX_PAYLOAD_BYTES) {
                    throw MigrationException("payload size out of range")
                }
                var received = 0L
                try {
                    destination.outputStream().buffered().use { fileOut ->
                        val buffer = ByteArray(CHUNK_BYTES)
                        while (received < total) {
                            val read = data.read(
                                buffer, 0,
                                minOf(buffer.size.toLong(), total - received).toInt()
                            )
                            if (read < 0) throw MigrationException("transfer truncated")
                            fileOut.write(buffer, 0, read)
                            received += read
                            onProgress(received, total)
                        }
                    }
                } catch (error: Throwable) {
                    // A partial encrypted file is useless and must not linger.
                    destination.delete()
                    throw error
                }
                runCatching { writeLine(output, "DONE") }
                return received
            }
        }
    }

    /**
     * Sender side: authenticates with the pairing token and streams
     * [payload] (already password-encrypted) to the receiver. Blocks;
     * call on IO. Closing the returned-via-[onSocket] socket cancels.
     */
    fun sendPayload(
        pairing: Pairing,
        payload: File,
        onSocket: (Socket) -> Unit = {},
        onProgress: (sent: Long, total: Long) -> Unit = { _, _ -> }
    ): Long {
        val total = payload.length()
        if (total <= 0 || total > MAX_PAYLOAD_BYTES) {
            throw MigrationException("payload size out of range")
        }
        val socket = Socket()
        onSocket(socket)
        socket.use { client ->
            client.connect(
                InetSocketAddress(pairing.host, pairing.port),
                SOCKET_TIMEOUT_MS
            )
            client.soTimeout = SOCKET_TIMEOUT_MS
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            writeLine(output, MAGIC_LINE)
            writeLine(output, pairing.token)
            if (readLine(input) != "OK") {
                throw MigrationException("pairing rejected")
            }
            val data = DataOutputStream(output)
            data.writeLong(total)
            var sent = 0L
            payload.inputStream().buffered().use { fileIn ->
                val buffer = ByteArray(CHUNK_BYTES)
                while (true) {
                    val read = fileIn.read(buffer)
                    if (read < 0) break
                    data.write(buffer, 0, read)
                    sent += read
                    onProgress(sent, total)
                }
            }
            data.flush()
            if (readLine(input) != "DONE") {
                throw MigrationException("receiver did not confirm")
            }
            return sent
        }
    }

    private fun writeLine(output: OutputStream, line: String) {
        output.write(line.toByteArray(Charsets.UTF_8))
        output.write('\n'.code)
        output.flush()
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
