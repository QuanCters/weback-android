package com.weback.robot.core

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ActivityScenario
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.PersistedSessionRecord
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.model.LogoutResult
import com.weback.robot.domain.model.SessionState
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.protocol.auth.AuthGateway
import com.weback.robot.protocol.auth.OkHttpAuthGateway
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.UriValidator
import java.net.InetAddress
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import com.weback.robot.security.TokenClearResult
import com.weback.robot.security.TokenLoadResult
import com.weback.robot.security.TokenSaveResult
import com.weback.robot.security.TokenStore
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlin.coroutines.CoroutineContext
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

    private fun coordinator(store: TokenStore, onSend: () -> Unit = {}): SessionCoordinator =
        SessionCoordinator(object : AuthGateway {
            override suspend fun signIn(credentials: AuthCredentials): AuthResult {
                onSend()
                return AuthResult.Failure(AuthFailureReason.ChallengeRequired, "fixture")
            }
        }, store, BootSessionTimeProvider { BootTimeSnapshot("fixture", 0L, 1L) })

    @Test fun aWaitingSubmissionObservesStartupBeforeAdvancingItsEpoch() = runTest {
        val store = HeldStore()
        val owner = coordinator(SessionStartupInspection(store, backgroundScope, StandardTestDispatcher(testScheduler)))
        val initial = owner.currentEpoch()
        val states = mutableListOf<SessionState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { owner.sessionState.collect(states::add) }
        val login = async { owner.signIn(AuthCredentials("+1", "test", charArrayOf('x'))) }
        testScheduler.runCurrent()
        try {
            assertEquals(initial, owner.currentEpoch())
            assertEquals(SessionState.SignedOut, owner.sessionState.value)
        } finally {
            store.response.complete(retained)
        }
        login.await()
        val required = SessionState.ReauthenticationRequired(AuthFailureReason.TokenExpiredOrRevoked, initial)
        assertTrue("Apply retained state before admission: $states", required in states &&
            states.indexOf(required) < states.indexOf(SessionState.Authenticating))
    }

    @Test fun cancellingAWaitingSubmissionWipesItBeforeStorageResumes() = runTest {
        val store = HeldStore()
        var sends = 0
        val owner = coordinator(SessionStartupInspection(store, backgroundScope, StandardTestDispatcher(testScheduler))) { sends++ }
        val credentials = AuthCredentials("+1", "test", charArrayOf('x'))
        val login = async { owner.signIn(credentials) }
        testScheduler.runCurrent()
        login.cancel()
        testScheduler.runCurrent()
        try {
            assertTrue("Secret still held after caller cancellation", credentials.copySecretChars().all { it == '\u0000' })
            assertTrue(login.isCompleted)
        } finally {
            store.response.complete(retained)
        }
        testScheduler.runCurrent()
        assertEquals(1, store.clears)
        assertEquals(0, sends)
    }

    @Test fun aWaitingSubmissionCannotRetryATransientCleanupFailure() = runTest {
        val store = HeldStore().apply { failFirstClear = true }
        var sends = 0
        val owner = coordinator(SessionStartupInspection(store, backgroundScope, StandardTestDispatcher(testScheduler))) { sends++ }
        val login = async { owner.signIn(AuthCredentials("+1", "test", charArrayOf('x'))) }
        testScheduler.runCurrent()
        store.response.complete(retained)
        assertEquals(AuthFailureReason.StorageFailure, (login.await() as AuthResult.Failure).reason)
        assertEquals(1, store.clears)
        assertEquals(0, sends)
        val retry = owner.signIn(AuthCredentials("+1", "test", charArrayOf('y')))
        assertEquals(AuthFailureReason.ChallengeRequired, (retry as AuthResult.Failure).reason)
        assertEquals(1, sends)
        assertEquals(2, store.clears)
    }

    @Test fun failedObservationBetweenRegistrationAndAdmissionRequiresFreshLogin() = runTest {
        val store = HeldStore().apply { failFirstClear = true }
        var sends = 0
        val shared = SessionStartupInspection(store, backgroundScope, StandardTestDispatcher(testScheduler))
        val owner = coordinator(shared) { sends++ }
        val first = owner.signInWithEpoch(credentials("test")) {
            store.response.complete(retained)
            testScheduler.runCurrent()
            assertEquals(AuthFailureReason.StorageFailure,
                (owner.sessionState.value as SessionState.ReauthenticationRequired).reason)
        }
        assertEquals(AuthFailureReason.StorageFailure, (first.result as AuthResult.Failure).reason)
        assertEquals(1, store.clears)
        assertEquals(0, sends)
        val retry = owner.signIn(credentials("test"))
        assertEquals(AuthFailureReason.ChallengeRequired, (retry as AuthResult.Failure).reason)
        assertEquals(2, store.clears)
        assertEquals(1, sends)
    }

    private class PausedCaller : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { queue.addLast(block) }
        fun resume() {
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }
    }

    private fun credentials(name: String) = AuthCredentials("+1", name, charArrayOf('x'))

    private fun signingOwner(store: TokenStore, sent: MutableList<String>, beforeReply: suspend () -> Unit = {}) =
        SessionCoordinator(object : AuthGateway {
            override suspend fun signIn(credentials: AuthCredentials): AuthResult {
                sent += credentials.account
                beforeReply()
                return AuthResult.Success(SessionCredentials(
                    credentials.account, "https://api.invalid", "wss://events.invalid", "fixture", 3600L, 0L
                ))
            }
        }, store, BootSessionTimeProvider { BootTimeSnapshot("fixture", 0L, 1000L) })

    @Test fun olderWaitingAccountCannotDisplaceNewerCommittedSubmission() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val sent = mutableListOf<String>()
        val owner = signingOwner(shared, sent)
        val held = PausedCaller()
        val first = async(held, start = CoroutineStart.UNDISPATCHED) { owner.signIn(credentials("first")) }
        disk.start.complete(TokenLoadResult.Empty)
        testScheduler.runCurrent()
        assertTrue(owner.signIn(credentials("second")) is AuthResult.Success)
        held.resume()
        assertTrue(first.await() is AuthResult.Failure)
        assertEquals(listOf("second"), sent)
        assertEquals("second", disk.record?.jwtToken)
    }

    @Test fun delayedLogoutPreservesOtherCoordinatorsNewRecord() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val ordinary = signingOwner(shared, mutableListOf())
        val restricted = signingOwner(shared, mutableListOf())
        val held = PausedCaller()
        val logout = async(held, start = CoroutineStart.UNDISPATCHED) { ordinary.signOut() }
        disk.start.complete(TokenLoadResult.Empty)
        testScheduler.runCurrent()
        assertTrue(restricted.signIn(credentials("new")) is AuthResult.Success)
        held.resume()
        assertEquals(LogoutResult.DurableSuccess, logout.await())
        assertEquals("new", disk.record?.jwtToken)
        assertEquals(0, disk.clears)
    }

    @Test fun failedClearBlocksOtherOwnerUntilFreshCleanupSucceeds() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val ordinary = signingOwner(shared, mutableListOf())
        val sent = mutableListOf<String>()
        val restricted = signingOwner(shared, sent)
        disk.start.complete(TokenLoadResult.Empty)
        testScheduler.runCurrent()
        disk.clearFails = true
        assertTrue(ordinary.signOut() is LogoutResult.IncompleteStorageClear)
        assertEquals(AuthFailureReason.StorageFailure,
            (restricted.signIn(credentials("blocked")) as AuthResult.Failure).reason)
        assertTrue(sent.isEmpty())
        disk.clearFails = false
        assertTrue(restricted.signIn(credentials("recovered")) is AuthResult.Success)
        assertEquals(listOf("recovered"), sent)
        assertEquals("recovered", disk.record?.jwtToken)
    }

    @Test fun delayedAuthenticationCannotOverwriteANewerOwnersCommit() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val reply = CompletableDeferred<Unit>()
        val ordinary = signingOwner(shared, mutableListOf()) { reply.await() }
        val restricted = signingOwner(shared, mutableListOf())
        disk.start.complete(TokenLoadResult.Empty)
        testScheduler.runCurrent()
        val old = async(start = CoroutineStart.UNDISPATCHED) { ordinary.signIn(credentials("old")) }
        assertTrue(restricted.signIn(credentials("new")) is AuthResult.Success)
        reply.complete(Unit)
        assertTrue(old.await() is AuthResult.Failure)
        assertEquals("new", disk.record?.jwtToken)
    }

    @Test fun newerChallengeSupersedesOlderSuccessfulReplyAcrossOwners() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val reply = CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val ordinary = signingOwner(shared, sent) { reply.await() }
        val restricted = coordinator(shared) { sent += "new" }
        disk.start.complete(TokenLoadResult.Empty)
        testScheduler.runCurrent()
        val old = async(start = CoroutineStart.UNDISPATCHED) { ordinary.signIn(credentials("old")) }
        assertEquals(AuthFailureReason.ChallengeRequired,
            (restricted.signIn(credentials("new")) as AuthResult.Failure).reason)
        reply.complete(Unit)
        assertTrue(old.await() is AuthResult.Failure)
        assertEquals(null, disk.record)
        assertFalse(ordinary.sessionState.value is SessionState.Authenticated)
        assertEquals(listOf("old", "new"), sent)
    }

    @Test fun registeredStartupWaiterPreservesChallengeAfterFreshSubmission() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        var sends = 0
        val owner = coordinator(shared) { sends++ }
        val first = async(start = CoroutineStart.UNDISPATCHED) { owner.signIn(credentials("same")) }
        val held = PausedCaller()
        val waiter = async(held, start = CoroutineStart.UNDISPATCHED) { owner.signIn(credentials("same")) }
        disk.start.complete(TokenLoadResult.Empty)
        assertEquals(AuthFailureReason.ChallengeRequired, (first.await() as AuthResult.Failure).reason)
        assertEquals(AuthFailureReason.ChallengeRequired, (owner.signIn(credentials("fresh")) as AuthResult.Failure).reason)
        held.resume()
        assertEquals(AuthFailureReason.ChallengeRequired, (waiter.await() as AuthResult.Failure).reason)
        assertEquals(2, sends)
        assertEquals(null, disk.record)
    }

    @Test fun startupWaiterJoinsItsOutstandingChallengeAfterReplacement() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val release = CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val gateway = object : AuthGateway {
            override suspend fun signIn(credentials: AuthCredentials): AuthResult {
                sent += credentials.account
                if (credentials.account == "first") release.await()
                return AuthResult.Failure(AuthFailureReason.ChallengeRequired, "fixture")
            }
        }
        val owner = SessionCoordinator(gateway, shared, BootSessionTimeProvider { BootTimeSnapshot("fixture", 0, 1000) })
        val first = async(start = CoroutineStart.UNDISPATCHED) { owner.signIn(credentials("first")) }
        val held = PausedCaller()
        val waiter = async(held, start = CoroutineStart.UNDISPATCHED) { owner.signIn(credentials("first")) }
        disk.start.complete(TokenLoadResult.Empty)
        testScheduler.runCurrent()
        assertEquals(listOf("first"), sent)
        assertEquals(AuthFailureReason.ChallengeRequired, (owner.signIn(credentials("second")) as AuthResult.Failure).reason)
        held.resume()
        release.complete(Unit)
        assertEquals(AuthFailureReason.ChallengeRequired, (first.await() as AuthResult.Failure).reason)
        held.resume()
        assertEquals(AuthFailureReason.ChallengeRequired, (waiter.await() as AuthResult.Failure).reason)
        assertEquals(listOf("first", "second"), sent)
    }

    @Test fun delayedJoinCannotDeliverSuccessAfterTheOtherOwnerReplacesTheRecord() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val sent = mutableListOf<String>()
        val firstOwner = signingOwner(shared, sent)
        val secondOwner = signingOwner(shared, sent)
        val first = async(start = CoroutineStart.UNDISPATCHED) { firstOwner.signIn(credentials("A")) }
        val held = PausedCaller()
        val join = async(held, start = CoroutineStart.UNDISPATCHED) { firstOwner.signIn(credentials("A")) }
        disk.start.complete(TokenLoadResult.Empty)
        assertTrue(first.await() is AuthResult.Success)
        assertTrue(secondOwner.signIn(credentials("B")) is AuthResult.Success)
        held.resume()
        val outcome = join.await()
        assertTrue("Superseded waiter returned a durable result", outcome is AuthResult.Failure)
        assertEquals(AuthFailureReason.TokenExpiredOrRevoked, (outcome as AuthResult.Failure).reason)
        assertEquals("B", disk.record?.jwtToken)
        assertEquals(listOf("A", "B"), sent)
    }

    @Test fun supersededWriteReportsRevocationWhileNewerRecordRemainsReadable() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val release = CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val older = signingOwner(shared, sent) { release.await() }
        val newer = signingOwner(shared, sent)
        disk.start.complete(TokenLoadResult.Empty)
        testScheduler.runCurrent()
        val delayed = async(start = CoroutineStart.UNDISPATCHED) { older.signIn(credentials("older")) }
        assertTrue(newer.signIn(credentials("newer")) is AuthResult.Success)
        release.complete(Unit)
        assertEquals(AuthFailureReason.TokenExpiredOrRevoked, (delayed.await() as AuthResult.Failure).reason)
        assertEquals("newer", disk.record?.jwtToken)
        assertEquals(listOf("older", "newer"), sent)
    }

    @Test fun delayedSameAccountWaiterReusesTheCompletedSubmission() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val sent = mutableListOf<String>()
        val owner = signingOwner(shared, sent)
        val first = async(start = CoroutineStart.UNDISPATCHED) { owner.signIn(credentials("same")) }
        val held = PausedCaller()
        val second = async(held, start = CoroutineStart.UNDISPATCHED) { owner.signIn(credentials("same")) }
        disk.start.complete(TokenLoadResult.Empty)
        assertTrue(first.await() is AuthResult.Success)
        val epoch = owner.currentEpoch()
        held.resume()
        assertTrue(second.await() is AuthResult.Success)
        assertEquals(epoch, owner.currentEpoch())
        assertEquals(listOf("same"), sent)
        assertEquals(0, disk.clears)
    }

    @Test fun delayedSameAccountWaiterCannotReturnDurableSuccessAfterLogout() = runTest {
        val disk = RecordingStore()
        val shared = SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler))
        val reply = CompletableDeferred<Unit>()
        val sent = mutableListOf<String>()
        val owner = signingOwner(shared, sent) { reply.await() }
        disk.start.complete(TokenLoadResult.Empty)
        testScheduler.runCurrent()
        val first = async(start = CoroutineStart.UNDISPATCHED) { owner.signIn(credentials("same")) }
        val held = PausedCaller()
        val second = async(held, start = CoroutineStart.UNDISPATCHED) { owner.signIn(credentials("same")) }
        reply.complete(Unit)
        assertTrue(first.await() is AuthResult.Success)
        assertEquals(LogoutResult.DurableSuccess, owner.signOut())
        held.resume()
        assertTrue(second.await() is AuthResult.Failure)
        assertEquals(SessionState.SignedOut, owner.sessionState.value)
        assertEquals(listOf("same"), sent)
        assertEquals(null, disk.record)
    }

    @Test fun publicRestoreReturnsTheConsumedStartupResult() = runTest {
        var diskRecord: TokenLoadResult = retained
        val disk = object : TokenStore {
            override suspend fun load() = diskRecord
            override suspend fun clear(): TokenClearResult {
                diskRecord = TokenLoadResult.Empty
                return TokenClearResult.Success
            }
            override suspend fun save(record: PersistedSessionRecord) = error("Unexpected credential write")
        }
        val owner = coordinator(SessionStartupInspection(disk, backgroundScope, StandardTestDispatcher(testScheduler)))
        testScheduler.runCurrent()
        assertEquals(TokenLoadResult.Empty, diskRecord)
        val restored = owner.restoreSession() as? SessionState.ReauthenticationRequired
        assertEquals(AuthFailureReason.TokenExpiredOrRevoked, restored?.reason)
    }

    @Test fun closingRestrictedControllerDoesNotCancelOrdinaryStartupInspection() = runTest {
        val disk = HeldStore()
        var sends = 0
        val gateway = object : AuthGateway {
            override suspend fun signIn(credentials: AuthCredentials): AuthResult {
                sends++
                return AuthResult.Failure(AuthFailureReason.ChallengeRequired, "fixture")
            }
        }
        DefaultPilotContainer(
            context = ApplicationProvider.getApplicationContext<Context>(),
            dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(testScheduler)),
            tokenStoreOverride = disk, authGatewayOverride = gateway
        ).use { container ->
            val ordinary = container.sessionCoordinator
            testScheduler.runCurrent()
            assertEquals(1, disk.loads)
            container.pilotSessionController.close()
            disk.response.complete(retained)
            testScheduler.runCurrent()
            assertEquals(AuthFailureReason.TokenExpiredOrRevoked,
                (ordinary.sessionState.value as? SessionState.ReauthenticationRequired)?.reason)
            val result = ordinary.signIn(credentials("ordinary"))
            assertEquals(AuthFailureReason.ChallengeRequired, (result as AuthResult.Failure).reason)
            assertEquals(1, sends)
            assertEquals(1, disk.clears)
        }
    }

    @Test fun aClearFailureDuringLoginPreparationPreventsHttpAdmission() = runTest {
        val disk = RecordingStore()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val shared = SessionStartupInspection(disk, backgroundScope, dispatcher)
        disk.start.complete(TokenLoadResult.Empty)
        testScheduler.runCurrent()
        val ordinary = coordinator(shared)
        val prepared = CompletableDeferred<Unit>()
        val admit = CompletableDeferred<Unit>()
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val port = server.port
            val origin = UriValidator.NormalizedOrigin("http", "127.0.0.1", port)
            val auth = OkHttpAuthGateway(
                RegionEndpointRouter(globalOverrideUrl = "http://127.0.0.1:$port/prod/oauth"),
                TestLoopbackTrustPolicy(setOf(origin)),
                authClock = AuthMonotonicClock { 1_000L },
                dispatchers = TestDispatcherProvider(dispatcher)
            )
            val heldGateway = object : AuthGateway {
                override suspend fun signIn(credentials: AuthCredentials): AuthResult {
                    prepared.complete(Unit)
                    admit.await()
                    return auth.signIn(credentials)
                }
            }
            val restricted = SessionCoordinator(heldGateway, shared,
                BootSessionTimeProvider { BootTimeSnapshot("fixture", 1_000L, 10_000L) })
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setResponseCode(401))
            val first = async { restricted.signIn(credentials("old")) }
            prepared.await()
            disk.clearFails = true
            assertTrue(ordinary.signOut() is LogoutResult.IncompleteStorageClear)
            admit.complete(Unit)
            val denied = first.await()
            assertTrue(denied is AuthResult.Failure)
            assertEquals(AuthFailureReason.StorageFailure, (denied as AuthResult.Failure).reason)
            assertEquals(0, server.requestCount)
            disk.clearFails = false
            assertTrue(restricted.signIn(credentials("retry")) is AuthResult.Failure)
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    private class RecordingStore : TokenStore {
        val start = CompletableDeferred<TokenLoadResult>()
        var record: PersistedSessionRecord? = null
        var clears = 0
        var clearFails = false
        override suspend fun load() = start.await()
        override suspend fun save(record: PersistedSessionRecord): TokenSaveResult {
            this.record = record
            return TokenSaveResult.Success
        }
        override suspend fun clear(): TokenClearResult {
            clears++
            if (clearFails) return TokenClearResult.Failure("fixture")
            record = null
            return TokenClearResult.Success
        }
    }

    private class HeldStore : TokenStore {
        var failFirstClear = false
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
            if (failFirstClear && clears == 1) return TokenClearResult.Failure("fixture")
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class HeldStartupActivityTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun dashboardResumeAndCompositionLeaveRestrictedProvidersUnopened() = runTest {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val read = CompletableDeferred<TokenLoadResult>()
        val store = object : TokenStore {
            override suspend fun load() = read.await()
            override suspend fun clear() = TokenClearResult.Success
            override suspend fun save(record: PersistedSessionRecord) = error("Unexpected startup write")
        }
        val container = DefaultPilotContainer(context = app, tokenStoreOverride = store,
            dispatcherProvider = TestDispatcherProvider(StandardTestDispatcher(testScheduler)))
        val providers = listOf("restrictedPilotAuth", "restrictedPilotInventory", "pilotWsDelegate", "pilotHttpClient")
        fun opened() = providers.filter { name ->
            val field = container.javaClass.getDeclaredField(name + "\$delegate").apply { isAccessible = true }
            (field.get(container) as Lazy<*>).isInitialized()
        }
        app.replaceContainerForTesting(container)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitForIdle()
                compose.onNodeWithTag("simulator_badge").assertIsDisplayed()
                assertEquals(emptyList<String>(), opened())
                read.complete(TokenLoadResult.Empty)
                testScheduler.runCurrent()
                compose.waitForIdle()
                assertEquals(emptyList<String>(), opened())
                assertFalse(container.pilotAuthorizationGate.isAuthorized)
                assertEquals(PilotModeState.OfflineDefault, container.pilotSessionController.pilotModeState.value)
                assertEquals(providers, opened())
            }
        } finally {
            read.complete(TokenLoadResult.Empty)
            testScheduler.runCurrent()
            container.close()
        }
    }
}
