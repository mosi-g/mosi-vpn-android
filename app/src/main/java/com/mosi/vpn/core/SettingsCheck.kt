package com.mosi.vpn.core

/** Pure sanitisation of user settings (unit-tested). */
object SettingsCheck {
    const val MTU_MIN = 1280
    const val MTU_MAX = 9000

    private val PACKAGE = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$""")

    data class Clean(val dns: String, val mtu: Int, val splitMode: String, val splitApps: Set<String>)

    fun sanitize(dns: String, mtu: Int, splitMode: String, splitApps: Set<String>): Clean {
        val validDns = IpCheck.parseDnsList(dns)
        return Clean(
            dns = if (validDns.isEmpty()) Settings.DEFAULT_DNS else validDns.joinToString(", "),
            mtu = mtu.coerceIn(MTU_MIN, MTU_MAX),
            splitMode = if (splitMode in Settings.MODES) splitMode else Settings.MODE_ALL,
            splitApps = splitApps.filter { PACKAGE.matches(it) }.toSet()
        )
    }

    fun isValidPackageName(value: String): Boolean = PACKAGE.matches(value)
}
