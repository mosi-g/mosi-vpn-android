package com.mosi.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsValidatorTest {

    @Test
    fun `sanitize clamps mtu and falls back on bad dns`() {
        val clean = SettingsValidator.sanitize("junk", 100, "bogus", setOf("com.example.app", "not a pkg"))
        assertEquals(SettingsValidator.DNS_DEFAULT, clean.dns)
        assertEquals(SettingsValidator.MTU_MIN, clean.mtu)
        assertEquals(Settings.MODE_ALL, clean.splitMode)
        assertEquals(setOf("com.example.app"), clean.splitApps)
    }

    @Test
    fun `sanitize keeps valid values`() {
        val clean = SettingsValidator.sanitize("9.9.9.9", 1400, Settings.MODE_ONLY, setOf("org.example.x"))
        assertEquals("9.9.9.9", clean.dns)
        assertEquals(1400, clean.mtu)
        assertEquals(Settings.MODE_ONLY, clean.splitMode)
    }
}
