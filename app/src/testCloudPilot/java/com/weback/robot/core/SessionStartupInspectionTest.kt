package com.weback.robot.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.PersistedSessionRecord
import com.weback.robot.domain.model.SessionState
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.protocol.auth.AuthGateway
import com.weback.robot.security.TokenClearResult
import com.weback.robot.security.TokenLoadResult
import com.weback.robot.security.TokenSaveResult
import com.weback.robot.security.TokenStore
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SessionStartupInspectionTest {
    private class HeldStore : TokenStore {
        var loads = 0
        var clears = 0
        val response = CompletableDeferred<TokenLoadResult>()
        var clearResult: TokenClearResult = TokenClearResult.Success
        override suspend fun load(): TokenLoadResult {
            loads++
            return response.await()
        }
        override suspend fun clear(): TokenClearResult {
            clears++
            return clearResult
        }
        override suspend fun save(record: PersistedSessionRecord) = error("Unexpected credential save")
    }

    private val retained = TokenLoadResult.Loaded(PersistedSessionRecord(
        "opaque-fixture", "https://api.invalid", "wss://events.invalid", "test",
        3600L, 1000L, 1000L, 0L, "fixture-boot", "fixture-account"
    ))

    @Test fun startupInspectsRetainedRecordOnceBeforeEitherOwnerIsResolved() = runTest {
        val store = HeldStore()
        val resolved = mutableListOf<AppContainerDependency>()
        val container = DefaultPilotContainer(
            context = ApplicationProvider.getApplicationContext<Context>(),
            tokenStoreOverride = store,
            dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
            dependencyResolutionObserver = resolved::add
        )
        container.use {
            testScheduler.runCurrent()
            assertEquals("Storage loads before opening any cloud workflow", 1, store.loads)
            assertTrue(resolved.isEmpty())
            store.response.complete(retained)
            testScheduler.runCurrent()
            assertEquals(1, store.clears)
            assertTrue(resolved.isEmpty())
            val ordinary = container.sessionCoordinator
            val restricted = container.pilotSessionController
            testScheduler.runCurrent()
            for (state in listOf(ordinary.sessionState.value, restricted.sessionState.value)) {
                assertEquals(AuthFailureReason.TokenExpiredOrRevoked,
                    (state as? SessionState.ReauthenticationRequired)?.reason)
            }
            assertEquals(PilotModeState.OfflineDefault, restricted.pilotModeState.value)
            assertFalse(container.pilotAuthorizationGate.isAuthorized)
            assertEquals(1, store.loads)
            assertEquals(1, store.clears)
        }
    }

    @Test fun signInCannotPassAnOutstandingLoadOrFailedStorageCleanup() = runTest {
        val store = HeldStore()
        var sends = 0
        val gateway = object : AuthGateway {
            override suspend fun signIn(credentials: AuthCredentials): AuthResult {
                sends++
                return AuthResult.Failure(AuthFailureReason.TokenExpiredOrRevoked, "fixture")
            }
        }
        DefaultPilotContainer(
            context = ApplicationProvider.getApplicationContext<Context>(),
            dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
            tokenStoreOverride = store, authGatewayOverride = gateway
        ).use { container ->
            val request = async { container.sessionCoordinator.signIn(AuthCredentials("+1", "test", charArrayOf('x'))) }
            testScheduler.runCurrent()
            assertEquals(0, sends)
            assertFalse(request.isCompleted)
            store.clearResult = TokenClearResult.Failure("fixture")
            store.response.complete(retained)
            testScheduler.runCurrent()
            assertEquals(AuthFailureReason.StorageFailure, (request.await() as AuthResult.Failure).reason)
            assertEquals(0, sends)
            store.clearResult = TokenClearResult.Success
            val retry = container.sessionCoordinator.signIn(AuthCredentials("+1", "test", charArrayOf('y')))
            assertEquals(1, sends)
            assertEquals(AuthFailureReason.TokenExpiredOrRevoked, (retry as AuthResult.Failure).reason)
            assertEquals(1, store.loads)
        }
    }
}
