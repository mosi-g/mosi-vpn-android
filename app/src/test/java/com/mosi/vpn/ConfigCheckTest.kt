package com.mosi.vpn

import com.mosi.vpn.core.ConfigCheck
import com.mosi.vpn.core.IpCheck
import com.mosi.vpn.core.SettingsCheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCheckTest {

    private val valid = """
        role = "entry"
        token = "t"
        static_secret = "s"
        peer_public = "p"
        carrier = "wss"
        sni = "www.cloudflare.com"
        dial = "entry"
        resume = true
        tunnel_connect = "203.0.113.7:443"
        lanes = 4

        [[inbound]]
        tag = "proxy"
        type = "mixed"
        listen = "127.0.0.1:1080"

        [[outbound]]
        tag = "tunnel"
        type = "tunnel"

        [[outbound]]
        tag = "direct"
        type = "direct"

        [[outbound]]
        tag = "block"
        type = "block"

        [route]
        final = "tunnel"
    """.trimIndent()

    @Test
    fun `generated entry config is accepted`() {
        assertEquals(emptyList<String>(), ConfigCheck.validate(valid))
    }

    @Test
    fun `open proxy inbound is rejected`() {
        val bad = valid.replace("127.0.0.1:1080", "0.0.0.0:1080")
        assertFalse(ConfigCheck.isValid(bad))
    }

    @Test
    fun `second inbound is rejected`() {
        val bad = valid + "\n[[inbound]]\ntype = \"mixed\"\nlisten = \"127.0.0.1:1081\"\n"
        assertFalse(ConfigCheck.isValid(bad))
    }

    @Test
    fun `encryption none is rejected`() {
        assertFalse(ConfigCheck.isValid("encryption = \"none\"\n" + valid))
        assertTrue(ConfigCheck.isValid("encryption = \"full\"\n" + valid))
    }

    @Test
    fun `direct final route is rejected`() {
        assertFalse(ConfigCheck.isValid(valid.replace("final = \"tunnel\"", "final = \"direct\"")))
    }

    @Test
    fun `direct route rule is rejected but block is allowed`() {
        val rule = "\n[[route.rule]]\noutbound = \"direct\"\ndomain = [\"example.com\"]\n"
        assertFalse(ConfigCheck.isValid(valid + rule))
        assertTrue(ConfigCheck.isValid(valid + rule.replace("direct", "block")))
    }

    @Test
    fun `forward and accept_sync are rejected`() {
        val fwd = "\n[[forward]]\nlisten = \"0.0.0.0:443\"\ntarget = \"127.0.0.1:8443\"\n"
        assertFalse(ConfigCheck.isValid(valid + fwd))
        assertFalse(ConfigCheck.isValid("accept_sync = true\n" + valid))
    }

    @Test
    fun `missing secrets and wrong role are rejected`() {
        assertFalse(ConfigCheck.isValid(valid.replace("static_secret = \"s\"\n", "")))
        assertFalse(ConfigCheck.isValid(valid.replace("role = \"entry\"", "role = \"exit\"")))
    }

    @Test
    fun `raw carriers are rejected`() {
        assertFalse(ConfigCheck.isValid(valid.replace("carrier = \"wss\"", "carrier = \"faketcp\"")))
    }

    @Test
    fun `listen port rewrite only touches the inbound`() {
        val rewritten = ConfigCheck.rewriteListenPort(valid, 49152)
        assertTrue(rewritten.contains("127.0.0.1:49152"))
        assertFalse(rewritten.contains("127.0.0.1:1080"))
    }

    @Test
    fun `summary extracts address role carrier`() {
        val summary = ConfigCheck.summary(valid)
        assertEquals("203.0.113.7:443", summary.address)
        assertEquals("entry", summary.role)
        assertEquals("wss", summary.carrier)
    }
}
