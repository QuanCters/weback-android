package com.weback.robot.protocol.inventory

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.ControlCompatibility
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.UriValidator
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class OkHttpDeviceInventoryGatewayTest {

    @Test
    fun testFetchInventoryHeadersPayloadEmptyAndBoundaryHydration() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val origin = UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port)
            val trustPolicy = TestLoopbackTrustPolicy(setOf(origin))
            var nowMs = 1_000L
            val clock = AuthMonotonicClock { nowMs }
            val session = SessionCredentials(
                jwtToken = "jwt-inv-123",
                apiUrl = "http://127.0.0.1:${server.port}/api",
                wssUrl = "ws://127.0.0.1:${server.port}/ws",
                regionName = "eu-central-1",
                expiresInSeconds = 3600L,
                issuedAtElapsedMs = 0L
            )

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "code": 1,
                      "data": {
                        "thing_list": [
                          {
                            "thing_name": "robot_01",
                            "sub_type": "xs-x8-eu",
                            "thing_nickname": "Living Room",
                            "is_admin": true,
                            "thing_status": {
                              "connected": true,
                              "working_status": "Pause",
                              "battery_level": 140
                            }
                          },
                          {
                            "thing_name": "plug_01",
                            "sub_type": "sock-pw-1",
                            "thing_nickname": "Wall Plug",
                            "is_admin": false,
                            "thing_status": {
                              "battery_level": -10
                            }
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"code":1,"data":{"thing_list":[]}}"""))
            server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "http://127.0.0.1:${server.port}/evil"))

            val gateway = OkHttpDeviceInventoryGateway(trustPolicy = trustPolicy, authClock = clock)
            val ok = gateway.fetchThings(session) as InventoryFetchResult.Success
            assertEquals(2, ok.items.size)
            assertEquals("robot_01", ok.items[0].thingName)
            assertEquals(ControlCompatibility.MvpSupportedShadowWs, ok.items[0].capability.compatibility)
            assertEquals(100, ok.items[0].initialState?.batteryPercentage)
            assertEquals(RobotMode.PAUSED, ok.items[0].initialState?.mode)
            assertEquals(0, ok.items[1].initialState?.batteryPercentage)
            assertFalse(ok.items[1].capability.compatibility.isMvpControlSupported)

            val req = server.takeRequest()
            assertEquals("jwt-inv-123", req.getHeader("token"))
            assertEquals("eu-central-1", req.getHeader("region"))
            val reqJson = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
            assertEquals("user_thing_list_get", reqJson["opt"]!!.jsonPrimitive.content)

            val emptyRes = gateway.fetchThings(session) as InventoryFetchResult.Success
            assertTrue(emptyRes.items.isEmpty())

            val redirectRes = gateway.fetchThings(session) as InventoryFetchResult.Failure
            assertEquals(ConnectivityError.RedirectRejected, redirectRes.error)

            // Pre-send expiry check must block before HTTP request is dispatched
            nowMs = 3_600_000L
            val expiredRes = gateway.fetchThings(session) as InventoryFetchResult.Failure
            assertEquals(ConnectivityError.TokenExpired, expiredRes.error)
            assertEquals(3, server.requestCount)

            // Post-response expiry check: token is valid before send, expires while HTTP response is in flight
            nowMs = 3_599_000L
            server.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"code":1,"data":{"thing_list":[]}}""").apply {
                    setBodyDelay(50, java.util.concurrent.TimeUnit.MILLISECONDS)
                }
            )
            val tickingClock = object : AuthMonotonicClock {
                private var calls = 0
                override fun elapsedRealtimeMs(): Long {
                    calls++
                    return if (calls <= 2) 3_599_000L else 3_600_000L
                }
            }
            val inFlightGateway = OkHttpDeviceInventoryGateway(trustPolicy = trustPolicy, authClock = tickingClock)
            val inFlightExpired = inFlightGateway.fetchThings(session) as InventoryFetchResult.Failure
            assertEquals(ConnectivityError.TokenExpired, inFlightExpired.error)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun missingIdentityRejectsInventoryAndAbsentSubtypeGrantsNoCapability() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val port = server.port
            val origin = UriValidator.NormalizedOrigin("http", "127.0.0.1", port)
            val gateway = OkHttpDeviceInventoryGateway(
                trustPolicy = TestLoopbackTrustPolicy(setOf(origin)),
                authClock = AuthMonotonicClock { 1_000L }
            )
            val session = SessionCredentials("fixture", "http://127.0.0.1:$port/api",
                "ws://127.0.0.1:$port/ws", "fixture", 3600L, 0L)
            val validRow = """{"thing_name":"fixture-a","sub_type":"xs-x8-eu"}"""
            fun enqueueRows(rows: String) {
                server.enqueue(MockResponse().setBody("""{"code":1,"data":{"thing_list":[$rows]}}"""))
            }
            for (invalidRow in listOf("""{"sub_type":"xs-x8-eu"}""", """{"thing_name":"  "}""")) {
                enqueueRows("$validRow,$invalidRow")
                val result = gateway.fetchThings(session) as InventoryFetchResult.Failure
                assertEquals(ConnectivityError.MalformedPayload, result.error)
            }
            enqueueRows("""$validRow,{"thing_name":"fixture-b"}""")
            val result = gateway.fetchThings(session) as InventoryFetchResult.Success
            assertEquals(listOf("fixture-a", "fixture-b"), result.items.map { it.thingName })
            val (known, unknown) = result.items
            assertTrue(known.canObservePilotTelemetry)
            assertEquals("fixture-b", unknown.nickname)
            assertEquals(ControlCompatibility.UnsupportedUnknown, unknown.capability.compatibility)
            assertFalse(unknown.canObservePilotTelemetry)
            assertEquals(3, server.requestCount)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun inventoryBatteryKeepsItsNumericTypeAndRejectsMalformedNumbers() = runTest {
        withBatteryInventory { fetch, server ->
            val expectedReadings = mapOf("0" to 0, "\"0\"" to null, "100" to 100, "\"100\"" to null,
                "1e2" to 100, "\"01\"" to null)
            val responses = expectedReadings.keys.associateWith { fetch(it) }
            assertEquals("Inventory refused valid JSON", emptyList<String>(),
                responses.filterValues { it !is InventoryFetchResult.Success }.keys.toList())
            for ((literal, expected) in expectedReadings) {
                val inventory = responses.getValue(literal) as InventoryFetchResult.Success
                assertEquals(listOf("fixture-a", "fixture-b"), inventory.items.map { it.thingName })
                assertEquals(63, inventory.items.last().observation?.batteryPercentage)
                val item = inventory.items.first()
                assertEquals("fixture-a", item.thingName)
                val observation = requireNotNull(item.observation)
                assertEquals("Battery from $literal", expected, observation.batteryPercentage)
                assertEquals(RobotMode.PAUSED, observation.mode)
                assertEquals(71, observation.errorCode)
            }
            for (malformed in listOf("00", "01", "+0")) {
                assertEquals(InventoryFetchResult.Failure(ConnectivityError.MalformedPayload), fetch(malformed))
            }
            assertEquals(expectedReadings.size + 3, server.requestCount)
        }
    }

    @Test
    fun onlyExactBatteryIntegersAreReported() = runTest {
        withBatteryInventory { fetch, _ ->
            val expected = mapOf("-1e-400" to "unknown", "18446744073709551616" to "unknown",
                "99.00000000000000001" to "unknown", "1000e-1" to "100",
                "0e-2147483648" to "0", "1e-2147483648" to "unknown",
                "-0.00E+999999999999999999" to "0", "1E+999999999999999999" to "unknown")
            val actual = expected.keys.associateWith { literal ->
                val inventory = fetch(literal) as? InventoryFetchResult.Success
                    ?: return@associateWith "inventory rejected"
                assertEquals(listOf("fixture-a", "fixture-b"), inventory.items.map { it.thingName })
                val reading = requireNotNull(inventory.items.first().observation)
                assertEquals(RobotMode.PAUSED, reading.mode)
                assertEquals(71, reading.errorCode)
                assertEquals(63, inventory.items.last().observation?.batteryPercentage)
                reading.batteryPercentage?.toString() ?: "unknown"
            }
            assertEquals(expected, actual)
        }
    }

    @Test
    fun quotedBatteryDistinguishesEscapedTextFromRawControlCharacters() = runTest {
        withBatteryInventory { fetch, _ ->
            val escaped = fetch("\"line\\nbreak\"") as InventoryFetchResult.Success
            assertEquals(null, escaped.items.first().observation?.batteryPercentage)
            assertEquals(63, escaped.items.last().observation?.batteryPercentage)
            for (raw in listOf("\"line\nbreak\"", "\"raw\ttab\"")) {
                assertEquals(InventoryFetchResult.Failure(ConnectivityError.MalformedPayload), fetch(raw))
            }
        }
    }

    @Test
    fun validatesEachBatteryOccurrenceBeforeProjectingAReading() = runTest {
        withInventoryServer { server, fetch ->
            val readings = listOf("7", "1.")
            for (order in listOf(readings, readings.reversed())) {
                val fields = order.joinToString(",") { """"battery_level":$it""" }
                val row = """{"thing_name":"fixture","thing_status":{$fields}}"""
                server.enqueue(MockResponse().setBody("""{"code":1,"data":{"thing_list":[$row]}}"""))
                assertEquals(InventoryFetchResult.Failure(ConnectivityError.MalformedPayload), fetch())
            }
        }
    }

    @Test
    fun quotedBatteryRequiresWellFormedUtf8() = runTest {
        withInventoryServer { server, fetch ->
            val prefix = """{"code":1,"data":{"thing_list":[{"thing_name":"fixture","thing_status":{"battery_level":""""
            val suffix = """"}}]}}"""
            val invalid = okio.Buffer().writeUtf8(prefix).writeByte(0xff).writeUtf8(suffix)
            server.enqueue(MockResponse().setBody(invalid))
            assertEquals(InventoryFetchResult.Failure(ConnectivityError.MalformedPayload), fetch())

            server.enqueue(MockResponse().setBody(prefix + "\uFFFD" + suffix))
            val valid = fetch() as InventoryFetchResult.Success
            assertEquals(null, valid.items.single().observation?.batteryPercentage)
        }
    }

    @Test fun validatesTheWholeEnvelopeWithThePilotSyntaxAndDepthLimits() = runTest {
        withInventoryServer { server, fetch ->
            val row = """{"thing_name":"fixture","thing_status":{"battery_level":7}}"""
            val data = """"data":{"thing_list":[$row]}"""
            fun nested(count: Int) = "[".repeat(count) + "0" + "]".repeat(count)
            val inputs = mapOf(
                "missing comma" to """{"code":1 $data}""",
                "bad sibling" to """{"code":1,$data,"extension":00}""",
                "duplicate key" to """{"code":1,$data,"extension":{"x":1,"x":2}}""",
                "level 33" to """{"code":1,$data,"extension":${nested(32)}}"""
            )
            val accepted = inputs.filterValues { body ->
                server.enqueue(MockResponse().setBody(body))
                fetch() != InventoryFetchResult.Failure(ConnectivityError.MalformedPayload)
            }
            assertEquals(emptySet<String>(), accepted.keys)
            server.enqueue(MockResponse().setBody("""{"code":1,$data,"extension":${nested(31)}}"""))
            val allowed = fetch() as InventoryFetchResult.Success
            assertEquals(7, allowed.items.single().observation?.batteryPercentage)
        }
    }

    @Test fun emptyContainersCountTowardInventoryNestingLimit() = runTest {
        withInventoryServer { server, fetch ->
            val rejected = mutableListOf<String>()
            for (empty in listOf("[]", "{}")) {
                for (level in listOf(32, 33)) {
                    // Root and empty extension each contribute one container.
                    val wrappers = level - 2
                    val extension = "[".repeat(wrappers) + empty + "]".repeat(wrappers)
                    server.enqueue(MockResponse().setBody(
                        """{"code":1,"data":{"thing_list":[]},"extension":$extension}"""
                    ))
                    val result = fetch()
                    if (level == 32) assertEquals(emptyList<Any>(), (result as InventoryFetchResult.Success).items)
                    else if (result != InventoryFetchResult.Failure(ConnectivityError.MalformedPayload)) rejected += empty
                }
            }
            assertEquals("Unexpectedly admitted at level 33", emptyList<String>(), rejected)
        }
    }

    private suspend fun withBatteryInventory(
        check: suspend (suspend (String) -> InventoryFetchResult, MockWebServer) -> Unit
    ) {
        withInventoryServer { server, fetchQueued ->
            suspend fun fetch(rawBattery: String): InventoryFetchResult {
                val status = """{"battery_level":$rawBattery,"working_status":"Pause","error_info":71}"""
                val row = """{"thing_name":"fixture-a","sub_type":"xs-x8-eu","thing_status":$status}"""
                val other = """{"thing_name":"fixture-b","sub_type":"xs-x8-eu","thing_status":{"battery_level":63}}"""
                server.enqueue(MockResponse().setBody("""{"code":1,"data":{"thing_list":[$row,$other]}}"""))
                return fetchQueued()
            }

            check(::fetch, server)
        }
    }

    private suspend fun withInventoryServer(
        check: suspend (MockWebServer, suspend () -> InventoryFetchResult) -> Unit
    ) {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val port = server.port
            val origin = UriValidator.NormalizedOrigin("http", "127.0.0.1", port)
            val gateway = OkHttpDeviceInventoryGateway(
                trustPolicy = TestLoopbackTrustPolicy(setOf(origin)),
                authClock = AuthMonotonicClock { 1_000L }
            )
            val session = SessionCredentials("fixture", "http://127.0.0.1:$port/api",
                "ws://127.0.0.1:$port/ws", "fixture", 3600L, 0L)
            check(server) { gateway.fetchThings(session) }
        } finally {
            server.shutdown()
        }
    }

    private fun assertFalse(condition: Boolean) = org.junit.Assert.assertFalse(condition)
}
