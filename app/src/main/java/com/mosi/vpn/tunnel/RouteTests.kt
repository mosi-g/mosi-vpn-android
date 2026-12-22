package com.mosi.vpn.tunnel

import com.mosi.vpn.core.Routes
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import kotlin.math.roundToInt
import com.mosi.vpn.core.L

/**
 * The four per-route tests shown on the «راه‌ها» page:
 *
 * 1. [Kind.TCP] — direct TCP connect time to the route's address:port
 *    (no tunnel). UDP carriers have no TCP listener to time, so they
 *    report «ندارد» instead of a made-up number.
 * 2. [Kind.LATENCY] — real round-trip *through the tunnel*: SOCKS5 to
 *    the local entry, then an HTTP HEAD whose first response byte has
 *    travelled entry -> exit -> target and back (see [PingProbe]).
 *    Median of up to three samples.
 * 3. [Kind.DOWNLOAD] / 4. [Kind.UPLOAD] — transfer the chosen volume
 *    (minimum 2 MB) through the tunnel SOCKS proxy against Cloudflare's
 *    public speed-test endpoint and report the achieved Mbps.
 *
 * Honesty notes: download timing starts at the first body byte and
 * upload timing ends when the server's response arrives, so both are
 * effective throughput to that one test server, not a guarantee about
 * every destination. The hostname is resolved at the exit (SOCKS5
 * domain form), so no local DNS is involved.
 *
 * Pure java.net, no Android types: unit-tested on the JVM against a
 * fake SOCKS+HTTP server. All functions block; call off the UI thread.
 */
object RouteTests {

    enum class Kind {
        TCP, LATENCY, DOWNLOAD, UPLOAD;

        val label: String
            get() = when (this) {
                TCP -> L.kindTcp
                LATENCY -> L.kindLatency
                DOWNLOAD -> L.kindDownload
                UPLOAD -> L.kindUpload
            }
    }

    sealed class Result {
        data class Ms(val ms: Int, val approximate: Boolean = false) : Result()
        data class Speed(
            val mbps: Double,
            val bytes: Long,
            val elapsedMs: Long
        ) : Result()
        data class NotApplicable(val message: String) : Result()
        data class Failed(val message: String) : Result()
    }

    /** Selectable download/upload volumes; 2 MB is the floor. */
    val VOLUMES_MB = listOf(2, 5, 10, 25)
    const val DEFAULT_VOLUME_MB = 2

    fun sanitizeVolumeMb(value: Int): Int =
        if (value in VOLUMES_MB) value else DEFAULT_VOLUME_MB

    private const val TEST_HOST = "speed.cloudflare.com"
    private const val TEST_PORT = 80
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val OVERALL_TIMEOUT_MS = 120_000L
    private const val BUFFER = 64 * 1024

    // ------------------------------------------------------------ tests

    fun tcp(route: Routes.Route): Result {
        if (route.isUdp) {
            return Result.NotApplicable(L.udpNoTcp)
        }
        return when (val r = RoutePing.measureTcpRoute(route)) {
            is RoutePing.Result.Ms -> Result.Ms(r.ms, r.approximate)
            is RoutePing.Result.NoReply -> Result.Failed(L.noReply)
            is RoutePing.Result.Failed -> Result.Failed(r.message)
        }
    }

    /** Real latency through the tunnel SOCKS proxy at [socksPort]. */
    fun latency(socksPort: Int): Result {
        val samples = mutableListOf<Int>()
        repeat(3) { i ->
            if (i > 0) {
                try {
                    Thread.sleep(150)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return@repeat
                }
            }
            PingProbe.measure(socksPort) { false }?.let { samples.add(it) }
        }
        val median = medianMs(samples)
            ?: return Result.Failed(L.noTunnelReply)
        return Result.Ms(median)
    }

    fun download(
        socksPort: Int,
        volumeMb: Int,
        onProgress: (doneBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result = download("127.0.0.1", socksPort, volumeMb, onProgress)

    /** [socksHost] seam for JVM tests; on the phone it is 127.0.0.1. */
    fun download(
        socksHost: String,
        socksPort: Int,
        volumeMb: Int,
        onProgress: (doneBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result {
        val total = sanitizeVolumeMb(volumeMb).toLong() * 1024 * 1024
        return try {
            socksConnect(socksHost, socksPort, TEST_HOST, TEST_PORT).use { socket ->
                val out = socket.getOutputStream()
                val input = BufferedInputStream(socket.getInputStream(), BUFFER)
                val request = "GET /__down?bytes=$total HTTP/1.1\r\n" +
                    "Host: $TEST_HOST\r\n" +
                    "User-Agent: MosiVPN-Test\r\n" +
                    "Accept-Encoding: identity\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(request.toByteArray(Charsets.US_ASCII))
                out.flush()

                val headers = readHeaders(input)
                if (headers.status != 200) {
                    return Result.Failed(L.testServerStatus(headers.status))
                }
                val deadline = System.currentTimeMillis() + OVERALL_TIMEOUT_MS
                var received = 0L
                var startedNanos = 0L
                val buffer = ByteArray(BUFFER)

                fun consume(count: Int) {
                    if (startedNanos == 0L) startedNanos = System.nanoTime()
                    received += count
                    onProgress(received, total)
                    if (System.currentTimeMillis() > deadline) {
                        throw IOException("timeout")
                    }
                }

                if (headers.chunked) {
                    while (true) {
                        val sizeLine = readLine(input) ?: break
                        val size = sizeLine.trim().substringBefore(';')
                            .toIntOrNull(16) ?: break
                        if (size == 0) break
                        var left = size
                        while (left > 0) {
                            val n = input.read(buffer, 0, minOf(buffer.size, left))
                            if (n < 0) throw EOFException()
                            left -= n
                            consume(n)
                        }
                        readLine(input) // trailing CRLF after the chunk
                    }
                } else {
                    val expected = headers.contentLength ?: total
                    while (received < expected) {
                        val want = minOf(buffer.size.toLong(), expected - received)
                        val n = input.read(buffer, 0, want.toInt())
                        if (n < 0) break
                        consume(n)
                    }
                }
                if (received < total * 99 / 100) {
                    return Result.Failed(L.downloadIncomplete)
                }
                val elapsedMs = if (startedNanos == 0L) 1L else
                    ((System.nanoTime() - startedNanos) / 1_000_000L)
                        .coerceAtLeast(1L)
                Result.Speed(mbps(received, elapsedMs), received, elapsedMs)
            }
        } catch (_: Exception) {
            Result.Failed(L.downloadFailed)
        }
    }

    fun upload(
        socksPort: Int,
        volumeMb: Int,
        onProgress: (doneBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result = upload("127.0.0.1", socksPort, volumeMb, onProgress)

    /** [socksHost] seam for JVM tests; on the phone it is 127.0.0.1. */
    fun upload(
        socksHost: String,
        socksPort: Int,
        volumeMb: Int,
        onProgress: (doneBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result {
        val total = sanitizeVolumeMb(volumeMb).toLong() * 1024 * 1024
        return try {
            socksConnect(socksHost, socksPort, TEST_HOST, TEST_PORT).use { socket ->
                try {
                    socket.sendBufferSize = BUFFER
                } catch (_: Exception) {
                }
                val out = socket.getOutputStream()
                val input = BufferedInputStream(socket.getInputStream(), BUFFER)
                val head = "POST /__up HTTP/1.1\r\n" +
                    "Host: $TEST_HOST\r\n" +
                    "User-Agent: MosiVPN-Test\r\n" +
                    "Content-Type: application/octet-stream\r\n" +
                    "Content-Length: $total\r\n" +
                    "Connection: close\r\n\r\n"
                out.write(head.toByteArray(Charsets.US_ASCII))

                // Deterministic pseudo-random payload (not zeros, so no
                // layer can "compress" the test away).
                val payload = ByteArray(BUFFER)
                var seed = 0x2545F491
                for (i in payload.indices) {
                    seed = seed * 1103515245 + 12345
                    payload[i] = (seed ushr 16).toByte()
                }

                val startedNanos = System.nanoTime()
                val deadline = System.currentTimeMillis() + OVERALL_TIMEOUT_MS
                var sent = 0L
                while (sent < total) {
                    val n = minOf(BUFFER.toLong(), total - sent).toInt()
                    out.write(payload, 0, n)
                    sent += n
                    onProgress(sent, total)
                    if (System.currentTimeMillis() > deadline) {
                        return Result.Failed(L.uploadTooLong)
                    }
                }
                out.flush()
                try {
                    socket.shutdownOutput()
                } catch (_: Exception) {
                }
                // Timing ends when the server answers, i.e. the bytes
                // really arrived — not when they left our socket buffer.
                val headers = readHeaders(input)
                if (headers.status !in 200..299) {
                    return Result.Failed(L.testServerStatus(headers.status))
                }
                val elapsedMs = ((System.nanoTime() - startedNanos) / 1_000_000L)
                    .coerceAtLeast(1L)
                Result.Speed(mbps(total, elapsedMs), total, elapsedMs)
            }
        } catch (_: Exception) {
            Result.Failed(L.uploadFailed)
        }
    }

    /**
     * True when a SOCKS CONNECT through the tunnel to the test server
     * succeeds — i.e. a lane is authenticated and the exit can dial
     * out. Used to wait for a freshly started test engine.
     */
    fun canReachTestServer(socksPort: Int): Boolean = try {
        socksConnect(socksPort, TEST_HOST, TEST_PORT).use { true }
    } catch (_: Exception) {
        false
    }

    // ------------------------------------------------------------ helpers

    fun mbps(bytes: Long, elapsedMs: Long): Double =
        if (elapsedMs <= 0) 0.0 else bytes * 8.0 / (elapsedMs / 1000.0) / 1_000_000.0

    fun medianMs(samples: List<Int>): Int? {
        if (samples.isEmpty()) return null
        val sorted = samples.sorted()
        return sorted[sorted.size / 2]
    }

    /** "12.4 Mbps" / "123 Mbps", Latin digits like the ms chips. */
    fun formatMbps(mbps: Double): String =
        if (mbps >= 100) "${mbps.roundToInt()} Mbps"
        else String.format(Locale.US, "%.1f Mbps", mbps)

    class Headers(
        val status: Int,
        val contentLength: Long?,
        val chunked: Boolean
    )

    fun parseHeaders(block: String): Headers {
        val lines = block.split("\r\n", "\n")
        val status = lines.firstOrNull()
            ?.split(' ')?.getOrNull(1)?.toIntOrNull() ?: -1
        var contentLength: Long? = null
        var chunked = false
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val name = line.substring(0, colon).trim().lowercase()
            val value = line.substring(colon + 1).trim()
            when (name) {
                "content-length" -> contentLength = value.toLongOrNull()
                "transfer-encoding" ->
                    if (value.lowercase().contains("chunked")) chunked = true
            }
        }
        return Headers(status, contentLength, chunked)
    }

    private fun readHeaders(input: InputStream): Headers {
        val sb = StringBuilder()
        var matched = 0 // progress through "\r\n\r\n"
        val terminator = "\r\n\r\n"
        while (sb.length < 16 * 1024) {
            val b = input.read()
            if (b < 0) break
            val c = b.toChar()
            sb.append(c)
            matched = if (c == terminator[matched]) matched + 1 else
                if (c == '\r') 1 else 0
            if (matched == terminator.length) break
        }
        if (sb.isEmpty()) throw EOFException()
        return parseHeaders(sb.toString())
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (sb.length < 1024) {
            val b = input.read()
            if (b < 0) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
        }
        return sb.toString()
    }

    /**
     * SOCKS5 CONNECT to [host] in domain form (resolved at the exit).
     * Returns the connected socket, positioned at the HTTP stream.
     */
    fun socksConnect(socksPort: Int, host: String, port: Int): Socket =
        socksConnect("127.0.0.1", socksPort, host, port)

    fun socksConnect(socksHost: String, socksPort: Int, host: String, port: Int): Socket {
        val socket = Socket()
        try {
            socket.soTimeout = READ_TIMEOUT_MS
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(socksHost, socksPort), CONNECT_TIMEOUT_MS)
            val out: OutputStream = socket.getOutputStream()
            val input: InputStream = socket.getInputStream()

            out.write(byteArrayOf(5, 1, 0)); out.flush()
            val greeting = ByteArray(2); readFully(input, greeting)
            if ((greeting[0].toInt() and 0xff) != 5 || greeting[1].toInt() != 0) {
                throw IOException("socks greeting refused")
            }

            val hostBytes = host.toByteArray(Charsets.US_ASCII)
            val request = ByteArray(4 + 1 + hostBytes.size + 2)
            request[0] = 5; request[1] = 1; request[2] = 0; request[3] = 3
            request[4] = hostBytes.size.toByte()
            hostBytes.copyInto(request, 5)
            request[5 + hostBytes.size] = (port shr 8).toByte()
            request[6 + hostBytes.size] = port.toByte()
            out.write(request); out.flush()

            val head = ByteArray(4); readFully(input, head)
            if ((head[0].toInt() and 0xff) != 5 || head[1].toInt() != 0) {
                throw IOException("socks connect refused")
            }
            val addressLength = when (head[3].toInt() and 0xff) {
                1 -> 4
                4 -> 16
                3 -> input.read().also { if (it < 0) throw EOFException() }
                else -> throw IOException("socks reply address type")
            }
            readFully(input, ByteArray(addressLength + 2))
            return socket
        } catch (e: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            throw e
        }
    }

    private fun readFully(input: InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val count = input.read(buffer, offset, buffer.size - offset)
            if (count < 0) throw EOFException()
            offset += count
        }
    }
}
