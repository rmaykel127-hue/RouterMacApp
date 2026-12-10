package com.maykel.routermac.router

import com.maykel.routermac.network.DeviceRecord

data class RouterCapabilities(
    val canListAssociatedDevices: Boolean = false,
    val canBlockDevices: Boolean = false,
    val canUnblockDevices: Boolean = false,
    val supportsHttps: Boolean = false,
    val canListLanDevices: Boolean = false,
    val canListDhcpLeases: Boolean = false,
    val canReadWlanInformation: Boolean = false,
    val canReadMacFilter: Boolean = false,
    val canModifyMacFilter: Boolean = false,
)

data class RouterSession(val authenticated: Boolean)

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

    suspend fun listAssociatedDevices(): Result<List<DeviceRecord>>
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

    override suspend fun listAssociatedDevices(): Result<List<DeviceRecord>> =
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
