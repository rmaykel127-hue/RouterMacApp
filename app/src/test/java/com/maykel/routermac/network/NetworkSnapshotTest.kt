package com.maykel.routermac.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkSnapshotTest {
    @Test
    fun calculatesNetworkAddressRatherThanShowingHostAddressAsSubnet() {
        val snapshot = NetworkSnapshot(
            wifiConnected = true,
            gateway = "192.168.1.1",
            localAddress = "192.168.1.42",
            prefixLength = 24,
        )

        assertEquals("192.168.1.0/24", snapshot.subnetCidr)
        assertTrue(snapshot.hasUsableIpv4Subnet)
    }

    @Test
    fun rejectsIncompleteNetworkForIpv4Scanning() {
        val snapshot = NetworkSnapshot(wifiConnected = true, localAddress = "192.168.1.42", prefixLength = 24)

        assertFalse(snapshot.hasUsableIpv4Subnet)
    }

    @Test
    fun permitsLargeIpv4SubnetsBecauseScannerWillMarkItsBoundedRange() {
        val snapshot = NetworkSnapshot(
            wifiConnected = true,
            gateway = "10.0.0.1",
            localAddress = "10.20.200.17",
            prefixLength = 8,
        )

        assertTrue(snapshot.hasUsableIpv4Subnet)
    }
}
