package com.maykel.routermac.router

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RouterCapabilitiesTest {
    @Test
    fun allCapabilitiesDefaultToUnsupportedForUniversalAdapters() {
        val capabilities = RouterCapabilities()

        assertFalse(capabilities.canListAssociatedDevices)
        assertFalse(capabilities.canListLanDevices)
        assertFalse(capabilities.canListDhcpLeases)
        assertFalse(capabilities.canReadWlanInformation)
        assertFalse(capabilities.canReadMacFilter)
        assertFalse(capabilities.canModifyMacFilter)
        assertFalse(capabilities.canBlockDevices)
        assertFalse(capabilities.canUnblockDevices)
    }

    @Test
    fun readingClientTablesDoesNotImplyBlockingSupport() {
        val capabilities = RouterCapabilities(
            canListLanDevices = true,
            canListDhcpLeases = true,
            canReadWlanInformation = true,
            canReadMacFilter = true,
        )

        assertTrue(capabilities.canListLanDevices)
        assertTrue(capabilities.canListDhcpLeases)
        assertTrue(capabilities.canReadWlanInformation)
        assertTrue(capabilities.canReadMacFilter)
        assertFalse(capabilities.canModifyMacFilter)
        assertFalse(capabilities.canBlockDevices)
        assertFalse(capabilities.canUnblockDevices)
    }
}
