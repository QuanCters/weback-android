package com.weback.robot.app.session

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
