package com.mosi.vpn

import com.mosi.vpn.core.ConfigCheck
import com.mosi.vpn.core.Routes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutesTest {

    private val config = """
        role = "entry"
        token = "t"
        static_secret = "s"
        peer_public = "p"
        carrier = "wss"
        sni = "www.cloudflare.com"
        ws_path = "/primary"
        tunnel_connect = "203.0.113.7:443"
        backup_connect = ["203.0.113.8:443", "203.0.113.9:8443"]
        lanes = 4

        [[link]]
        carrier = "quicv2"
        addr = "203.0.113.7:443"

        [[link]]
        carrier = "kcp"
        addr = "203.0.113.7:7001"
        reliability = "fast"

        [[inbound]]
        tag = "proxy"
        type = "mixed"
        listen = "127.0.0.1:1080"

        [[outbound]]
        tag = "tunnel"
        type = "tunnel"

        [route]
        final = "tunnel"
    """.trimIndent()

    @Test
    fun `parses primary backups and links in order`() {
        val routes = Routes.parse(config)
        assertEquals(
            listOf("wss", "wss", "wss", "quicv2", "kcp"),
            routes.map { it.carrier }
        )
        assertEquals("203.0.113.7:443", routes[0].address)
        assertEquals(Routes.Source.BACKUP, routes[1].source)
        assertEquals(Routes.Source.LINK, routes[3].source)
        assertTrue(routes[3].isUdp)
        assertTrue(routes[4].isUdp)
        assertFalse(routes[0].isUdp)
    }

    @Test
    fun `promoting a link makes it primary and keeps the rest`() {
        val promoted = Routes.promote(config, "kcp|203.0.113.7:7001")
        val routes = Routes.parse(promoted)
        assertEquals("kcp", routes[0].carrier)
        assertEquals("203.0.113.7:7001", routes[0].address)
        // Old primary, its backups, then the other link: failover intact.
        assertEquals(
            listOf("kcp", "wss", "wss", "wss", "quicv2"),
            routes.map { it.carrier }
        )
        // Selected link's override moved to the top level.
        assertTrue(promoted.contains("reliability = \"fast\""))
        // Credentials and routing untouched; still a valid entry config.
        assertTrue(promoted.contains("token = \"t\""))
        assertEquals(emptyList<String>(), ConfigCheck.validate(promoted))
    }

    @Test
    fun `promoted link overrides do not leak onto the old primary`() {
        val withOverride = config.replace(
            "carrier = \"quicv2\"",
            "carrier = \"quicv2\"\n        ws_path = \"/quic-only\""
        )
        val promoted = Routes.promote(withOverride, "quicv2|203.0.113.7:443")
        // Top level now carries the quic link's ws_path, and the old wss
        // primary keeps its own as an explicit link override.
        val topSection = promoted.substringBefore("[[")
        assertTrue(topSection.contains("ws_path = \"/quic-only\""))
        assertTrue(promoted.contains("ws_path = \"/primary\""))
        assertEquals(emptyList<String>(), ConfigCheck.validate(promoted))
    }

    @Test
    fun `promoting a backup swaps addresses only`() {
        val promoted = Routes.promote(config, "wss|203.0.113.9:8443")
        val routes = Routes.parse(promoted)
        assertEquals("203.0.113.9:8443", routes[0].address)
        assertEquals(
            listOf("203.0.113.9:8443", "203.0.113.8:443", "203.0.113.7:443"),
            routes.take(3).map { it.address }
        )
        assertEquals(emptyList<String>(), ConfigCheck.validate(promoted))
    }

    @Test
    fun `primary or missing selection leaves config unchanged`() {
        assertEquals(config, Routes.promote(config, "wss|203.0.113.7:443"))
        assertEquals(config, Routes.promote(config, "tcp|198.51.100.1:443"))
    }

    @Test
    fun `single route config parses one route`() {
        val single = config
            .replace("backup_connect = [\"203.0.113.8:443\", \"203.0.113.9:8443\"]\n", "")
            .substringBefore("[[link]]") +
            "\n[[inbound]]\ntag = \"proxy\"\ntype = \"mixed\"\n" +
            "listen = \"127.0.0.1:1080\"\n\n[[outbound]]\ntag = \"tunnel\"\n" +
            "type = \"tunnel\"\n\n[route]\nfinal = \"tunnel\"\n"
        assertEquals(1, Routes.parse(single).size)
    }

    @Test
    fun `isolating a route leaves it as the only route`() {
        val isolated = Routes.isolate(config, "kcp|203.0.113.7:7001")
        val routes = Routes.parse(isolated)
        assertEquals(1, routes.size)
        assertEquals("kcp", routes[0].carrier)
        assertEquals("203.0.113.7:7001", routes[0].address)
        assertTrue(isolated.contains("reliability = \"fast\""))
        assertTrue(isolated.contains("token = \"t\""))
        assertEquals(emptyList<String>(), ConfigCheck.validate(isolated))

        // Isolating the primary also drops backups and links.
        val primaryOnly = Routes.isolate(config, "wss|203.0.113.7:443")
        assertEquals(1, Routes.parse(primaryOnly).size)
        assertEquals(emptyList<String>(), ConfigCheck.validate(primaryOnly))

        // A backup address can be isolated too.
        val backupOnly = Routes.isolate(config, "wss|203.0.113.9:8443")
        val backupRoutes = Routes.parse(backupOnly)
        assertEquals(1, backupRoutes.size)
        assertEquals("203.0.113.9:8443", backupRoutes[0].address)
        assertEquals(emptyList<String>(), ConfigCheck.validate(backupOnly))

        // Missing selection: unchanged.
        assertEquals(config, Routes.isolate(config, "tcp|198.51.100.1:443"))
    }

    @Test
    fun `raw carrier link is rejected by validator`() {
        val bad = config.replace("carrier = \"kcp\"", "carrier = \"faketcp\"")
        assertFalse(ConfigCheck.isValid(bad))
    }
}
