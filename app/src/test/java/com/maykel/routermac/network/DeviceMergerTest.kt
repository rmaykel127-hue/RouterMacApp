package com.maykel.routermac.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceMergerTest {
    @Test
    fun mergesLanDhcpAndWlanByNormalizedMacWithoutLosingSources() {
        val records = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.LAN, "192.168.1.22", "aa:bb:cc:dd:ee:01", "phone"),
                observation(DeviceDataSource.DHCP, "192.168.1.22", "AA:BB:CC:DD:EE:01", status = DeviceStatus.ONLINE)
                    .copy(remainingLeaseTime = "01:20:00", port = "LAN1"),
                observation(DeviceDataSource.WLAN, "192.168.1.22", "AA:BB:CC:DD:EE:01")
                    .copy(wifiBand = "5 GHz", networkName = "Home"),
            ),
        )

        assertEquals(1, records.size)
        assertEquals("AA:BB:CC:DD:EE:01", records.single().macAddress)
        assertEquals("phone", records.single().name)
        assertEquals(DeviceStatus.ONLINE, records.single().status)
        assertEquals(setOf(DeviceDataSource.LAN, DeviceDataSource.DHCP, DeviceDataSource.WLAN), records.single().observations.map { it.source }.toSet())
        assertEquals("01:20:00", records.single().observations.single { it.source == DeviceDataSource.DHCP }.remainingLeaseTime)
        assertEquals("LAN1", records.single().observations.single { it.source == DeviceDataSource.DHCP }.port)
        assertEquals("5 GHz", records.single().observations.single { it.source == DeviceDataSource.WLAN }.wifiBand)
    }

    @Test
    fun fallsBackToIpOnlyWhenOneObservationHasNoMac() {
        val records = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.LAN, "192.168.1.30", mac = null, name = "unknown identity"),
                observation(DeviceDataSource.DHCP, "192.168.1.30", "AA:BB:CC:DD:EE:02", status = DeviceStatus.OFFLINE),
            ),
        )

        assertEquals(1, records.size)
        assertEquals("AA:BB:CC:DD:EE:02", records.single().macAddress)
        assertEquals(2, records.single().observations.size)
        assertEquals(DeviceStatus.OFFLINE, records.single().status)
    }

    @Test
    fun bridgesAnIpOnlyObservationIntoTheSameMacGroupRegardlessOfInputOrder() {
        val records = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.LAN, "192.168.1.31", mac = null),
                observation(DeviceDataSource.DHCP, "192.168.1.32", "AA:BB:CC:DD:EE:12"),
                observation(DeviceDataSource.WLAN, "192.168.1.31", "AA:BB:CC:DD:EE:12"),
            ),
        )

        assertEquals(1, records.size)
        assertEquals(3, records.single().observations.size)
    }

    @Test
    fun doesNotMergeDifferentMacAddressesEvenWhenIpIsReused() {
        val records = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.LAN, "192.168.1.40", "AA:BB:CC:DD:EE:03"),
                observation(DeviceDataSource.DHCP, "192.168.1.40", "AA:BB:CC:DD:EE:04"),
            ),
        )

        assertEquals(2, records.size)
    }

    @Test
    fun missingRouterStatusStaysUnknownRatherThanInferringOfflineOrOnline() {
        val record = DeviceMerger.merge(
            listOf(observation(DeviceDataSource.LAN, "192.168.1.50", "AA:BB:CC:DD:EE:05")),
        ).single()

        assertEquals(DeviceStatus.UNKNOWN, record.status)
    }

    @Test
    fun conflictingExplicitStatusesBecomeUnknown() {
        val record = DeviceMerger.merge(
            listOf(
                observation(DeviceDataSource.DHCP, "192.168.1.60", "AA:BB:CC:DD:EE:06", status = DeviceStatus.ONLINE),
                observation(DeviceDataSource.WLAN, "192.168.1.60", "AA:BB:CC:DD:EE:06", status = DeviceStatus.OFFLINE),
            ),
        ).single()

        assertEquals(DeviceStatus.UNKNOWN, record.status)
    }

    @Test
    fun ignoresRowsWithoutAnIpBecauseTheyCannotIdentifyACommonDeviceYet() {
        assertTrue(DeviceMerger.merge(listOf(observation(DeviceDataSource.WLAN, ip = null, mac = "AA:BB:CC:DD:EE:07"))).isEmpty())
    }

    private fun observation(
        source: DeviceDataSource,
        ip: String? = "192.168.1.10",
        mac: String? = "AA:BB:CC:DD:EE:FF",
        name: String? = null,
        status: DeviceStatus? = null,
        time: Long = 1L,
    ) = DeviceObservation(
        source = source,
        ipAddress = ip,
        macAddress = mac,
        hostName = name,
        status = status,
        observedAtEpochMillis = time,
    )
}
