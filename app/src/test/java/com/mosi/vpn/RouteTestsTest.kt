package com.mosi.vpn

import com.mosi.vpn.core.Routes
import com.mosi.vpn.tunnel.RouteTests
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class RouteTestsTest {

    /**
     * Fake SOCKS5 + HTTP speed-test server on loopback. Records the
     * requested host and uploaded byte count so the tests can prove
     * the client really transferred the volume through the proxy.
     */
    private class FakeSocksServer(private val chunked: Boolean = false) {
        val server = ServerSocket(0, 50, InetAddress.getByName("::1"))
        val port: Int get() = server.localPort
        @Volatile var requestedHost: String? = null
        @Volatile var uploadedBytes: Long = 0
        @Volatile var downloadedBytes: Long = 0

        init {
            thread(isDaemon = true) {
                while (!server.isClosed) {
                    try {
                        handle(server.accept())
                    } catch (_: Exception) {
                        break
                    }
                }
            }
        }

        fun close() = server.close()

        private fun handle(socket: Socket) {
            thread(isDaemon = true) {
                try {
                    handleInner(socket)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        private fun handleInner(socket: Socket) {
            run {
                socket.use {
                    val input = BufferedInputStream(it.getInputStream())
                    val out = it.getOutputStream()
                    // SOCKS greeting
                    val greeting = ByteArray(3); readFully(input, greeting)
                    out.write(byteArrayOf(5, 0)); out.flush()
                    // SOCKS request, domain form
                    val head = ByteArray(4); readFully(input, head)
                    check(head[3].toInt() == 3) { "expected domain form" }
                    val len = input.read()
                    val host = ByteArray(len); readFully(input, host)
                    requestedHost = String(host, Charsets.US_ASCII)
                    readFully(input, ByteArray(2)) // port
                    out.write(byteArrayOf(5, 0, 0, 1, 127, 0, 0, 1, 0, 80))
                    out.flush()

                    val headers = readHeaderBlock(input)
                    val requestLine = headers.lineSequence().first()
                    when {
                        requestLine.startsWith("GET /__down") -> {
                            val bytes = Regex("bytes=(\\d+)")
                                .find(requestLine)!!.groupValues[1].toLong()
                            downloadedBytes = bytes
                            val payload = ByteArray(64 * 1024) { 7 }
                            if (chunked) {
                                out.write(
                                    ("HTTP/1.1 200 OK\r\n" +
                                        "Transfer-Encoding: chunked\r\n" +
                                        "Connection: close\r\n\r\n")
                                        .toByteArray(Charsets.US_ASCII)
                                )
                                var left = bytes
                                while (left > 0) {
                                    val n = minOf(payload.size.toLong(), left).toInt()
                                    out.write(
                                        (n.toString(16) + "\r\n")
                                            .toByteArray(Charsets.US_ASCII)
                                    )
                                    out.write(payload, 0, n)
                                    out.write("\r\n".toByteArray(Charsets.US_ASCII))
                                    left -= n
                                }
                                out.write("0\r\n\r\n".toByteArray(Charsets.US_ASCII))
                            } else {
                                out.write(
                                    ("HTTP/1.1 200 OK\r\n" +
                                        "Content-Length: $bytes\r\n" +
                                        "Connection: close\r\n\r\n")
                                        .toByteArray(Charsets.US_ASCII)
                                )
                                var left = bytes
                                while (left > 0) {
                                    val n = minOf(payload.size.toLong(), left).toInt()
                                    out.write(payload, 0, n)
                                    left -= n
                                }
                            }
                            out.flush()
                        }
                        requestLine.startsWith("POST /__up") -> {
                            val length = Regex("(?i)content-length:\\s*(\\d+)")
                                .find(headers)!!.groupValues[1].toLong()
                            var left = length
                            val buffer = ByteArray(64 * 1024)
                            while (left > 0) {
                                val n = input.read(
                                    buffer, 0,
                                    minOf(buffer.size.toLong(), left).toInt()
                                )
                                if (n < 0) break
                                left -= n
                                uploadedBytes += n
                            }
                            out.write(
                                ("HTTP/1.1 200 OK\r\nContent-Length: 0\r\n" +
                                    "Connection: close\r\n\r\n")
                                    .toByteArray(Charsets.US_ASCII)
                            )
                            out.flush()
                        }
                    }
                }
            }
        }

        private fun readHeaderBlock(input: InputStream): String {
            val sb = StringBuilder()
            while (!sb.endsWith("\r\n\r\n")) {
                val b = input.read()
                if (b < 0) break
                sb.append(b.toChar())
            }
            return sb.toString()
        }

        private fun readFully(input: InputStream, buffer: ByteArray) {
            var offset = 0
            while (offset < buffer.size) {
                val n = input.read(buffer, offset, buffer.size - offset)
                check(n >= 0) { "eof" }
                offset += n
            }
        }
    }

    @Test
    fun `download transfers the chosen volume through socks`() {
        val fake = FakeSocksServer()
        try {
            var lastProgress = 0L
            val result = RouteTests.download("::1", fake.port, 2) { done, _ ->
                lastProgress = done
            }
            val speed = result as? RouteTests.Result.Speed ?: throw AssertionError("expected Speed, got $result")
            assertEquals(2L * 1024 * 1024, speed.bytes)
            assertEquals(2L * 1024 * 1024, fake.downloadedBytes)
            assertEquals(2L * 1024 * 1024, lastProgress)
            assertEquals("speed.cloudflare.com", fake.requestedHost)
            assertTrue(speed.mbps > 0)
        } finally {
            fake.close()
        }
    }

    @Test
    fun `chunked download is counted correctly`() {
        val fake = FakeSocksServer(chunked = true)
        try {
            val result = RouteTests.download("::1", fake.port, 2)
            val speed = result as? RouteTests.Result.Speed ?: throw AssertionError("expected Speed, got $result")
            assertEquals(2L * 1024 * 1024, speed.bytes)
        } finally {
            fake.close()
        }
    }

    @Test
    fun `upload sends the chosen volume through socks`() {
        val fake = FakeSocksServer()
        try {
            val result = RouteTests.upload("::1", fake.port, 5)
            val speed = result as? RouteTests.Result.Speed ?: throw AssertionError("expected Speed, got $result")
            assertEquals(5L * 1024 * 1024, speed.bytes)
            assertEquals(5L * 1024 * 1024, fake.uploadedBytes)
            assertTrue(speed.mbps > 0)
        } finally {
            fake.close()
        }
    }

    @Test
    fun `tcp test is not applicable to udp carriers`() {
        val udp = Routes.Route("quicv2", "203.0.113.7:443", Routes.Source.LINK)
        assertTrue(RouteTests.tcp(udp) is RouteTests.Result.NotApplicable)
    }

    @Test
    fun `tcp test times a real connect`() {
        ServerSocket(0, 50, InetAddress.getByName("::1")).use { server ->
            thread(isDaemon = true) {
                while (!server.isClosed) {
                    try {
                        server.accept().close()
                    } catch (_: Exception) {
                        break
                    }
                }
            }
            val route = Routes.Route(
                "wss", "[::1]:${server.localPort}", Routes.Source.PRIMARY
            )
            val result = RouteTests.tcp(route)
            assertTrue(result is RouteTests.Result.Ms)
        }
    }

    @Test
    fun `volume floor is 2 MB and choices are sanitised`() {
        assertEquals(2, RouteTests.sanitizeVolumeMb(1))
        assertEquals(2, RouteTests.sanitizeVolumeMb(3))
        assertEquals(2, RouteTests.sanitizeVolumeMb(2))
        assertEquals(25, RouteTests.sanitizeVolumeMb(25))
    }

    @Test
    fun `speed and median maths`() {
        // 2 MiB in 1 s = 16.777216 Mbps
        assertEquals(16.777216, RouteTests.mbps(2L * 1024 * 1024, 1000), 0.0001)
        assertEquals(0.0, RouteTests.mbps(100, 0), 0.0)
        assertEquals(20, RouteTests.medianMs(listOf(30, 10, 20)))
        assertEquals(null, RouteTests.medianMs(emptyList()))
        assertEquals("12.4 Mbps", RouteTests.formatMbps(12.36))
        assertEquals("123 Mbps", RouteTests.formatMbps(123.4))
    }

    @Test
    fun `header parsing`() {
        val headers = RouteTests.parseHeaders(
            "HTTP/1.1 200 OK\r\nContent-Length: 2097152\r\n" +
                "Transfer-Encoding: chunked\r\n\r\n"
        )
        assertEquals(200, headers.status)
        assertEquals(2097152L, headers.contentLength)
        assertTrue(headers.chunked)
    }
}
