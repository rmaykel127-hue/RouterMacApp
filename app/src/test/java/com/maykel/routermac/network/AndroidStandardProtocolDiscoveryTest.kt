package com.maykel.routermac.network

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidStandardProtocolDiscoveryTest {
    @Test
    fun preservesMdnsAndSsdpObservationsForTheSameIp() {
        val ip = "192.168.1.80"
        val results = preserveProtocolHostObservations(
            ssdp = listOf(ProtocolHost(ip, DiscoverySource.SSDP)),
            mdns = listOf(ProtocolHost(ip, DiscoverySource.MDNS, "speaker")),
        )

        assertEquals(2, results.size)
        assertEquals(setOf(DiscoverySource.MDNS, DiscoverySource.SSDP), results.map { it.source }.toSet())
        assertEquals(ip, results[0].ipAddress)
        assertEquals(ip, results[1].ipAddress)
    }

    @Test
    fun removesOnlyDuplicateRowsFromTheSameProtocol() {
        val host = ProtocolHost("192.168.1.81", DiscoverySource.SSDP)

        assertEquals(listOf(host), preserveProtocolHostObservations(listOf(host, host), emptyList()))
    }
}
