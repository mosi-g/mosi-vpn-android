package com.mosi.vpn.core

/**
 * Safety validation for the pasted/imported Rakhsh entry config.
 *
 * The config is a powerful document: a hostile or mistaken config could
 * otherwise turn the phone into an open proxy (inbound on 0.0.0.0),
 * disable encryption (encryption = "none"), route traffic direct
 * (route.final = "direct"), open forwarded ports, or let the exit push
 * listening ports onto the phone (accept_sync). The app only needs one
 * shape of config — the generated entry config — so everything outside
 * that shape is rejected before the native engine ever sees it.
 *
 * This is a line-oriented check of the TOML subset the generator emits,
 * not a full TOML parser; the native engine remains the authority on
 * syntax. Unknown top-level keys are tolerated for forward compatibility,
 * but every key/section that can listen, log, weaken crypto or bypass
 * the tunnel is explicitly denied.
 */
object ConfigCheck {

    const val MAX_CONFIG_BYTES = 256 * 1024
    const val REQUIRED_LISTEN = "127.0.0.1:1080"

    data class Summary(val address: String?, val role: String?, val carrier: String?)

    /** Returns a list of human-readable problems; empty means acceptable. */
    fun validate(text: String): List<String> {
        val errors = mutableListOf<String>()
        if (text.isBlank()) return listOf("Config is empty")
        if (text.toByteArray(Charsets.UTF_8).size > MAX_CONFIG_BYTES) {
            return listOf("Config is larger than ${MAX_CONFIG_BYTES / 1024} KB")
        }
        if (text.contains('\u0000')) return listOf("Config contains NUL bytes")

        val top = mutableMapOf<String, String>()
        val inbounds = mutableListOf<MutableMap<String, String>>()
        val outbounds = mutableListOf<MutableMap<String, String>>()
        val rules = mutableListOf<MutableMap<String, String>>()
        val links = mutableListOf<MutableMap<String, String>>()
        var section = ""
        var current: MutableMap<String, String>? = null

        for (rawLine in text.lineSequence()) {
            val line = stripComment(rawLine).trim()
            if (line.isEmpty()) continue
            if (line.startsWith("[")) {
                val name = line.trim('[', ']').trim().lowercase()
                section = name
                current = when (name) {
                    "inbound" -> mutableMapOf<String, String>().also { inbounds.add(it) }
                    "outbound" -> mutableMapOf<String, String>().also { outbounds.add(it) }
                    "route.rule" -> mutableMapOf<String, String>().also { rules.add(it) }
                    "link" -> mutableMapOf<String, String>().also { links.add(it) }
                    else -> null
                }
                if (name in FORBIDDEN_SECTIONS || name.startsWith("forward") ||
                    name.startsWith("openvpn") || name == "dns"
                ) {
                    errors.add("Section [$name] is not allowed in a phone entry config")
                }
                continue
            }
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim().lowercase()
            val value = unquote(line.substring(eq + 1).trim())
            when {
                section.isEmpty() -> top[key] = value
                current != null -> current[key] = value
                section == "route" && key == "final" -> top["route.final"] = value
                section == "route" && key == "rule_file" ->
                    errors.add("route rule_file is not allowed on the phone")
            }
            if (key == "rule_file") {
                errors.add("rule_file paths do not exist on the phone and are not allowed")
            }
        }

        // --- identity / role -------------------------------------------------
        if (top["role"] != "entry") {
            errors.add("role must be \"entry\" (this app is the entry node)")
        }
        for (secret in listOf("token", "static_secret", "peer_public")) {
            if (top[secret].isNullOrBlank()) errors.add("$secret is missing")
        }
        if (top["tunnel_connect"].isNullOrBlank() && top["connect"].isNullOrBlank()) {
            errors.add("tunnel_connect is missing")
        }

        // --- crypto must stay on --------------------------------------------
        val encryption = top["encryption"]
        if (encryption != null && encryption.lowercase() != "full") {
            errors.add("encryption must be \"full\"")
        }
        if (top["link_encrypt"]?.lowercase() == "false") {
            errors.add("link_encrypt = false is not allowed")
        }

        // --- nothing may listen except the one loopback inbound -------------
        for (key in FORBIDDEN_TOP_KEYS) {
            if (top.containsKey(key)) {
                errors.add("$key is not allowed in a phone entry config")
            }
        }
        if (top["accept_sync"]?.lowercase() == "true") {
            errors.add("accept_sync lets the exit open ports on this phone and is not allowed")
        }
        if (top["access_log"]?.lowercase() == "true") {
            errors.add("access_log records destinations and is not allowed")
        }

        val carrier = top["carrier"]?.lowercase()
        if (carrier != null && carrier !in ALLOWED_CARRIERS && !carrier.startsWith("quic")) {
            errors.add("carrier \"$carrier\" is not supported on Android")
        }
        // [[link]] routes get the same carrier restrictions as the
        // primary, and may not smuggle file-path overrides past the
        // top-level denylist.
        for (link in links) {
            val linkCarrier = link["carrier"]?.lowercase()
            if (linkCarrier.isNullOrBlank() || link["addr"].isNullOrBlank()) {
                errors.add("Every [[link]] needs a carrier and an addr")
            } else if (linkCarrier !in ALLOWED_CARRIERS && !linkCarrier.startsWith("quic")) {
                errors.add("link carrier \"$linkCarrier\" is not supported on Android")
            }
            for (key in FORBIDDEN_LINK_KEYS) {
                if (link.containsKey(key)) {
                    errors.add("[[link]] $key is not allowed in a phone entry config")
                }
            }
        }

        // --- inbound: exactly one, loopback, no auth hev cannot do ----------
        if (inbounds.size != 1) {
            errors.add("Config must contain exactly one [[inbound]] (found ${inbounds.size})")
        } else {
            val inbound = inbounds[0]
            val type = inbound["type"]?.lowercase()
            if (type != "mixed" && type != "socks" && type != "socks5") {
                errors.add("Inbound type must be \"mixed\"")
            }
            if (inbound["listen"] != REQUIRED_LISTEN) {
                errors.add(
                    "Inbound listen must be $REQUIRED_LISTEN " +
                        "(anything else can expose an open proxy)"
                )
            }
            if (!inbound["username"].isNullOrBlank() || !inbound["password"].isNullOrBlank()) {
                errors.add("Inbound username/password is not supported by the app")
            }
        }

        // --- routing must end in the tunnel ---------------------------------
        val final = top["route.final"]?.lowercase()
        if (final != "tunnel") {
            errors.add("route.final must be \"tunnel\" so traffic cannot leak direct")
        }
        val hasTunnelOutbound = outbounds.any {
            it["type"]?.lowercase() == "tunnel" && it["tag"]?.lowercase() == "tunnel"
        }
        if (!hasTunnelOutbound) {
            errors.add("Config needs an [[outbound]] with tag \"tunnel\" and type \"tunnel\"")
        }
        for (rule in rules) {
            val outbound = rule["outbound"]?.lowercase()
            if (outbound != "tunnel" && outbound != "block") {
                errors.add("Route rules may only use the \"tunnel\" or \"block\" outbound")
            }
        }

        return errors.distinct()
    }

    fun isValid(text: String): Boolean = validate(text).isEmpty()

    /**
     * Point the loopback inbound at a random high port for this session.
     * A fixed well-known port (1080) can be squatted by another app before
     * the VPN starts, which would route all traffic to that app's proxy;
     * an unpredictable port removes that window. The stored config keeps
     * the canonical 127.0.0.1:1080 the validator requires.
     */
    fun rewriteListenPort(text: String, port: Int): String {
        require(port in 1024..65535) { "port out of range" }
        return text.replace(REQUIRED_LISTEN, "127.0.0.1:$port")
    }

    fun summary(text: String): Summary {
        fun find(key: String): String? =
            Regex("""(?m)^\s*$key\s*=\s*["']([^"']+)["']""")
                .find(text)?.groupValues?.get(1)
        return Summary(
            address = find("tunnel_connect") ?: find("connect"),
            role = find("role"),
            carrier = find("carrier")
        )
    }

    private val ALLOWED_CARRIERS = setOf("tcp", "tls", "ws", "wss", "kcp", "udp")

    private val FORBIDDEN_LINK_KEYS = setOf(
        "cert_path", "key_path", "acme_domain", "acme_email", "acme_dir", "acme_port"
    )

    private val FORBIDDEN_SECTIONS = setOf("control", "sync", "acme", "xui")

    private val FORBIDDEN_TOP_KEYS = setOf(
        "tunnel_listen",     // entry must dial out, never listen for the tunnel
        "control_socket",    // local control channel
        "sync_listen", "sync_ports",
        "xui_panel", "xui_token", // server-side panel sync
        "acme_domain", "acme_email", "acme_dir", "acme_port",
        "cert_path", "key_path",   // arbitrary file reads by the engine
        "quota_state"              // arbitrary file write path
    )

    private fun stripComment(line: String): String {
        var inSingle = false
        var inDouble = false
        for (i in line.indices) {
            when (line[i]) {
                '\'' -> if (!inDouble) inSingle = !inSingle
                '"' -> if (!inSingle) inDouble = !inDouble
                '#' -> if (!inSingle && !inDouble) return line.substring(0, i)
            }
        }
        return line
    }

    private fun unquote(value: String): String {
        val v = value.trim().trimEnd(',')
        return if (v.length >= 2 &&
            ((v.first() == '"' && v.last() == '"') || (v.first() == '\'' && v.last() == '\''))
        ) {
            v.substring(1, v.length - 1)
        } else {
            v
        }
    }
}
