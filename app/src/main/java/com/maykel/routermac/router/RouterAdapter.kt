package com.maykel.routermac.router

import com.maykel.routermac.network.DeviceObservation

data class RouterCapabilities(
    val canListAssociatedDevices: Boolean = false,
    val canBlockDevices: Boolean = false,
    val canUnblockDevices: Boolean = false,
    val supportsHttps: Boolean = false,
    val canListLanDevices: Boolean = false,
    val canListDhcpLeases: Boolean = false,
    val canReadWlanInformation: Boolean = false,
    val canReadTopology: Boolean = false,
    val canReadMacFilter: Boolean = false,
    val canModifyMacFilter: Boolean = false,
)

data class RouterSession(val authenticated: Boolean)

/** Exact supported identity; an omitted firmware never matches. */
data class RouterCompatibility(
    val manufacturer: String,
    val model: String,
    val supportedFirmwareVersions: Set<String>,
) {
    fun matches(identity: RouterIdentity): Boolean =
        manufacturer.sameExplicitValue(identity.manufacturer) &&
            model.sameExplicitValue(identity.model) &&
            identity.firmwareVersion?.let { firmware ->
                supportedFirmwareVersions.any { it.sameExplicitValue(firmware) }
            } == true

    private fun String.sameExplicitValue(other: String?): Boolean =
        isNotBlank() && other?.isNotBlank() == true && trim().equals(other.trim(), ignoreCase = true)
}

data class RouterIdentity(
    val manufacturer: String?,
    val model: String?,
    val firmwareVersion: String?,
)

enum class DeviceAccessState { BLOCKED, ALLOWED, UNKNOWN }
enum class OperationStatus {
    CONFIRMED,
    UNSUPPORTED,
    AUTHENTICATION_REQUIRED,
    CONFIRMATION_REQUIRED,
    UNCONFIRMED,
    FAILED,
}

data class RouterOperationResult(
    val status: OperationStatus,
    val resultingState: DeviceAccessState = DeviceAccessState.UNKNOWN,
    val message: String,
)

interface RouterAdapter {
    val id: String
    val displayName: String
    val capabilities: RouterCapabilities
    val compatibility: RouterCompatibility?

    /** Returns source observations as reported; absent fields and sources must remain unknown. */
    suspend fun readDeviceObservations(): Result<List<DeviceObservation>>
    suspend fun setDeviceBlocked(
        session: RouterSession,
        macAddress: String,
        blocked: Boolean,
    ): RouterOperationResult
}

/** Used until a real, authenticated, model-tested adapter is available. */
object UnsupportedRouterAdapter : RouterAdapter {
    override val id = "unsupported"
    override val displayName = "No se detectó un adaptador compatible"
    override val capabilities = RouterCapabilities()
    override val compatibility: RouterCompatibility? = null

    override suspend fun readDeviceObservations(): Result<List<DeviceObservation>> =
        Result.failure(UnsupportedOperationException("El router no ofrece una integración probada."))

    override suspend fun setDeviceBlocked(
        session: RouterSession,
        macAddress: String,
        blocked: Boolean,
    ) = RouterOperationResult(
        status = OperationStatus.UNSUPPORTED,
        message = "El bloqueo no está disponible para este router.",
    )
}
