package com.mosi.vpn.tunnel

import java.io.EOFException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Live latency through the tunnel: SOCKS5 CONNECT plus an HTTP HEAD
 * request; the first response byte has travelled entry -> exit ->
 * target and back. (The CONNECT reply itself is local and ~0 ms.)
 */
object PingProbe {

    private val TARGETS = listOf(
        Triple(byteArrayOf(1, 1, 1, 1), 80, "one.one.one.one"),
        Triple(byteArrayOf(8, 8, 8, 8), 80, "dns.google")
    )

    fun measure(socksPort: Int, cancelled: () -> Boolean): Int? {
        for ((ip, port, host) in TARGETS) {
            if (cancelled()) return null
            measureOne(socksPort, ip, port, host)?.let { return it }
        }
        return null
    }

    private fun measureOne(socksPort: Int, ip: ByteArray, port: Int, host: String): Int? {
        return try {
            Socket().use { socket ->
                socket.soTimeout = 3000
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress("127.0.0.1", socksPort), 1500)
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                out.write(byteArrayOf(5, 1, 0)); out.flush()
                val greeting = ByteArray(2); readFully(input, greeting)
                if ((greeting[0].toInt() and 0xff) != 5 || greeting[1].toInt() != 0) return null

                val request = ByteArray(4 + ip.size + 2)
                request[0] = 5; request[1] = 1; request[2] = 0; request[3] = 1
                ip.copyInto(request, 4)
                request[4 + ip.size] = (port shr 8).toByte()
                request[5 + ip.size] = port.toByte()
                out.write(request); out.flush()

                val head = ByteArray(4); readFully(input, head)
                if ((head[0].toInt() and 0xff) != 5 || head[1].toInt() != 0) return null
                val addressLength = when (head[3].toInt() and 0xff) {
                    1 -> 4
                    4 -> 16
                    3 -> input.read().also { if (it < 0) return null }
                    else -> return null
                }
                readFully(input, ByteArray(addressLength + 2))

                val http = ("HEAD / HTTP/1.1\r\nHost: $host\r\n" +
                    "User-Agent: MosiPing\r\nConnection: close\r\n\r\n")
                    .toByteArray(Charsets.US_ASCII)
                val started = System.nanoTime()
                out.write(http); out.flush()
                if (input.read() < 0) return null
                ((System.nanoTime() - started) / 1_000_000L).toInt()
            }
        } catch (_: Exception) {
            null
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
