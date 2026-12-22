package com.mosi.vpn

import com.mosi.vpn.core.ConfigCheck
import com.mosi.vpn.core.IpCheck
import com.mosi.vpn.core.SettingsCheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpCheckTest {

    @Test
    fun `ipv4 literals`() {
        assertTrue(IpCheck.isIpv4("1.1.1.1"))
        assertTrue(IpCheck.isIpv4("255.255.255.255"))
        assertFalse(IpCheck.isIpv4("256.1.1.1"))
        assertFalse(IpCheck.isIpv4("010.0.0.1")) // ambiguous leading zero
        assertFalse(IpCheck.isIpv4("dns.google"))
        assertFalse(IpCheck.isIpv4("1.1.1"))
    }

    @Test
    fun `ipv6 literals`() {
        assertTrue(IpCheck.isIpv6("2606:4700:4700::1111"))
        assertTrue(IpCheck.isIpv6("::1"))
        assertTrue(IpCheck.isIpv6("2001:db8:0:0:0:0:2:1"))
        assertTrue(IpCheck.isIpv6("::ffff:192.0.2.1"))
        assertFalse(IpCheck.isIpv6("12345::"))
        assertFalse(IpCheck.isIpv6("1::2::3"))
        assertFalse(IpCheck.isIpv6("fe80::1%wlan0"))
        assertFalse(IpCheck.isIpv6("1:2:3"))
    }

    @Test
    fun `private or reserved detection`() {
        assertTrue(IpCheck.isPrivateOrReserved("192.168.1.1"))
        assertTrue(IpCheck.isPrivateOrReserved("10.0.0.53"))
        assertTrue(IpCheck.isPrivateOrReserved("::1"))
        assertFalse(IpCheck.isPrivateOrReserved("1.1.1.1"))
        assertFalse(IpCheck.isPrivateOrReserved("2606:4700:4700::1111"))
    }

    @Test
    fun `dns list parsing drops junk and duplicates`() {
        assertEquals(
            listOf("1.1.1.1", "8.8.8.8"),
            IpCheck.parseDnsList("1.1.1.1, dns.google, 8.8.8.8 1.1.1.1")
        )
        assertEquals(emptyList<String>(), IpCheck.parseDnsList("not-an-ip"))
    }
}
