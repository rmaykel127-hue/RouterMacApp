package com.maykel.routermac.router

import com.maykel.routermac.network.DeviceDataSource
import com.maykel.routermac.network.DeviceObservation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class OptictimesZk9004wtAdapterTest {
    @Test
    fun recognizesOnlyExactOptictimesModelAndFirmware() {
        val adapter = OptictimesZk9004wtAdapter()

        assertTrue(adapter.compatibility.matches(RouterIdentity("OPTICTIMES", "ZK9004WT", "v1.0.3")))
        assertTrue(adapter.compatibility.matches(RouterIdentity(" optictimes ", "zk9004wt", "V1.0.3")))
        assertFalse(adapter.compatibility.matches(RouterIdentity("OPTICTIMES", "ZK9004WT", "v1.0.4")))
        assertFalse(adapter.compatibility.matches(RouterIdentity("OPTICTIMES", "ZK9004WT-v2", "v1.0.3")))
        assertFalse(adapter.compatibility.matches(RouterIdentity("Other", "ZK9004WT", "v1.0.3")))
        assertFalse(adapter.isOperationalFor(RouterIdentity("OPTICTIMES", "ZK9004WT", "v1.0.3")))
    }

    @Test
    fun declaresRequestedTablesAsTargetsButNoUnverifiedCapabilities() {
        val adapter = OptictimesZk9004wtAdapter()

        assertEquals(
            setOf(DeviceDataSource.DHCP, DeviceDataSource.LAN, DeviceDataSource.WLAN, DeviceDataSource.TOPOLOGY),
            adapter.targetReadSources,
        )
        assertEquals(RouterCapabilities(), adapter.capabilities)
    }

    @Test
    fun readingWithoutDocumentedReaderFailsExplicitlyAndDoesNotReturnInventedRows() {
        val adapter = OptictimesZk9004wtAdapter()

        val result = runSuspend { adapter.readDeviceObservations() }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ReaderUnavailableException)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("No hay un lector documentado"))
        assertFalse(adapter.isOperationalFor(RouterIdentity("OPTICTIMES", "ZK9004WT", "v1.0.3")))
    }

    @Test
    fun documentedReaderIsInjectedAndItsObservationsAreReturnedUnchanged() {
        val rawObservation = DeviceObservation(
            source = DeviceDataSource.DHCP,
            ipAddress = "192.0.2.20",
            macAddress = "AA:BB:CC:DD:EE:20",
            observedAtEpochMillis = 5,
        )
        val adapter = OptictimesZk9004wtAdapter(
            object : OptictimesZk9004wtDocumentedReader {
                override val documentedSources = setOf(DeviceDataSource.DHCP)
                override suspend fun readObservations() = Result.success(listOf(rawObservation))
            },
        )

        val result = runSuspend { adapter.readDeviceObservations() }

        assertEquals(listOf(rawObservation), result.getOrThrow())
        assertEquals(DeviceDataSource.DHCP, result.getOrThrow().single().source)
        assertEquals(null, result.getOrThrow().single().hostName)
        assertTrue(adapter.isOperationalFor(RouterIdentity("OPTICTIMES", "ZK9004WT", "v1.0.3")))
        assertTrue(adapter.capabilities.canListDhcpLeases)
        assertFalse(adapter.capabilities.canListLanDevices)
        assertFalse(adapter.capabilities.canReadWlanInformation)
        assertFalse(adapter.capabilities.canReadTopology)
    }

    @Test
    fun readerCannotReturnASourceItDidNotDeclareAsDocumented() {
        val adapter = OptictimesZk9004wtAdapter(
            object : OptictimesZk9004wtDocumentedReader {
                override val documentedSources = setOf(DeviceDataSource.DHCP)
                override suspend fun readObservations() = Result.success(
                    listOf(DeviceObservation(DeviceDataSource.TOPOLOGY, observedAtEpochMillis = 6)),
                )
            },
        )

        val result = runSuspend { adapter.readDeviceObservations() }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun adapterDoesNotOfferDeviceBlocking() {
        val result = runSuspend {
            OptictimesZk9004wtAdapter().setDeviceBlocked(
                RouterSession(authenticated = false),
                macAddress = "AA:BB:CC:DD:EE:20",
                blocked = true,
            )
        }

        assertEquals(OperationStatus.UNSUPPORTED, result.status)
        assertFalse(OptictimesZk9004wtAdapter().capabilities.canBlockDevices)
    }

    private fun <T> runSuspend(block: suspend () -> T): T {
        var result: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(value: Result<T>) { result = value }
        })
        return requireNotNull(result).getOrThrow()
    }
}
