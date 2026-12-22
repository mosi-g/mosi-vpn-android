package com.mosi.vpn.core

/** Process-wide tunnel state the UI polls for its status line. */
object VpnState {
    @Volatile var status: String = "Disconnected"
    @Volatile var connected: Boolean = false
    @Volatile var busy: Boolean = false
    @Volatile var pingMs: Int? = null
}
