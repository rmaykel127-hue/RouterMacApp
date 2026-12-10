package com.maykel.routermac.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkScannerTest {
    @Test
    fun scansUsableIpv4AddressesInsideSlash24() {
        val range = LocalNetworkScanner().hostRange("192.168.1.40", 24, 512)

        assertEquals(254, range.addresses.size)
        assertEquals("192.168.1.1", range.addresses.first())
        assertEquals("192.168.1.254", range.addresses.last())
        assertFalse(range.limited)
    }

    @Test
    fun capsLargeSubnetAndMarksTheResultPartial() {
        val range = LocalNetworkScanner(maximumHosts = 512).hostRange("10.20.200.17", 16, 512)

        assertEquals(512, range.addresses.size)
        assertEquals("10.20.199.17", range.addresses.first())
        assertTrue(range.limited)
    }

    @Test
    fun excludesNetworkAndBroadcastAddresses() {
        val range = LocalNetworkScanner().hostRange("192.168.10.1", 30, 512)

        assertEquals(listOf("192.168.10.1", "192.168.10.2"), range.addresses)
    }
}
