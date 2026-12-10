package com.maykel.routermac.blocking

import com.maykel.routermac.network.DeviceObservation
import com.maykel.routermac.router.DeviceAccessState
import com.maykel.routermac.router.OperationStatus
import com.maykel.routermac.router.RouterAdapter
import com.maykel.routermac.router.RouterCapabilities
import com.maykel.routermac.router.RouterOperationResult
import com.maykel.routermac.router.RouterSession
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class BlockingManagerTest {
    @Test
    fun neverReturnsConfirmedWhenAdapterReportsTheWrongState() {
        val adapter = FakeAdapter(
            RouterOperationResult(OperationStatus.CONFIRMED, DeviceAccessState.ALLOWED, "response received"),
        )

        val result = runSuspend {
            BlockingManager().setBlocked(
                adapter = adapter,
                session = RouterSession(authenticated = true),
                macAddress = "AA:BB:CC:DD:EE:FF",
                blocked = true,
                userConfirmed = true,
            )
        }

        assertEquals(OperationStatus.UNCONFIRMED, result.status)
        assertEquals(DeviceAccessState.UNKNOWN, result.resultingState)
    }

    @Test
    fun requiresExplicitConfirmation() {
        val result = runSuspend {
            BlockingManager().setBlocked(
                adapter = FakeAdapter(RouterOperationResult(OperationStatus.CONFIRMED, DeviceAccessState.BLOCKED, "ok")),
                session = RouterSession(authenticated = true),
                macAddress = "AA:BB:CC:DD:EE:FF",
                blocked = true,
                userConfirmed = false,
            )
        }

        assertEquals(OperationStatus.CONFIRMATION_REQUIRED, result.status)
    }

    @Test
    fun requiresAuthenticatedRouterSession() {
        val result = runSuspend {
            BlockingManager().setBlocked(
                adapter = FakeAdapter(RouterOperationResult(OperationStatus.CONFIRMED, DeviceAccessState.BLOCKED, "ok")),
                session = RouterSession(authenticated = false),
                macAddress = "AA:BB:CC:DD:EE:FF",
                blocked = true,
                userConfirmed = true,
            )
        }

        assertEquals(OperationStatus.AUTHENTICATION_REQUIRED, result.status)
    }

    private class FakeAdapter(private val result: RouterOperationResult) : RouterAdapter {
        override val id = "test"
        override val displayName = "Test router"
        override val capabilities = RouterCapabilities(canBlockDevices = true, canUnblockDevices = true)
        override val compatibility = null

        override suspend fun readDeviceObservations(): Result<List<DeviceObservation>> = Result.success(emptyList())

        override suspend fun setDeviceBlocked(
            session: RouterSession,
            macAddress: String,
            blocked: Boolean,
        ): RouterOperationResult = result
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
