package com.mosi.vpn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IpValidatorTest {

    @Test
    fun `ipv4 literals`() {
        assertTrue(IpValidator.isIpv4("1.1.1.1"))
        assertTrue(IpValidator.isIpv4("255.255.255.255"))
        assertFalse(IpValidator.isIpv4("256.1.1.1"))
        assertFalse(IpValidator.isIpv4("010.0.0.1")) // ambiguous leading zero
        assertFalse(IpValidator.isIpv4("dns.google"))
        assertFalse(IpValidator.isIpv4("1.1.1"))
    }

    @Test
    fun `ipv6 literals`() {
        assertTrue(IpValidator.isIpv6("2606:4700:4700::1111"))
        assertTrue(IpValidator.isIpv6("::1"))
        assertTrue(IpValidator.isIpv6("2001:db8:0:0:0:0:2:1"))
        assertTrue(IpValidator.isIpv6("::ffff:192.0.2.1"))
        assertFalse(IpValidator.isIpv6("12345::"))
        assertFalse(IpValidator.isIpv6("1::2::3"))
        assertFalse(IpValidator.isIpv6("fe80::1%wlan0"))
        assertFalse(IpValidator.isIpv6("1:2:3"))
    }

    @Test
    fun `private or reserved detection`() {
        assertTrue(IpValidator.isPrivateOrReserved("192.168.1.1"))
        assertTrue(IpValidator.isPrivateOrReserved("10.0.0.53"))
        assertTrue(IpValidator.isPrivateOrReserved("::1"))
        assertFalse(IpValidator.isPrivateOrReserved("1.1.1.1"))
        assertFalse(IpValidator.isPrivateOrReserved("2606:4700:4700::1111"))
    }

    @Test
    fun `dns list parsing drops junk and duplicates`() {
        assertEquals(
            listOf("1.1.1.1", "8.8.8.8"),
            IpValidator.parseDnsList("1.1.1.1, dns.google, 8.8.8.8 1.1.1.1")
        )
        assertEquals(emptyList<String>(), IpValidator.parseDnsList("not-an-ip"))
    }
}
