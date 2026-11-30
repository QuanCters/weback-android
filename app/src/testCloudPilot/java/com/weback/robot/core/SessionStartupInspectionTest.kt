package com.weback.robot.core

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import android.content.ContextWrapper
import com.weback.robot.app.session.SessionCoordinator
import com.weback.robot.app.session.SessionStartupInspection
import com.weback.robot.security.InMemoryJcaAeadCipherProvider
import com.weback.robot.security.KeystoreAeadTokenStore
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TemporaryFolder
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
    @get:Rule val temporary = TemporaryFolder()

    @Test fun normalStartupRequiresReauthenticationAfterLosingThePriorProcessKey() = runBlocking {
        val directory = temporary.newFolder("no-backup")
        val context = object : ContextWrapper(ApplicationProvider.getApplicationContext<Context>()) {
            override fun getNoBackupFilesDir(): File = directory
        }
        val sessionDir = File(directory, "auth_session_store")
        val writer = KeystoreAeadTokenStore(sessionDir, InMemoryJcaAeadCipherProvider())
        val record = retained.record.copy(issuedAtEpochMs = 1700000000000L, lastSeenEpochMs = 1700000000000L)
        assertEquals(TokenSaveResult.Success, writer.save(record))
        val artifact = File(sessionDir, KeystoreAeadTokenStore.SESSION_FILE_NAME)
        assertTrue(artifact.isFile)
        assertTrue(writer.load() is TokenLoadResult.Loaded)

        VariantAppContainerFactory.create(context).use { app ->
            val pilot = app as PilotAppContainer
            val ordinary = withTimeout(10000L) {
                pilot.sessionCoordinator.sessionState.first { it is SessionState.ReauthenticationRequired }
            } as SessionState.ReauthenticationRequired
            val restricted = withTimeout(10000L) {
                pilot.pilotSessionController.sessionState.first { it is SessionState.ReauthenticationRequired }
            } as SessionState.ReauthenticationRequired
            assertEquals(AuthFailureReason.StorageFailure, ordinary.reason)
            assertEquals(AuthFailureReason.StorageFailure, restricted.reason)
            assertFalse(artifact.exists())
            assertFalse(pilot.pilotAuthorizationGate.isAuthorized)
            assertEquals(PilotModeState.OfflineDefault, pilot.pilotSessionController.pilotModeState.value)
        }
    }

    @Test fun concurrentOwnersCannotDispatchBeforeTheSameRetainedRecordIsCleared() = runTest {
        val store = HeldStore()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val inspection = SessionStartupInspection(store, backgroundScope, dispatcher)
        val sends = mutableListOf<String>()
        fun coordinator(owner: String): SessionCoordinator {
            val gateway = object : AuthGateway {
                override suspend fun signIn(credentials: AuthCredentials): AuthResult {
                    assertEquals("Cleanup must precede each gateway", 1, store.clears)
                    sends += owner
                    return AuthResult.Failure(AuthFailureReason.TokenExpiredOrRevoked, "fixture")
                }
            }
            return SessionCoordinator(gateway, inspection, BootSessionTimeProvider { BootTimeSnapshot("fixture", 0L, 1L) })
        }
        val requests = listOf("ordinary", "restricted").map { owner ->
            val coordinator = coordinator(owner)
            async { coordinator.signIn(AuthCredentials("+1", owner, charArrayOf('x'))) }
        }
        testScheduler.runCurrent()
        assertEquals(1, store.loads)
        assertTrue(sends.isEmpty())
        assertTrue(requests.none { it.isCompleted })
        store.response.complete(retained)
        testScheduler.runCurrent()
        assertEquals(listOf("ordinary", "restricted"), sends.sorted())
        assertEquals(1, store.clears)
        requests.forEach { assertTrue(it.await() is AuthResult.Failure) }
    }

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
