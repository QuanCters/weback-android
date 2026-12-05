package com.weback.robot.app.session

import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.protocol.auth.AuthGateway
import com.weback.robot.protocol.inventory.DeviceInventoryGateway
import com.weback.robot.protocol.inventory.InventoryFetchResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.BootSessionTimeProvider
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.model.LogoutResult
import com.weback.robot.domain.model.PersistedSessionRecord
import com.weback.robot.domain.model.SessionState
import com.weback.robot.protocol.auth.OkHttpAuthGateway
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.security.OkHttpSecurityGuard
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.TokenClearResult
import com.weback.robot.security.TokenLoadResult
import com.weback.robot.security.TokenSaveResult
import com.weback.robot.security.TokenStore
import com.weback.robot.security.UriValidator
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionLogoutHttpTest {
    @Test fun ordinaryLogoutCancelsOnlyItsHeldLoginBeforeTheServerReplies() = runBlocking {
        val received = CountDownLatch(2)
        val release = CountDownLatch(1)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                received.countDown()
                if (!release.await(10, TimeUnit.SECONDS)) return MockResponse().setResponseCode(504)
                return if (request.path == "/unrelated") MockResponse().setBody("ok")
                else MockResponse().setResponseCode(401)
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val baseUrl = "http://127.0.0.1:${server.port}"
            val origin = UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port)
            val trust = TestLoopbackTrustPolicy(setOf(origin))
            val loginCall = AtomicReference<Call>()
            val client = OkHttpSecurityGuard.buildHardenedClient(trust).newBuilder()
                .eventListener(object : EventListener() {
                    override fun callStart(call: Call) {
                        if (call.request().url.encodedPath == "/prod/oauth") loginCall.set(call)
                    }
                }).build()
            val auth = OkHttpAuthGateway(RegionEndpointRouter(globalOverrideUrl = "$baseUrl/prod/oauth"),
                trust, authClock = AuthMonotonicClock { 1_000L }, client = client)
            val store = RecordingStore()
            val session = SessionCoordinator(auth, store,
                BootSessionTimeProvider { BootTimeSnapshot("fixture", 1_000L, 10_000L) })
            val otherCall = client.newCall(Request.Builder().url("$baseUrl/unrelated").build())
            val other = async(Dispatchers.IO) { otherCall.execute().use { it.body?.string() } }
            val login = async(Dispatchers.IO) {
                session.signIn(AuthCredentials("+1", "fixture@example.invalid", "fixture".toCharArray()))
            }
            try {
                assertTrue("Both held requests reached loopback", received.await(5, TimeUnit.SECONDS))
                val owned = requireNotNull(loginCall.get())
                assertFalse(owned.isCanceled())
                assertEquals(LogoutResult.DurableSuccess, session.signOut())
                assertEquals(SessionState.SignedOut, session.sessionState.value)
                assertTrue("Logout must cancel its held HTTP call before any response", owned.isCanceled())
                assertFalse("Unrelated HTTP call was cancelled", otherCall.isCanceled())
            } finally {
                release.countDown()
            }
            assertTrue(login.await() is AuthResult.Failure)
            assertEquals("ok", other.await())
            assertEquals(2, server.requestCount)
            assertEquals(1, store.clears.get())
            assertEquals(0, store.saves.get())
        } finally {
            release.countDown()
            server.shutdown()
        }
    }

    @Test fun replacingAccountRetiresOldCallEvenWithNoEpochListeners() = runBlocking {
        val arrived = CountDownLatch(1)
        val release = CountDownLatch(1)
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val base = "http://127.0.0.1:${server.port}"
        val ws = "ws://127.0.0.1:${server.port}"
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.body.readUtf8().contains("first@example.invalid")) {
                    arrived.countDown()
                    release.await(10, TimeUnit.SECONDS)
                    return MockResponse().setResponseCode(401)
                }
                return MockResponse().setBody("""{"code":1,"data":{"api_url":"$base/api","wss_url":"$ws/ws","region_name":"us","jwt_token":"fixture","expired_time":3600}}""")
            }
        }
        try {
            val trust = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
                UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)))
            val firstCall = AtomicReference<Call>()
            val client = OkHttpSecurityGuard.buildHardenedClient(trust).newBuilder()
                .eventListener(object : EventListener() {
                    override fun callStart(call: Call) { firstCall.compareAndSet(null, call) }
                }).build()
            val auth = OkHttpAuthGateway(RegionEndpointRouter(globalOverrideUrl = "$base/prod/oauth"),
                trust, authClock = AuthMonotonicClock { 1_000L }, client = client)
            val store = RecordingStore()
            val session = SessionCoordinator(auth, store,
                BootSessionTimeProvider { BootTimeSnapshot("fixture", 1_000L, 10_000L) })
            fun credentials(account: String) = AuthCredentials("+1", "$account@example.invalid", "fixture".toCharArray())
            val first = async(Dispatchers.IO) { session.signIn(credentials("first")) }
            try {
                assertTrue(arrived.await(5, TimeUnit.SECONDS))
                val held = requireNotNull(firstCall.get())
                val epoch = session.currentEpoch()
                val joined = async(start = CoroutineStart.UNDISPATCHED) { session.signIn(credentials("first")) }
                assertFalse(joined.isCompleted)
                assertEquals(epoch, session.currentEpoch())
                assertEquals(1, server.requestCount)
                assertFalse(held.isCanceled())
                assertTrue(session.switchAccount(credentials("second")) is AuthResult.Success)
                assertTrue("Account replacement must cancel the prior login", held.isCanceled())
                assertTrue(first.await() is AuthResult.Failure)
                assertEquals(first.await(), joined.await())
                assertTrue(session.sessionState.value is SessionState.Authenticated)
                assertEquals(2, server.requestCount)
                assertEquals(1, store.saves.get())
            } finally {
                release.countDown()
            }
        } finally {
            release.countDown()
            server.shutdown()
        }
    }

    @Test fun logoutDuringInventoryBodyClearsLoadedSelectionAndCancelsTheRead() = runBlocking {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val held = AtomicReference<Call>()
        try {
            val base = "http://127.0.0.1:${server.port}"
            val ws = "ws://127.0.0.1:${server.port}"
            val clock = AuthMonotonicClock { 1_000L }
            val trust = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
                UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)))
            server.enqueue(MockResponse().setBody("""{"code":1,"data":{"api_url":"$base/api","wss_url":"$ws/ws","region_name":"us","jwt_token":"fixture","expired_time":3600}}"""))
            val first = """{"code":1,"data":{"thing_list":[{"thing_name":"first","sub_type":"xs-x8-eu"}]}}"""
            server.enqueue(MockResponse().setBody(first))
            // MockWebServer throttles request and response bodies. The inventory request fits
            // in one burst. Trailing JSON whitespace keeps the response open after its first burst.
            val late = first.replace("first", "late") + " ".repeat(4096)
            server.enqueue(MockResponse().setBody(late).throttleBody(64, 250, TimeUnit.MILLISECONDS))
            val auth = OkHttpAuthGateway(RegionEndpointRouter(globalOverrideUrl = "$base/prod/oauth"), trust, authClock = clock)
            val store = RecordingStore()
            val session = SessionCoordinator(auth, store,
                BootSessionTimeProvider { BootTimeSnapshot("fixture", 1_000L, 10_000L) })
            val inventoryCalls = AtomicInteger()
            val reading = CountDownLatch(1)
            val client = OkHttpSecurityGuard.buildHardenedClient(trust).newBuilder().eventListenerFactory {
                val refresh = inventoryCalls.incrementAndGet()
                object : EventListener() {
                    override fun responseBodyStart(call: Call) {
                        if (refresh == 2) {
                            held.set(call)
                            reading.countDown()
                        }
                    }
                }
            }.build()
            val inventory = DeviceInventoryRepository(session, OkHttpDeviceInventoryGateway(trust, clock, client = client))
            assertTrue(session.signIn(AuthCredentials("+1", "fixture@example.invalid", "fixture".toCharArray())) is AuthResult.Success)
            assertTrue(inventory.refreshInventory() is InventoryState.Loaded)
            assertEquals("first", inventory.selectDevice("first", session.currentEpoch())?.thingName)
            val pending = async(Dispatchers.IO) { inventory.refreshInventory() }
            val started = reading.await(5, TimeUnit.SECONDS)
            assertTrue("Second inventory response did not start: ${inventoryCalls.get()} inventory calls, " +
                "${server.requestCount} requests, refresh complete=${pending.isCompleted}", started)
            val call = requireNotNull(held.get())
            assertFalse(call.isCanceled())
            assertEquals(LogoutResult.DurableSuccess, session.signOut())
            assertTrue("Logout must cancel an open inventory body", call.isCanceled())
            assertEquals(InventoryState.Idle, inventory.inventoryState.value)
            assertNull(inventory.selectedDevice.value)
            assertEquals(InventoryState.Idle, pending.await())
            assertEquals(InventoryState.Idle, inventory.inventoryState.value)
            assertNull(inventory.selectedDevice.value)
            assertEquals(SessionState.SignedOut, session.sessionState.value)
            assertEquals(3, server.requestCount)
        } finally {
            held.get()?.cancel()
            server.shutdown()
        }
    }

    // AC-303.3: rejection must not return revoked cached rows while notification is pending.
    @Test fun epochRevokedSuccessReturnsIdleWhileNotificationHeld() =
        completionInNotificationGap(InventoryFetchResult.Success(listOf(epochItem("late-A"))))

    @Test fun epochRevokedFailureReturnsIdleWhileNotificationHeld() =
        completionInNotificationGap(InventoryFetchResult.Failure(ConnectivityError.NetworkUnavailable))

    private fun completionInNotificationGap(completion: InventoryFetchResult) = runBlocking {
        val f = EpochFixture()
        try {
            f.warmAccountA()
            val oldEpoch = f.session.currentEpoch()
            f.notificationArmed.set(true)
            val pending = f.owned(this) { f.inventory.refreshWithReceipt() }
            withTimeout(5_000L) { f.fetchEntered.await() }
            val logout = f.owned(this) { f.session.signOut() }
            f.notification.awaitEntered()
            f.notification.assertHeld()
            assertTrue(f.session.currentEpoch() > oldEpoch)
            assertEquals(SessionState.SignedOut, f.session.sessionState.value)
            assertEquals(oldEpoch, (f.inventory.inventoryState.value as InventoryState.Loaded).epoch)
            f.reply.complete(completion)
            val result = withTimeout(5_000L) { pending.await() }
            f.notification.assertHeld()
            assertNull(result.accepted)
            assertEquals(InventoryState.Idle, result.state)
            f.notification.release.countDown()
            assertEquals(LogoutResult.DurableSuccess, withTimeout(5_000L) { logout.await() })
            f.assertSignedOut()
        } finally {
            f.close()
        }
    }

    @Test fun epochRevokedAdmissionReturnsIdleWithoutDispatch() = runBlocking {
        val f = EpochFixture()
        try {
            f.warmAccountA()
            val warmDispatches = f.fetches.get()
            val oldEpoch = f.session.currentEpoch()
            f.snapshotArmed.set(f.authorization)
            val pending = f.owned(this) { f.inventory.refreshWithReceipt() }
            f.authorization.awaitEntered()
            f.notificationArmed.set(true)
            val logout = f.owned(this) { f.session.signOut() }
            f.notification.awaitEntered()
            f.notification.assertHeld()
            assertTrue(f.session.currentEpoch() > oldEpoch)
            assertEquals(SessionState.SignedOut, f.session.sessionState.value)
            assertEquals(warmDispatches, f.fetches.get())
            f.authorization.release.countDown()
            val result = withTimeout(5_000L) { pending.await() }
            f.notification.assertHeld()
            f.authorization.assertHealthy()
            assertEquals(warmDispatches, f.fetches.get())
            assertNull(result.accepted)
            assertEquals(InventoryState.Idle, result.state)
            f.notification.release.countDown()
            assertEquals(LogoutResult.DurableSuccess, withTimeout(5_000L) { logout.await() })
            f.assertSignedOut()
        } finally {
            f.close()
        }
    }

    @Test fun epochNotificationBeforeCompletionRemainsIdle() = runBlocking {
        val outcomes = listOf(
            InventoryFetchResult.Success(listOf(epochItem("late-A"))),
            InventoryFetchResult.Failure(ConnectivityError.NetworkUnavailable)
        )
        for (outcome in outcomes) {
            val f = EpochFixture()
            try {
                f.warmAccountA()
                val pending = f.owned(this) { f.inventory.refreshWithReceipt() }
                withTimeout(5_000L) { f.fetchEntered.await() }
                assertEquals(LogoutResult.DurableSuccess, f.session.signOut())
                f.assertSignedOut()
                f.reply.complete(outcome)
                val result = withTimeout(5_000L) { pending.await() }
                assertEquals(InventoryState.Idle, result.state)
                assertNull(result.accepted)
                f.assertSignedOut()
            } finally {
                f.close()
            }
        }
    }

    @Test fun epochRevokedCompletionPreservesNewerAccount() = runBlocking {
        val outcomes = listOf(
            InventoryFetchResult.Success(listOf(epochItem("late-A"))),
            InventoryFetchResult.Failure(ConnectivityError.TokenExpired),
            InventoryFetchResult.Failure(ConnectivityError.AuthorizationDenied)
        )
        for (outcome in outcomes) {
            val f = EpochFixture()
            try {
                f.warmAccountA()
                val pending = f.owned(this) { f.inventory.refreshWithReceipt() }
                withTimeout(5_000L) { f.fetchEntered.await() }
                assertTrue(f.session.switchAccount(f.credentials("B")) is AuthResult.Success)
                val accountB = f.session.sessionState.value as SessionState.Authenticated
                assertEquals(listOf(epochItem("robot-B")), f.inventory.refreshWithReceipt().accepted?.items)
                assertEquals("robot-B", f.inventory.selectDevice("robot-B", accountB.epoch)?.thingName)
                val stateB = f.inventory.inventoryState.value
                val selectionB = f.inventory.selectedDevice.value
                val storedB = f.store.record
                assertTrue(storedB != null)
                val trust = TestLoopbackTrustPolicy(setOf(UriValidator.NormalizedOrigin("http", "127.0.0.1", 1)))
                val callB = OkHttpSecurityGuard.buildHardenedClient(trust).newCall(
                    Request.Builder().url("http://127.0.0.1:1/never-executed").build())
                val callsB = f.session.callsForEpoch(accountB.epoch)
                assertTrue(callsB.register(callB))
                try {
                    f.reply.complete(outcome)
                    val result = withTimeout(5_000L) { pending.await() }
                    assertNull(result.accepted)
                    if (result.state is InventoryState.Loaded) {
                        assertEquals(accountB.epoch, (result.state as InventoryState.Loaded).epoch)
                        assertEquals(listOf(epochItem("robot-B")), (result.state as InventoryState.Loaded).items)
                    } else {
                        assertEquals(InventoryState.Idle, result.state)
                    }
                    assertEquals(accountB, f.session.sessionState.value)
                    assertEquals(accountB.epoch, f.session.currentEpoch())
                    assertEquals(stateB, f.inventory.inventoryState.value)
                    assertEquals(selectionB, f.inventory.selectedDevice.value)
                    assertEquals(storedB, f.store.record)
                    assertFalse("Old completion canceled account B call", callB.isCanceled())
                } finally {
                    callsB.registry.unregister(callB)
                    callB.cancel()
                }
            } finally {
                f.close()
            }
        }
    }

    /** Failure is observed outside notifyEpochListeners' runCatching boundary. */
    private class ObservationGate {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        private val exited = CountDownLatch(1)
        private val failure = AtomicReference<Throwable>()

        fun block() {
            entered.countDown()
            try {
                check(release.await(5, TimeUnit.SECONDS)) { "Fixture gate timed out" }
            } catch (t: Throwable) {
                failure.set(t)
            } finally {
                exited.countDown()
            }
        }

        fun awaitEntered() {
            assertTrue("Fixture did not reach required boundary", entered.await(5, TimeUnit.SECONDS))
            assertHealthy()
        }

        fun assertHeld() {
            assertEquals(0L, entered.count)
            assertHealthy()
            assertEquals("Fixture left notification boundary early", 1L, exited.count)
        }

        fun assertHealthy() { assertNull("Fixture gate failure", failure.get()) }

        fun assertReleased() {
            if (entered.count == 0L) assertTrue("Fixture gate did not exit", exited.await(5, TimeUnit.SECONDS))
            assertHealthy()
        }
    }

    private class EpochStore : TokenStore {
        @Volatile var record: PersistedSessionRecord? = null
        override suspend fun load(): TokenLoadResult = record?.let { TokenLoadResult.Loaded(it) } ?: TokenLoadResult.Empty
        override suspend fun save(record: PersistedSessionRecord): TokenSaveResult {
            this.record = record
            return TokenSaveResult.Success
        }
        override suspend fun clear(): TokenClearResult {
            record = null
            return TokenClearResult.Success
        }
    }

    private class EpochFixture {
        val notification = ObservationGate()
        val authorization = ObservationGate()
        val notificationArmed = AtomicBoolean(false)
        val snapshotArmed = AtomicReference<ObservationGate?>()
        val fetches = AtomicInteger()
        val fetchEntered = CompletableDeferred<Unit>()
        val reply = CompletableDeferred<InventoryFetchResult>()
        val store = EpochStore()
        private val jobs = mutableListOf<Job>()
        val session = SessionCoordinator(object : AuthGateway {
            override suspend fun signIn(credentials: AuthCredentials) = AuthResult.Success(
                SessionCredentials("fixture-${credentials.account}", "https://api.invalid", "wss://read.invalid", "us", 3600, 1_000)
            )
        }, store, BootSessionTimeProvider {
            snapshotArmed.getAndSet(null)?.block()
            BootTimeSnapshot("fixture", 1_000L, 10_000L)
        })
        val inventory: DeviceInventoryRepository

        init {
            // Register before the repository, but arm only after its initial valid cache exists.
            session.registerOnEpochAdvanced {
                if (notificationArmed.compareAndSet(true, false)) notification.block()
            }
            inventory = DeviceInventoryRepository(session, object : DeviceInventoryGateway {
                override suspend fun fetchThings(session: SessionCredentials): InventoryFetchResult {
                    fetches.incrementAndGet()
                    if (session.jwtToken == "fixture-B") {
                        return InventoryFetchResult.Success(listOf(epochItem("robot-B")))
                    }
                    if (fetches.get() == 1) return InventoryFetchResult.Success(listOf(epochItem("first-A")))
                    fetchEntered.complete(Unit)
                    return reply.await()
                }
            })
        }

        fun credentials(account: String) = AuthCredentials("+1", account, "fixture".toCharArray())

        suspend fun warmAccountA() {
            assertTrue(session.signIn(credentials("A")) is AuthResult.Success)
            assertEquals(listOf(epochItem("first-A")), inventory.refreshWithReceipt().accepted?.items)
            assertEquals("first-A", inventory.selectDevice("first-A", session.currentEpoch())?.thingName)
        }

        fun <T> owned(scope: CoroutineScope, block: suspend () -> T): Deferred<T> =
            scope.async(Dispatchers.IO) { block() }.also { jobs.add(it) }

        fun assertSignedOut() {
            assertEquals(SessionState.SignedOut, session.sessionState.value)
            assertEquals(InventoryState.Idle, inventory.inventoryState.value)
            assertNull(inventory.selectedDevice.value)
        }

        suspend fun close() {
            notification.release.countDown()
            authorization.release.countDown()
            reply.complete(InventoryFetchResult.Failure(ConnectivityError.NetworkUnavailable))
            withContext(NonCancellable) {
                withTimeout(5_000L) { jobs.forEach { it.cancelAndJoin() } }
            }
            notification.assertReleased()
            authorization.assertReleased()
            assertTrue("Owned coroutine cleanup incomplete", jobs.all { it.isCompleted })
        }
    }

    private companion object {
        fun epochItem(id: String) = DeviceInventoryItem(
            id, "xs-x8-eu", "Fixture", false,
            capability = DeviceCapabilityClassifier.classify("xs-x8-eu")
        )
    }

    private class RecordingStore : TokenStore {
        val clears = AtomicInteger()
        val saves = AtomicInteger()
        override suspend fun save(record: PersistedSessionRecord): TokenSaveResult {
            saves.incrementAndGet()
            return TokenSaveResult.Success
        }
        override suspend fun load() = TokenLoadResult.Empty
        override suspend fun clear(): TokenClearResult {
            clears.incrementAndGet()
            return TokenClearResult.Success
        }
    }
}
