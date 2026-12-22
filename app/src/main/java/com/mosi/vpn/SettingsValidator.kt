package com.mosi.vpn

/** Pure sanitisation of user settings, shared by Prefs and unit tests. */
object SettingsValidator {

    const val MTU_MIN = 1280
    const val MTU_MAX = 9000
    const val MTU_DEFAULT = 1500
    const val DNS_DEFAULT = "1.1.1.1, 8.8.8.8"

    private val PACKAGE_NAME = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$""")

    data class Sanitized(
        val dns: String,
        val mtu: Int,
        val splitMode: String,
        val splitApps: Set<String>
    )

    fun sanitize(dns: String, mtu: Int, splitMode: String, splitApps: Set<String>): Sanitized {
        val validDns = IpValidator.parseDnsList(dns)
        return Sanitized(
            dns = if (validDns.isEmpty()) DNS_DEFAULT else validDns.joinToString(", "),
            mtu = mtu.coerceIn(MTU_MIN, MTU_MAX),
            splitMode = if (splitMode in Settings.MODES) splitMode else Settings.MODE_ALL,
            splitApps = splitApps.filter { PACKAGE_NAME.matches(it) }.toSet()
        )
    }

    fun isValidPackageName(value: String): Boolean = PACKAGE_NAME.matches(value)
}
