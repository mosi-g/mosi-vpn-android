package com.mosi.vpn.tunnel

import android.content.Intent
import android.net.IpPrefix
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.mosi.vpn.NativeBridge
import com.mosi.vpn.core.ConfigVault
import com.mosi.vpn.core.IpCheck
import com.mosi.vpn.core.Prefs
import com.mosi.vpn.core.Settings
import com.mosi.vpn.core.VpnState
import hev.htproxy.TProxyService
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread
import com.mosi.vpn.core.L

/**
 * System-wide VPN, rewritten clean for v2:
 *
 *   apps -> tun fd -> hev-socks5-tunnel (tun2socks)
 *        -> SOCKS5 on a random loopback port (embedded Rakhsh entry)
 *        -> tunnel -> exit server -> internet
 *
 * Security properties kept from the v0.4.0 review: config validated
 * before the engine sees it, stored encrypted (ConfigVault), random
 * loopback proxy port per session, session generation so a disconnect
 * racing a start can never leak a running tunnel.
 */
class TunnelService : VpnService() {

    private lateinit var notification: TunnelNotification
    private var tun: ParcelFileDescriptor? = null
    private var hevConfigFile: File? = null
    private var pingThread: Thread? = null

    @Volatile private var running = false
    @Volatile private var nativeStarted = false
    @Volatile private var tproxyStarted = false
    @Volatile private var pingStop = true
    @Volatile private var generation = 0
    @Volatile private var socksPort = 0
    @Volatile private var lastError: String? = null

    override fun onCreate() {
        super.onCreate()
        L.en = Prefs.language(this) == Prefs.LANG_EN
        notification = TunnelNotification(this)
        notification.createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTunnel()
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(TunnelNotification.ID, notification.build(L.notifConnecting))
        if (VpnState.routeTestRunning) {
            // Single native engine instance: a per-route test owns it
            // right now. Refuse rather than fail obscurely in JNI.
            VpnState.status = "Route test running"
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            val gen = ++generation
            lastError = null
            VpnState.busy = true
            VpnState.connected = false
            VpnState.pingMs = null
            VpnState.status = "Starting tunnel…"
            thread(name = "mosi-vpn-start") { startTunnel(gen) }
        }
        return START_STICKY
    }

    private fun startTunnel(gen: Int) {
        try {
            val settings = Prefs.load(this)

            // Random loopback port: a fixed proxy port can be squatted
            // by another app, which would then receive all traffic.
            val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
                .use { it.localPort }
            socksPort = port
            VpnState.socksPort = port
            ConfigVault.deleteRuntime(this)
            val runtimeConfig = ConfigVault.writeRuntime(this, port)
            if (gen != generation) return

            val rc = NativeBridge.nativeStart(runtimeConfig.absolutePath)
            if (rc != 0) throw IllegalStateException("Tunnel failed to start (code $rc)")
            nativeStarted = true
            if (gen != generation) { stopNative(); return }

            VpnState.status = "Waiting for local proxy…"
            if (!waitForSocks(port)) {
                if (gen != generation) return
                throw IllegalStateException(
                    "Tunnel did not open its local proxy; check the [[inbound]] section of the config"
                )
            }
            if (gen != generation) return

            VpnState.status = "Opening VPN interface…"
            val pfd = buildInterface(settings).establish()
                ?: throw IllegalStateException("VPN permission was not granted")
            tun = pfd
            if (gen != generation) {
                pfd.close()
                if (tun === pfd) tun = null
                return
            }

            val hevConfig = File.createTempFile("hev-", ".yml", cacheDir)
            hevConfigFile = hevConfig
            hevConfig.writeText(
                """
                tunnel:
                  mtu: ${settings.mtu}
                  ipv4: 198.18.0.1
                  ipv6: 'fc00::1'
                socks5:
                  port: $port
                  address: 127.0.0.1
                  udp: 'udp'
                misc:
                  connect-timeout: 10000
                  tcp-read-write-timeout: 300000
                  udp-read-write-timeout: 120000
                  log-level: warn
                """.trimIndent()
            )
            if (!TProxyService.TProxyStartService(hevConfig.absolutePath, pfd.fd)) {
                throw IllegalStateException("hev-socks5-tunnel failed to start")
            }
            tproxyStarted = true
            if (gen != generation) { stopTunnel(); return }

            VpnState.status = "Connected"
            VpnState.connected = true
            VpnState.busy = false
            notification.update(L.notifConnected)
            startPingLoop()
        } catch (e: Exception) {
            if (gen != generation) return
            lastError = "Error: ${e.message ?: e.javaClass.simpleName}"
            VpnState.status = lastError!!
            stopTunnel(keepStatus = true)
            stopSelf()
        }
    }

    private fun buildInterface(settings: Settings): Builder {
        val builder = Builder()
            .setSession("Mosi VPN")
            .setMtu(settings.mtu)
            .addAddress("198.18.0.1", 32)
            .addRoute("0.0.0.0", 0)
        if (Build.VERSION.SDK_INT >= 29) builder.setMetered(false)

        val dns = IpCheck.parseDnsList(settings.dns)
        dns.filter { IpCheck.isIpv4(it) }.take(4)
            .ifEmpty { listOf("1.1.1.1") }
            .forEach { addDns(builder, it) }

        // IPv6 is opt-in: an IPv4-only exit stalls IPv6-first apps.
        if (settings.ipv6) {
            builder.addAddress("fc00::1", 64)
            builder.addRoute("::", 0)
            dns.filter { IpCheck.isIpv6(it) }.take(4)
                .ifEmpty { listOf("2606:4700:4700::1111") }
                .forEach { addDns(builder, it) }
        }

        if (settings.bypassLan && Build.VERSION.SDK_INT >= 33) applyLanBypass(builder)
        applySplitTunnel(builder, settings)
        return builder
    }

    private fun applySplitTunnel(builder: Builder, settings: Settings) {
        when (settings.splitMode) {
            Settings.MODE_ONLY -> {
                if (settings.splitApps.isEmpty()) {
                    throw IllegalStateException("Per-app proxy: no apps selected")
                }
                var added = 0
                settings.splitApps.forEach { pkg ->
                    try { builder.addAllowedApplication(pkg); added++ } catch (_: Exception) {}
                }
                if (added == 0) {
                    throw IllegalStateException("Per-app proxy: selected apps are not installed")
                }
            }
            Settings.MODE_EXCLUDE -> {
                disallow(builder, packageName)
                settings.splitApps.forEach { if (it != packageName) disallow(builder, it) }
            }
            else -> disallow(builder, packageName) // never route our own socket
        }
    }

    private fun disallow(builder: Builder, pkg: String) {
        try { builder.addDisallowedApplication(pkg) } catch (_: Exception) {}
    }

    private fun applyLanBypass(builder: Builder) {
        listOf("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16",
            "169.254.0.0/16", "224.0.0.0/4", "255.255.255.255/32").forEach { prefix ->
            try {
                builder.excludeRoute(
                    IpPrefix(
                        InetAddress.getByName(prefix.substringBefore('/')),
                        prefix.substringAfter('/').toInt()
                    )
                )
            } catch (_: Exception) {}
        }
    }

    private fun addDns(builder: Builder, server: String) {
        try { builder.addDnsServer(server) } catch (_: Exception) {}
    }

    private fun waitForSocks(port: Int): Boolean {
        val deadline = System.currentTimeMillis() + SOCKS_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            if (!running) return false
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 200) }
                return true
            } catch (_: Exception) {
                Thread.sleep(200)
            }
        }
        return false
    }

    private fun startPingLoop() {
        pingStop = false
        pingThread = thread(name = "mosi-ping") {
            while (!pingStop) {
                val ms = PingProbe.measure(socksPort) { pingStop }
                if (pingStop) break
                VpnState.pingMs = ms
                notification.update(if (ms != null) L.notifConnectedMs(ms) else L.notifConnected)
                try { Thread.sleep(PING_INTERVAL_MS) } catch (_: InterruptedException) { break }
            }
        }
    }

    private fun stopNative() {
        if (nativeStarted) {
            nativeStarted = false
            try { NativeBridge.nativeStop() } catch (_: Throwable) {}
        }
        ConfigVault.deleteRuntime(this)
    }

    @Synchronized
    private fun stopTunnel(keepStatus: Boolean = false) {
        generation++
        running = false
        pingStop = true
        pingThread?.interrupt()
        pingThread = null
        VpnState.pingMs = null

        if (tproxyStarted) {
            try { TProxyService.TProxyStopService() } catch (_: Throwable) {}
            tproxyStarted = false
        }
        try { tun?.close() } catch (_: Throwable) {}
        tun = null
        stopNative()
        try { hevConfigFile?.delete() } catch (_: Throwable) {}
        hevConfigFile = null
        socksPort = 0
        VpnState.socksPort = 0

        VpnState.connected = false
        VpnState.busy = false
        if (!keepStatus) VpnState.status = lastError ?: "Disconnected"
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onRevoke() {
        VpnState.status = "VPN permission revoked"
        stopTunnel(keepStatus = true)
        stopSelf()
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.mosi.vpn.STOP"
        private const val SOCKS_WAIT_MS = 15_000L
        private const val PING_INTERVAL_MS = 4000L
    }
}
