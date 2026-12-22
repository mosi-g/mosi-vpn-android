package com.mosi.vpn.tunnel

import android.content.Context
import com.mosi.vpn.NativeBridge
import com.mosi.vpn.core.ConfigVault
import com.mosi.vpn.core.Routes
import com.mosi.vpn.core.VpnState
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import com.mosi.vpn.core.L

/**
 * Runs the embedded Rakhsh entry *engine-only* — no VpnService, no
 * TUN, just the loopback SOCKS inbound — so one route can be tested
 * (real latency / download / upload through the tunnel) while the
 * VPN itself stays disconnected.
 *
 * The runtime config isolates the tested route ([Routes.isolate]):
 * it is the only link, so the engine cannot fail over to another
 * carrier and quietly attribute that carrier's speed to this route.
 *
 * The native engine is a single process-wide instance, so this
 * refuses to start while the VPN is connected/connecting (the caller
 * tests through the live connection instead, or asks the user to
 * disconnect) and marks [VpnState.routeTestRunning] so the VPN
 * cannot be started mid-test. Sessions are serialised on a lock.
 */
object TestEngine {

    /** Persian, user-facing reason the test tunnel could not run. */
    class Unavailable(message: String) : Exception(message)

    private val lock = Any()
    private const val SOCKS_WAIT_MS = 15_000L
    private const val TUNNEL_WAIT_MS = 25_000L

    /**
     * Start the engine with [route] isolated, wait until a SOCKS
     * CONNECT through the tunnel actually succeeds, run [block] with
     * the SOCKS port, then always stop the engine and delete the
     * runtime config. Blocks; call off the UI thread.
     */
    fun <T> withRoute(
        ctx: Context,
        configText: String,
        route: Routes.Route,
        block: (socksPort: Int) -> T
    ): T = synchronized(lock) {
        if (VpnState.connected || VpnState.busy) {
            throw Unavailable(L.testEngineVpnConnected)
        }
        VpnState.routeTestRunning = true
        var nativeStarted = false
        try {
            val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
                .use { it.localPort }
            ConfigVault.deleteRuntime(ctx)
            val runtime = try {
                ConfigVault.writeRuntimeText(
                    ctx, configText, route.key, port, isolateRoute = true
                )
            } catch (e: Exception) {
                throw Unavailable(L.testConfigNotReady)
            }
            val rc = NativeBridge.nativeStart(runtime.absolutePath)
            if (rc != 0) throw Unavailable(L.testEngineNotStarted)
            nativeStarted = true

            if (!waitForSocks(port)) {
                throw Unavailable(L.testProxyNotOpened)
            }
            if (!waitForTunnel(port)) {
                throw Unavailable(L.testTunnelNotConnected)
            }
            block(port)
        } finally {
            if (nativeStarted) {
                try {
                    NativeBridge.nativeStop()
                } catch (_: Throwable) {
                }
            }
            ConfigVault.deleteRuntime(ctx)
            VpnState.routeTestRunning = false
            // Let the old runtime's threads wind down before a next
            // session (or a VPN connect) starts a fresh engine.
            try {
                Thread.sleep(400)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }

    private fun waitForSocks(port: Int): Boolean {
        val deadline = System.currentTimeMillis() + SOCKS_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 200) }
                return true
            } catch (_: Exception) {
                Thread.sleep(200)
            }
        }
        return false
    }

    /**
     * The SOCKS port opens before any lane authenticates; only a
     * CONNECT that reaches the test server proves this route's tunnel
     * is really up.
     */
    private fun waitForTunnel(port: Int): Boolean {
        val deadline = System.currentTimeMillis() + TUNNEL_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            if (RouteTests.canReachTestServer(port)) return true
            Thread.sleep(500)
        }
        return false
    }
}
