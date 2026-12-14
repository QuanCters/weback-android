package com.weback.robot.control

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.SessionCredentials
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ControlSecureLoopbackTest {
    @get:Rule val temporary = TemporaryFolder.builder().assureDeletion().build()

    @Test fun startNeedsConfirmationAndSendsOnce() = exercise(R8sAction.START, "Standby", "AutoClean")
    @Test fun standbyNeedsConfirmationAndSendsOnce() = exercise(R8sAction.STANDBY, "AutoClean", "Standby")
    @Test fun dockNeedsConfirmationAndSendsOnce() = exercise(R8sAction.DOCK, "Standby", "BackCharging")

    @Test fun signInDoesNotRepeatAfterServiceUnavailable() = unavailable(1, ControlPhase.SERVER_REJECTED)
    @Test fun inventoryDoesNotRepeatAfterServiceUnavailable() = unavailable(2, ControlPhase.INVENTORY_FAILED)
    @Test fun upgradeDoesNotRepeatAfterServiceUnavailable() = unavailable(3, ControlPhase.DISCONNECTED)

    @Test fun chinaSignInWithoutProfileStopsAtOriginsOrChallenge() = runBlocking {
        MockWebServer().use { server ->
            val client = temporary.startSecureServer(server, authUrl = "https://user.grit-cloud.cn/prod/oauth")
            try {
                val clock = AuthMonotonicClock { 10_000L }
                val utc = { 1_800_000_000_000L }
                var attempts = 0
                for (code in listOf("+86", "0086")) {
                    for (challenge in listOf(false, true)) {
                        val reply = if (challenge) """{"captcha":true,"code":0}""" else LOGIN
                        server.enqueue(MockResponse().setBody(reply))
                        val cloud = OkHttpControlCloud(null, clock, clientFor = { client }, utcMs = utc,
                            socketFactory = { throw AssertionError("Unexpected socket without a profile") })
                        ControlSession(null, cloud, clock, utc).use { session ->
                            withTimeout(15_000L) {
                                session.login(AuthCredentials(code, "owner@example.invalid", "fixture".toCharArray()))
                            }
                            session.select()
                            session.review(R8sAction.START)
                            val state = session.state.value
                            if (challenge) {
                                assertEquals(ControlPhase.CHALLENGE, state.phase)
                                assertNull(state.origins)
                            } else {
                                assertEquals(ControlPhase.UNVERIFIED_ORIGINS, state.phase)
                                assertEquals("https://example.invalid:443\nwss://example.invalid:443", state.origins)
                            }
                            assertTrue(state.available.isEmpty())
                            assertNull(state.review)
                            assertEquals(ControlOutcome.NONE, state.outcome)
                        }
                        assertEquals(++attempts, server.requestCount)
                        val request = requireNotNull(server.takeRequest(1, SECONDS))
                        assertNotNull(request.handshake)
                        assertEquals("POST", request.method)
                        assertEquals("/prod/oauth", request.path)
                        assertNull(request.getHeader("region"))
                        assertNull(request.getHeader("token"))
                        val expected = Json.parseToJsonElement(LOGIN_REQUEST.replace("+84", code))
                        assertTrue(Json.parseToJsonElement(request.body.readUtf8()) == expected)
                    }
                }
            } finally {
                client.dispatcher.executorService.shutdown()
                client.connectionPool.evictAll()
            }
        }
    }

    private fun unavailable(leg: Int, expected: ControlPhase) = runBlocking {
        MockWebServer().use { server ->
            val client = temporary.startSecureServer(server)
            try {
                if (leg > 1) server.enqueue(MockResponse().setBody(LOGIN))
                if (leg > 2) server.enqueue(MockResponse().setBody(INVENTORY))
                server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
                // A second response makes a replay observable without waiting for a timeout.
                server.enqueue(MockResponse().setResponseCode(403))
                val clock = AuthMonotonicClock { 10_000L }
                val utc = { 1_800_000_000_000L }
                val profile = profile(R8sAction.START)
                val cloud = OkHttpControlCloud(profile, clock, clientFor = { client }, utcMs = utc)
                ControlSession(profile, cloud, clock, utc).use { session ->
                    withTimeout(15_000L) {
                        session.login(AuthCredentials("+84", profile.account, "fixture".toCharArray()))
                        if (leg == 3) {
                            assertEquals(ControlPhase.SELECT, session.state.value.phase)
                            session.select()
                            session.state.first { it.phase != ControlPhase.CONNECTING }
                        }
                        assertEquals(leg, server.requestCount)
                        val paths = listOf("/prod/oauth", "/api", "/ws").take(leg)
                        assertEquals(paths, paths.map { requireNotNull(server.takeRequest(1, SECONDS)).path })
                        val state = session.state.value
                        assertEquals(expected, state.phase)
                        assertTrue(state.available.isEmpty())
                        assertNull(state.review)
                        assertEquals(ControlOutcome.NONE, state.outcome)
                    }
                }
            } finally {
                client.dispatcher.executorService.shutdown()
                client.connectionPool.evictAll()
            }
        }
    }

    private fun exercise(action: R8sAction, mode: String, expected: String) = runBlocking {
        MockWebServer().use { server ->
            val client = temporary.startSecureServer(server)
            try {
                withTimeout(15_000L) {
                    val reviewed = runSession(server, client, action, mode, confirm = false)
                    assertTrue(reviewed.isEmpty())
                    assertEquals(3, server.requestCount)
                    val confirmed = runSession(server, client, action, mode, confirm = true)
                    assertEquals(6, server.requestCount)
                    val command = """{"opt":"send_to_device","sub_type":"rapido-r8s-","thing_name":"rapido-r8s-unit001",""" +
                        """"topic_name":"${'$'}aws/things/rapido-r8s-unit001/shadow/update",""" +
                        """"topic_payload":{"state":{"working_status":"$expected"}}}"""
                    assertEquals(listOf(command), confirmed)
                }
            } finally {
                client.dispatcher.executorService.shutdown()
                client.connectionPool.evictAll()
            }
        }
    }

    private suspend fun runSession(
        server: MockWebServer, client: OkHttpClient, action: R8sAction, mode: String, confirm: Boolean
    ): List<String> {
        val capture = FrameCapture(mode)
        server.enqueue(MockResponse().setBody(LOGIN))
        server.enqueue(MockResponse().setBody(INVENTORY))
        server.enqueue(MockResponse().withWebSocketUpgrade(capture))
        val clock = AuthMonotonicClock { 10_000L }
        val utc = { 1_800_000_000_000L }
        val profile = profile(action)
        val transport = OkHttpControlCloud(profile, clock, clientFor = { client }, utcMs = utc)
        val cloud = object : ControlCloud by transport {
            lateinit var socket: WebSocket

            override fun open(session: SessionCredentials, listener: WebSocketListener) =
                transport.open(session, listener).also { socket = it }
        }
        ControlSession(profile, cloud, clock, utc).use { session ->
            session.login(AuthCredentials("+84", profile.account, "fixture".toCharArray()))
            assertEquals(ControlPhase.SELECT, session.state.value.phase)
            session.select()
            val ready = session.state.first { it.phase != ControlPhase.CONNECTING && it.phase != ControlPhase.WAITING }
            assertEquals(ControlPhase.READY, ready.phase)
            assertRequests(server)
            assertEquals(setOf(action), ready.available)
            session.review(action)
            val consent = requireNotNull(session.state.value.review)
            assertEquals(action, consent.action)
            assertEquals(ControlOutcome.NONE, session.state.value.outcome)
            if (confirm) {
                session.confirm(consent)
                session.confirm(consent)
                assertEquals(ControlOutcome.QUEUED, session.state.value.outcome)
                assertEquals(ready.mode, session.state.value.mode)
            }
            // OkHttp writes the close frame after all previously queued commands.
            assertTrue(cloud.socket.close(1000, null))
            val frames = capture.received.await()
            val closed = session.state.first { it.phase == ControlPhase.DISCONNECTED }
            assertEquals(if (confirm) ControlOutcome.UNKNOWN else ControlOutcome.NONE, closed.outcome)
            return frames
        }
    }

    private fun profile(action: R8sAction) = ControlProfile(
        "owner@example.invalid", "+84", "https://example.invalid/api", "wss://example.invalid/ws",
        "rapido-r8s-unit001", "rapido-r8s-", "1.2.3", 27, setOf(action),
        validUntilUtcMs = 1_900_000_000_000L, sessionLimitMs = 30_000L,
        reportMaxAgeMs = 5_000L, outcomeTimeoutMs = 2_000L
    )

    private fun assertRequests(server: MockWebServer) {
        val login = requireNotNull(server.takeRequest(1, SECONDS))
        val inventory = requireNotNull(server.takeRequest(1, SECONDS))
        val upgrade = requireNotNull(server.takeRequest(1, SECONDS))
        for (request in listOf(login, inventory, upgrade)) assertNotNull(request.handshake)
        assertEquals("POST /prod/oauth", "${login.method} ${login.path}")
        assertNull(login.getHeader("token"))
        assertNull(login.getHeader("region"))
        assertTrue(Json.parseToJsonElement(login.body.readUtf8()) == Json.parseToJsonElement(LOGIN_REQUEST))
        assertEquals("POST /api", "${inventory.method} ${inventory.path}")
        assertEquals("""{"opt":"user_thing_list_get"}""", inventory.body.readUtf8())
        assertEquals("GET /ws", "${upgrade.method} ${upgrade.path}")
        assertEquals("websocket", upgrade.getHeader("Upgrade"))
        assertEquals(0L, upgrade.bodySize)
        for (request in listOf(inventory, upgrade)) {
            assertTrue(request.headers.values("token") == listOf("fixture-token"))
            assertTrue(request.headers.values("region") == listOf("fixture-region"))
        }
    }

    private companion object {
        const val LOGIN_REQUEST = """{"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"+84",
            "account":"owner@example.invalid","client_id":"yugong_app","language":"en"},"payload":{"opt":"login","pwd":"fixture"}}"""
        const val LOGIN = """{"code":1,"data":{"api_url":"https://example.invalid/api","wss_url":"wss://example.invalid/ws",
            "region_name":"fixture-region","jwt_token":"fixture-token","expired_time":120}}"""
        const val INVENTORY = """{"code":1,"data":{"thing_list":[{"thing_name":"rapido-r8s-unit001",
            "sub_type":"rapido-r8s-","thing_nickname":"Kitchen","is_admin":true}]}}"""
    }
}
