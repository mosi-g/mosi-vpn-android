package com.mosi.vpn

import com.mosi.vpn.core.ConfigCheck
import com.mosi.vpn.core.IpCheck
import com.mosi.vpn.core.Settings
import com.mosi.vpn.core.SettingsCheck

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsCheckTest {

    @Test
    fun `sanitize clamps mtu and falls back on bad dns`() {
        val clean = SettingsCheck.sanitize("junk", 100, "bogus", setOf("com.example.app", "not a pkg"))
        assertEquals(Settings.DEFAULT_DNS, clean.dns)
        assertEquals(SettingsCheck.MTU_MIN, clean.mtu)
        assertEquals(Settings.MODE_ALL, clean.splitMode)
        assertEquals(setOf("com.example.app"), clean.splitApps)
    }

    @Test
    fun `sanitize keeps valid values`() {
        val clean = SettingsCheck.sanitize("9.9.9.9", 1400, Settings.MODE_ONLY, setOf("org.example.x"))
        assertEquals("9.9.9.9", clean.dns)
        assertEquals(1400, clean.mtu)
        assertEquals(Settings.MODE_ONLY, clean.splitMode)
    }
}
