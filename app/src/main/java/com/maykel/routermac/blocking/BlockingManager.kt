package com.maykel.routermac.blocking

import com.maykel.routermac.router.DeviceAccessState
import com.maykel.routermac.router.OperationStatus
import com.maykel.routermac.router.RouterAdapter
import com.maykel.routermac.router.RouterOperationResult
import com.maykel.routermac.router.RouterSession

class BlockingManager {
    suspend fun setBlocked(
        adapter: RouterAdapter,
        session: RouterSession,
        macAddress: String,
        blocked: Boolean,
        userConfirmed: Boolean,
    ): RouterOperationResult {
        if (!MAC_PATTERN.matches(macAddress.uppercase())) {
            return RouterOperationResult(OperationStatus.FAILED, message = "La dirección MAC no es válida.")
        }
        if (!session.authenticated) {
            return RouterOperationResult(
                OperationStatus.AUTHENTICATION_REQUIRED,
                message = "Autentícate con el router antes de realizar cambios.",
            )
        }
        if (!userConfirmed) {
            return RouterOperationResult(
                OperationStatus.CONFIRMATION_REQUIRED,
                message = "Confirma el dispositivo y la operación para continuar.",
            )
        }

        val capabilityAvailable = if (blocked) {
            adapter.capabilities.canBlockDevices
        } else {
            adapter.capabilities.canUnblockDevices
        }
        if (!capabilityAvailable) {
            return RouterOperationResult(
                OperationStatus.UNSUPPORTED,
                message = "${adapter.displayName} no declara esta operación como compatible.",
            )
        }

        val result = runCatching {
            adapter.setDeviceBlocked(session, macAddress.uppercase(), blocked)
        }.getOrElse {
            return RouterOperationResult(OperationStatus.FAILED, message = "Falló la comunicación con el router.")
        }

        val expected = if (blocked) DeviceAccessState.BLOCKED else DeviceAccessState.ALLOWED
        return if (result.status == OperationStatus.CONFIRMED && result.resultingState != expected) {
            result.copy(
                status = OperationStatus.UNCONFIRMED,
                resultingState = DeviceAccessState.UNKNOWN,
                message = "El router no confirmó el estado solicitado.",
            )
        } else {
            result
        }
    }

    companion object {
        private val MAC_PATTERN = Regex("^[0-9A-F]{2}(:[0-9A-F]{2}){5}$")
    }
}
