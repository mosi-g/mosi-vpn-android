package com.mosi.vpn.core

/**
 * Strict IP-literal validation for DNS settings.
 *
 * Deliberately does not use InetAddress.getByName(): that performs DNS
 * lookups for non-literal input, which would leak queries outside the
 * tunnel and accept hostnames where a numeric resolver is required.
 */
object IpCheck {

    fun isIpv4(value: String): Boolean {
        val parts = value.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            part.isNotEmpty() && part.length <= 3 &&
                part.all { it.isDigit() } &&
                // Reject leading zeros ("010.0.0.1"): some parsers read
                // those as octal, so the address is ambiguous.
                (part.length == 1 || part[0] != '0') &&
                part.toInt() in 0..255
        }
    }

    fun isIpv6(value: String): Boolean {
        if (value.isEmpty() || value.length > 45) return false
        if (value.contains('%')) return false // zone ids are not resolvers
        val doubleColon = value.indexOf("::")
        if (doubleColon >= 0 && value.indexOf("::", doubleColon + 2) >= 0) return false

        fun groups(part: String): List<String>? {
            if (part.isEmpty()) return emptyList()
            val pieces = part.split(':')
            val out = mutableListOf<String>()
            for ((index, piece) in pieces.withIndex()) {
                if (piece.contains('.')) {
                    // Embedded IPv4 is only valid as the last group and
                    // counts as two 16-bit groups.
                    if (index != pieces.lastIndex || !isIpv4(piece)) return null
                    out.add("0")
                    out.add("0")
                } else {
                    if (piece.isEmpty() || piece.length > 4) return null
                    if (!piece.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
                    out.add(piece)
                }
            }
            return out
        }

        return if (doubleColon >= 0) {
            val left = groups(value.substring(0, doubleColon)) ?: return false
            val right = groups(value.substring(doubleColon + 2)) ?: return false
            // "::" must stand for at least one all-zero group.
            left.size + right.size < 8
        } else {
            groups(value)?.size == 8
        }
    }

    fun isIpLiteral(value: String): Boolean = isIpv4(value) || isIpv6(value)

    /** Private, loopback, link-local, multicast or unspecified address. */
    fun isPrivateOrReserved(value: String): Boolean {
        if (isIpv4(value)) {
            val p = value.split('.').map { it.toInt() }
            return p[0] == 0 || p[0] == 10 || p[0] == 127 ||
                (p[0] == 172 && p[1] in 16..31) ||
                (p[0] == 192 && p[1] == 168) ||
                (p[0] == 169 && p[1] == 254) ||
                (p[0] == 100 && p[1] in 64..127) ||
                p[0] >= 224
        }
        if (isIpv6(value)) {
            val v = value.lowercase()
            return v == "::" || v == "::1" ||
                v.startsWith("fc") || v.startsWith("fd") || // unique local fc00::/7 (approx. textual)
                v.startsWith("fe8") || v.startsWith("fe9") ||
                v.startsWith("fea") || v.startsWith("feb") || // link local fe80::/10
                v.startsWith("ff") // multicast
        }
        return false
    }

    /** Split a user-typed DNS list into valid, de-duplicated literals. */
    fun parseDnsList(raw: String): List<String> =
        raw.split(',', ' ', '\n', '\t', ';')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .filter { isIpLiteral(it) }
            .take(8)
}
