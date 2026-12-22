package com.mosi.vpn.tunnel

import com.mosi.vpn.core.Routes
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.net.Socket
import java.security.SecureRandom
import com.mosi.vpn.core.L

/**
 * Manual per-route reachability test ("تست پینگ").
 *
 * Honesty about what is measured:
 * - TCP-family carriers (tcp/tls/ws/wss): time to open a TCP connection
 *   to the route's address:port. That proves the path accepts TCP; it
 *   is not a full tunnel handshake.
 * - UDP carriers (quic/quicv2/kcp/udp): a small random datagram is sent
 *   and we wait briefly for any reply (e.g. a QUIC version-negotiation
 *   packet). A reply gives an approximate round-trip time. Silence is
 *   reported as "no reply", which can also mean the server simply
 *   ignores unknown datagrams — it does not prove the route is dead.
 *
 * Runs on the app's own sockets, which are excluded from the VPN, so
 * the test measures the direct path even while connected.
 */
object RoutePing {

    sealed class Result {
        data class Ms(val ms: Int, val approximate: Boolean) : Result()
        object NoReply : Result()
        data class Failed(val message: String) : Result()
    }

    private const val TIMEOUT_MS = 2500

    fun measure(route: Routes.Route): Result {
        val (host, port) = splitAddress(route.address)
            ?: return Result.Failed(L.invalidAddress)
        return try {
            val address = InetAddress.getByName(host)
            if (route.isUdp) measureUdp(address, port) else measureTcp(address, port)
        } catch (e: Exception) {
            Result.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /** TCP connect timing only, regardless of carrier family. */
    fun measureTcpRoute(route: Routes.Route): Result {
        val (host, port) = splitAddress(route.address)
            ?: return Result.Failed(L.invalidAddress)
        return try {
            measureTcp(InetAddress.getByName(host), port)
        } catch (e: Exception) {
            Result.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun measureTcp(address: InetAddress, port: Int): Result {
        val started = System.nanoTime()
        return try {
            Socket().use { socket ->
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(address, port), TIMEOUT_MS)
            }
            Result.Ms(elapsedMs(started), approximate = false)
        } catch (_: Exception) {
            Result.NoReply
        }
    }

    private fun measureUdp(address: InetAddress, port: Int): Result {
        val payload = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return try {
            DatagramSocket().use { socket ->
                socket.soTimeout = TIMEOUT_MS
                socket.connect(address, port)
                val started = System.nanoTime()
                socket.send(DatagramPacket(payload, payload.size, address, port))
                val buffer = ByteArray(2048)
                socket.receive(DatagramPacket(buffer, buffer.size))
                Result.Ms(elapsedMs(started), approximate = true)
            }
        } catch (_: PortUnreachableException) {
            Result.NoReply
        } catch (_: Exception) {
            Result.NoReply
        }
    }

    private fun elapsedMs(startedNanos: Long): Int =
        ((System.nanoTime() - startedNanos) / 1_000_000L).toInt().coerceAtLeast(1)

    /** "host:port" or "[ipv6]:port" -> host to port. */
    internal fun splitAddress(address: String): Pair<String, Int>? {
        val trimmed = address.trim()
        val host: String
        val portText: String
        if (trimmed.startsWith("[")) {
            val close = trimmed.indexOf(']')
            if (close < 0 || close + 1 >= trimmed.length || trimmed[close + 1] != ':') {
                return null
            }
            host = trimmed.substring(1, close)
            portText = trimmed.substring(close + 2)
        } else {
            val colon = trimmed.lastIndexOf(':')
            if (colon <= 0) return null
            host = trimmed.substring(0, colon)
            portText = trimmed.substring(colon + 1)
        }
        val port = portText.toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535) return null
        return host to port
    }
}
