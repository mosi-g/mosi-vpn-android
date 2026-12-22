package com.mosi.vpn.core

/**
 * The routes ("راه‌ها") a config can reach the server by, and manual
 * route selection.
 *
 * In Rakhsh terms a route is a *link*: a (carrier, address) pair. The
 * top-level `carrier` + `tunnel_connect` is the primary link,
 * `backup_connect` adds more addresses on the same carrier, and every
 * `[[link]]` adds another carrier on its own address. Order in the
 * config is preference; the engine fails over automatically but is not
 * quality-aware, so the user may want to pin the route that actually
 * works on their network.
 *
 * [promote] implements pinning without touching credentials: the chosen
 * route becomes the top-level carrier/address and every other route is
 * re-emitted as a `[[link]]`, preserving order and per-link overrides,
 * so automatic failover still has the remaining routes to fall back to.
 * All other config text (token, secrets, inbound, routing) is carried
 * through byte-for-byte.
 *
 * Pure Kotlin, no Android types: unit-tested on the JVM.
 */
object Routes {

    enum class Source { PRIMARY, BACKUP, LINK }

    data class Route(
        val carrier: String,
        val address: String,
        val source: Source
    ) {
        /** Stable identity used for the persisted selection. */
        val key: String get() = "$carrier|$address"

        /** UDP-family carriers cannot be TCP-connect pinged. */
        val isUdp: Boolean
            get() = carrier.lowercase() in UDP_CARRIERS ||
                carrier.lowercase().startsWith("quic")
    }

    private val UDP_CARRIERS = setOf("kcp", "udp", "shabdiz")

    /** Per-link override keys that may move between top level and a link. */
    private val OVERRIDE_KEYS = listOf(
        "sni", "ws_path", "ws_credential", "decoy", "edge_ip",
        "tls_fingerprint", "quic_mask", "quic_version", "reliability"
    )

    /** All routes in config preference order; empty if none parse. */
    fun parse(text: String): List<Route> {
        val doc = Doc.parse(text)
        val routes = mutableListOf<Route>()
        val carrier = doc.top["carrier"]?.value
        val primary = doc.top["tunnel_connect"]?.value ?: doc.top["connect"]?.value
        if (!carrier.isNullOrBlank() && !primary.isNullOrBlank()) {
            routes.add(Route(carrier, primary, Source.PRIMARY))
            for (addr in doc.backupConnect) {
                routes.add(Route(carrier, addr, Source.BACKUP))
            }
        }
        for (link in doc.links) {
            val c = link.values["carrier"]?.value
            val a = link.values["addr"]?.value
            if (!c.isNullOrBlank() && !a.isNullOrBlank()) {
                routes.add(Route(c, a, Source.LINK))
            }
        }
        return routes
    }

    /**
     * Return [text] rewritten so the route identified by [selectedKey]
     * is the primary link. Returns [text] unchanged when the selection
     * is already primary or no longer exists in the config (the caller
     * treats that as "fall back to automatic").
     */
    fun promote(text: String, selectedKey: String): String {
        val routes = parse(text)
        val selected = routes.firstOrNull { it.key == selectedKey } ?: return text
        if (selected.source == Source.PRIMARY) return text

        val doc = Doc.parse(text)
        val primaryRoute = routes.first()

        if (selected.source == Source.BACKUP) {
            // Same carrier: swap the primary address with the chosen
            // backup address inside backup_connect, nothing else moves.
            val backups = doc.backupConnect.toMutableList()
            val idx = backups.indexOf(selected.address)
            if (idx < 0) return text
            backups[idx] = primaryRoute.address
            var out = doc.replaceTopValue("tunnel_connect", selected.address)
                ?: doc.replaceTopValue("connect", selected.address)
                ?: return text
            out = Doc.parse(out).replaceBackupConnect(backups) ?: return text
            return out
        }

        // Selected is a [[link]]: it becomes the top-level carrier.
        val selectedLink = doc.links.firstOrNull {
            it.values["carrier"]?.value == selected.carrier &&
                it.values["addr"]?.value == selected.address
        } ?: return text

        var out = doc.replaceTopValue("carrier", selected.carrier) ?: return text
        out = Doc.parse(out).replaceTopValue("tunnel_connect", selected.address)
            ?: Doc.parse(out).replaceTopValue("connect", selected.address)
            ?: return text
        out = Doc.parse(out).removeBackupConnect()

        // The selected link's overrides move to the top level (it is the
        // primary now). Keys it did not override keep their top-level
        // values, exactly what it inherited before. The old primary,
        // re-emitted as a link below, must keep its own original values
        // for any key the selected link overrode, so remember those.
        val displaced = mutableMapOf<String, String>()
        for (key in OVERRIDE_KEYS) {
            val linkEntry = selectedLink.values[key] ?: continue
            Doc.parse(out).top[key]?.let { displaced[key] = it.rawValue }
            out = Doc.parse(out).setTopRaw(key, linkEntry.rawValue)
        }

        // Strip every original [[link]] block, then re-append the
        // remaining routes as links at the end (valid TOML anywhere a
        // new table may start), in original preference order.
        out = Doc.parse(out).removeLinkBlocks()
        val sb = StringBuilder(out.trimEnd()).append("\n")
        // Old primary first, carrying its displaced overrides explicitly.
        sb.append("\n[[link]]\n")
        sb.append("carrier = ").append(quote(primaryRoute.carrier)).append('\n')
        sb.append("addr = ").append(quote(primaryRoute.address)).append('\n')
        for ((key, raw) in displaced) {
            sb.append(key).append(" = ").append(raw).append('\n')
        }
        // Then the old backups (same carrier as the old primary).
        for (addr in doc.backupConnect) {
            sb.append("\n[[link]]\n")
            sb.append("carrier = ").append(quote(primaryRoute.carrier)).append('\n')
            sb.append("addr = ").append(quote(addr)).append('\n')
        }
        // Then the other links, verbatim, minus the selected one.
        var skippedSelected = false
        for (link in doc.links) {
            val isSelected = !skippedSelected &&
                link.values["carrier"]?.value == selected.carrier &&
                link.values["addr"]?.value == selected.address
            if (isSelected) {
                skippedSelected = true
                continue
            }
            sb.append('\n').append(link.rawText.trimEnd()).append('\n')
        }
        return sb.toString()
    }

    /**
     * Return [text] rewritten so the route identified by [selectedKey]
     * is the *only* route: promoted to primary, then every other link
     * and backup address removed. Used by the per-route tests — with
     * failover links present the engine could silently move to another
     * carrier mid-test and the result would not belong to this route.
     * Returns [text] unchanged when the selection no longer exists.
     */
    fun isolate(text: String, selectedKey: String): String {
        if (parse(text).none { it.key == selectedKey }) return text
        val promoted = promote(text, selectedKey)
        val doc = Doc.parse(promoted)
        return Doc.parse(doc.removeLinkBlocks()).removeBackupConnect()
    }

    private fun quote(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    // ------------------------------------------------------------ parsing

    private class Entry(val value: String, val rawValue: String, val line: Int)

    private class LinkBlock(
        val startLine: Int,
        val endLine: Int, // exclusive
        val values: Map<String, Entry>,
        val rawText: String
    )

    /**
     * Line-oriented view of the TOML subset the generator emits (same
     * approach as ConfigCheck). Keeps original lines so rewrites touch
     * only the lines they must.
     */
    private class Doc private constructor(
        val lines: List<String>,
        val top: Map<String, Entry>,
        val backupConnect: List<String>,
        private val backupLines: IntRange?,
        val links: List<LinkBlock>,
        private val firstSectionLine: Int
    ) {
        fun replaceTopValue(key: String, value: String): String? {
            val entry = top[key] ?: return null
            val copy = lines.toMutableList()
            copy[entry.line] = "$key = ${quote(value)}"
            return copy.joinToString("\n")
        }

        /** Set a top-level key to a raw TOML value, adding it if absent. */
        fun setTopRaw(key: String, rawValue: String): String {
            val copy = lines.toMutableList()
            val entry = top[key]
            if (entry != null) {
                copy[entry.line] = "$key = $rawValue"
            } else {
                val anchor = top["tunnel_connect"]?.line ?: top["connect"]?.line
                    ?: top["carrier"]?.line ?: (firstSectionLine - 1)
                copy.add((anchor + 1).coerceIn(0, copy.size), "$key = $rawValue")
            }
            return copy.joinToString("\n")
        }

        fun replaceBackupConnect(addresses: List<String>): String? {
            val range = backupLines ?: return null
            val rendered = "backup_connect = [" +
                addresses.joinToString(", ") { quote(it) } + "]"
            val copy = lines.toMutableList()
            for (i in range.last downTo range.first) copy.removeAt(i)
            copy.add(range.first, rendered)
            return copy.joinToString("\n")
        }

        fun removeBackupConnect(): String {
            val range = backupLines ?: return lines.joinToString("\n")
            val copy = lines.toMutableList()
            for (i in range.last downTo range.first) copy.removeAt(i)
            return copy.joinToString("\n")
        }

        fun removeLinkBlocks(): String {
            if (links.isEmpty()) return lines.joinToString("\n")
            val drop = BooleanArray(lines.size)
            for (link in links) {
                for (i in link.startLine until link.endLine) drop[i] = true
            }
            return lines.filterIndexed { i, _ -> !drop[i] }.joinToString("\n")
        }

        companion object {
            fun parse(text: String): Doc {
                val lines = text.split("\n")
                val top = mutableMapOf<String, Entry>()
                val links = mutableListOf<LinkBlock>()
                var backup = listOf<String>()
                var backupRange: IntRange? = null
                var firstSection = lines.size

                var section = ""
                var linkStart = -1
                var linkValues = mutableMapOf<String, Entry>()

                fun closeLink(endExclusive: Int) {
                    if (linkStart >= 0) {
                        links.add(
                            LinkBlock(
                                linkStart, endExclusive, linkValues.toMap(),
                                lines.subList(linkStart, endExclusive).joinToString("\n")
                            )
                        )
                        linkStart = -1
                        linkValues = mutableMapOf()
                    }
                }

                var i = 0
                while (i < lines.size) {
                    val line = stripComment(lines[i]).trim()
                    if (line.startsWith("[")) {
                        if (firstSection == lines.size) firstSection = i
                        closeLink(i)
                        section = line.trim('[', ']').trim().lowercase()
                        if (section == "link") linkStart = i
                        i++
                        continue
                    }
                    val eq = line.indexOf('=')
                    if (eq > 0) {
                        val key = line.substring(0, eq).trim().lowercase()
                        var raw = line.substring(eq + 1).trim()
                        if (section.isEmpty() && key == "backup_connect") {
                            // Array may span several lines.
                            val start = i
                            while (!raw.contains(']') && i + 1 < lines.size) {
                                i++
                                raw += " " + stripComment(lines[i]).trim()
                            }
                            backup = Regex("""["']([^"']+)["']""")
                                .findAll(raw).map { it.groupValues[1] }.toList()
                            backupRange = start..i
                        } else {
                            val entry = Entry(unquote(raw), raw, i)
                            when {
                                section.isEmpty() -> top.putIfAbsent(key, entry)
                                section == "link" -> linkValues.putIfAbsent(key, entry)
                            }
                        }
                    }
                    i++
                }
                closeLink(lines.size)
                return Doc(lines, top, backup, backupRange, links, firstSection)
            }
        }
    }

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
