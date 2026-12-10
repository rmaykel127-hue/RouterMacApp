package com.maykel.routermac.router

import com.maykel.routermac.network.DeviceDataSource
import com.maykel.routermac.network.DeviceObservation

/**
 * Read-only adapter shell for the exact ZK9004WT v1.0.3 identity.
 * No documented table reader is currently supplied, so all capabilities stay false.
 */
class OptictimesZk9004wtAdapter(
    private val reader: OptictimesZk9004wtDocumentedReader? = null,
) : RouterAdapter {
    override val id: String = "optictimes-zk9004wt-v1.0.3"
    override val displayName: String = "OPTICTIMES ZK9004WT (v1.0.3)"
    override val compatibility: RouterCompatibility = TARGET_COMPATIBILITY

    /** Candidate table families from the integration request, not verified capabilities. */
    val targetReadSources: Set<DeviceDataSource> = setOf(
        DeviceDataSource.DHCP,
        DeviceDataSource.LAN,
        DeviceDataSource.WLAN,
        DeviceDataSource.TOPOLOGY,
    )

    override val capabilities: RouterCapabilities
        get() {
            val sources = reader?.documentedSources.orEmpty()
            return RouterCapabilities(
                canListAssociatedDevices = sources.any { it in ROUTER_DEVICE_SOURCES },
                canListLanDevices = DeviceDataSource.LAN in sources,
                canListDhcpLeases = DeviceDataSource.DHCP in sources,
                canReadWlanInformation = DeviceDataSource.WLAN in sources,
                canReadTopology = DeviceDataSource.TOPOLOGY in sources,
            )
        }

    /** Matching alone is insufficient; a documented reader must also be installed. */
    fun isOperationalFor(identity: RouterIdentity): Boolean =
        reader != null && compatibility.matches(identity)

    override suspend fun readDeviceObservations(): Result<List<DeviceObservation>> {
        val activeReader = reader
            ?: return Result.failure(ReaderUnavailableException())

        return activeReader.readObservations().mapCatching { observations ->
            require(observations.all { it.source in activeReader.documentedSources }) {
                "El lector devolvió una fuente que no declara como documentada."
            }
            observations
        }
    }

    override suspend fun setDeviceBlocked(
        session: RouterSession,
        macAddress: String,
        blocked: Boolean,
    ) = RouterOperationResult(
        status = OperationStatus.UNSUPPORTED,
        message = "Este adaptador solo contempla lectura; el bloqueo no está implementado.",
    )

    companion object {
        val TARGET_COMPATIBILITY = RouterCompatibility(
            manufacturer = "OPTICTIMES",
            model = "ZK9004WT",
            supportedFirmwareVersions = setOf("v1.0.3"),
        )

        private val ROUTER_DEVICE_SOURCES = setOf(
            DeviceDataSource.DHCP,
            DeviceDataSource.LAN,
            DeviceDataSource.WLAN,
            DeviceDataSource.TOPOLOGY,
        )
    }
}

/** Implement only from an official, version-matched reading specification. */
interface OptictimesZk9004wtDocumentedReader {
    /** Sources whose read semantics are backed by documentation for this model and firmware. */
    val documentedSources: Set<DeviceDataSource>

    /** Return raw observations, retaining source attribution and all unavailable fields as null. */
    suspend fun readObservations(): Result<List<DeviceObservation>>
}

class ReaderUnavailableException : UnsupportedOperationException(
    "No hay un lector documentado para OPTICTIMES ZK9004WT v1.0.3.",
)
