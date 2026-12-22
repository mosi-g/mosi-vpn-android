package com.mosi.vpn.core

/** Process-wide tunnel state the UI polls for its status line. */
object VpnState {
    @Volatile var status: String = "Disconnected"
    @Volatile var connected: Boolean = false
    @Volatile var busy: Boolean = false
    @Volatile var pingMs: Int? = null

    /** Loopback SOCKS port of the running VPN, 0 when not running. */
    @Volatile var socksPort: Int = 0

    /**
     * A per-route test engine is running (engine-only, no TUN). The
     * native engine is a single instance, so the VPN must not be
     * started while this is true, and vice versa.
     */
    @Volatile var routeTestRunning: Boolean = false
}
