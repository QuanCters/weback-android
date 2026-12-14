package com.weback.robot.control

import com.weback.robot.control.R8sAction.START
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.security.OkHttpSecurityGuard
import com.weback.robot.security.PilotClientFactory
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.UriValidator
import java.net.InetAddress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlLoopbackTest {
    @Test
    fun confirmedStartReachesSocketOnceAndStaysUnconfirmed() = runBlocking {
        MockWebServer().use { server ->
            server.start(InetAddress.getByName("127.0.0.1"), 0)
            val peer = CompletableDeferred<WebSocket>()
            val received = CompletableDeferred<List<String>>()
            server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                private val frames = mutableListOf<String>()

                override fun onOpen(webSocket: WebSocket, response: Response) {
                    peer.complete(webSocket)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    frames += text
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    received.completeExceptionally(AssertionError("Unexpected binary command"))
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    received.complete(frames.toList())
                    webSocket.close(code, reason)
                }
            }))
            val origin = UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)
            val loopback = OkHttpSecurityGuard.buildHardenedClient(TestLoopbackTrustPolicy(setOf(origin)))
            val factory = object : WebSocket.Factory {
                lateinit var socket: WebSocket

                override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
                    assertEquals("GET", request.method)
                    assertEquals("https://example.invalid/ws", request.url.toString())
                    assertNull(request.body)
                    assertEquals(setOf("token", "region"), request.headers.names())
                    assertTrue(request.headers("token") == listOf("fixture-token"))
                    assertTrue(request.headers("region") == listOf("fixture-region"))
                    val local = request.newBuilder().url("ws://127.0.0.1:${server.port}/ws").build()
                    return loopback.newWebSocket(local, listener).also { socket = it }
                }
            }
            val clock = AuthMonotonicClock { 10_000L }
            val utc = { 1_800_000_000_000L }
            val cloud = OkHttpControlCloud(
                profile, clock,
                clientFor = { policy ->
                    PilotClientFactory.buildPilotOkHttpClient(policy).newBuilder()
                        .addInterceptor { syntheticResponse(it.request()) }.build()
                },
                socketFactory = { factory }, utcMs = utc
            )
            try {
                ControlSession(profile, cloud, clock, utc).use { session ->
                    session.login(AuthCredentials("+84", profile.account, "fixture".toCharArray()))
                    assertEquals(ControlPhase.SELECT, session.state.value.phase)
                    session.select()
                    withTimeout(10_000L) {
                        val waiting = session.state.first { it.phase == ControlPhase.WAITING }
                        assertTrue(waiting.available.isEmpty())
                        assertNull(waiting.mode)
                        assertTrue(peer.await().send(STATUS))
                        val ready = session.state.first { it.phase == ControlPhase.READY }
                        assertEquals(85, ready.battery)
                        assertEquals(R8sMode.STANDBY, ready.mode)
                        assertEquals(setOf(START), ready.available)
                        session.review(START)
                        val consent = requireNotNull(session.state.value.review)
                        assertEquals(START, consent.action)
                        assertEquals(ControlOutcome.NONE, session.state.value.outcome)
                        session.confirm(consent)
                        session.confirm(consent)
                        assertEquals(ControlOutcome.QUEUED, session.state.value.outcome)
                        assertEquals(R8sMode.STANDBY, session.state.value.mode)
                        assertNull(session.state.value.review)
                        assertTrue(session.state.value.available.isEmpty())

                        // A close frame follows all queued data, so the peer observes every duplicate.
                        assertTrue(factory.socket.close(1000, null))
                        val frames = received.await()
                        assertEquals(1, frames.size)
                        assertEquals(Json.parseToJsonElement(START_FRAME), Json.parseToJsonElement(frames.single()))
                        val closed = session.state.first { it.phase == ControlPhase.DISCONNECTED }
                        assertEquals(ControlOutcome.UNKNOWN, closed.outcome)
                        assertEquals(1, server.requestCount)
                    }
                }
            } finally {
                loopback.dispatcher.executorService.shutdown()
                loopback.connectionPool.evictAll()
            }
        }
    }

    private fun syntheticResponse(request: Request): Response {
        assertEquals("POST", request.method)
        val body = when (request.url.toString()) {
            "https://user.grit-cloud.com/prod/oauth" -> LOGIN
            profile.apiUrl -> INVENTORY
            else -> throw AssertionError("Unexpected HTTP destination")
        }
        return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }

    private companion object {
        val profile = ControlProfile(
            "owner@example.invalid", "+84", "https://example.invalid/api", "wss://example.invalid/ws",
            "rapido-r8s-unit001", "rapido-r8s-", "1.2.3", 27, setOf(START),
            validUntilUtcMs = 1_900_000_000_000L, sessionLimitMs = 30_000L,
            reportMaxAgeMs = 5_000L, outcomeTimeoutMs = 2_000L
        )
        const val LOGIN = """{"code":1,"data":{"api_url":"https://example.invalid/api","wss_url":"wss://example.invalid/ws",
            "region_name":"fixture-region","jwt_token":"fixture-token","expired_time":120}}"""
        const val INVENTORY = """{"code":1,"data":{"thing_list":[{"thing_name":"rapido-r8s-unit001",
            "sub_type":"rapido-r8s-","thing_nickname":"Kitchen","is_admin":true}]}}"""
        const val STATUS = """{"notify_info":"thing_status_update","thing_name":"rapido-r8s-unit001","thing_status":{
            "connected":true,"working_status":"Standby","battery_level":85,"vendor_firmware_version":"1.2.3","error_info":"NoError"}}"""
        const val START_FRAME = """{"opt":"send_to_device","sub_type":"rapido-r8s-","thing_name":"rapido-r8s-unit001",
            "topic_name":"${'$'}aws/things/rapido-r8s-unit001/shadow/update","topic_payload":{"state":{"working_status":"AutoClean"}}}"""
    }
}
