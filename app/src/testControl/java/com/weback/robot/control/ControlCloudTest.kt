package com.weback.robot.control

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.pilot.PilotAuthProbeOutcome
import com.weback.robot.security.PilotClientFactory
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.Buffer
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlCloudTest {
    @Test
    fun unconfiguredLoginUsesCanonicalRegionAndQuarantinesOnlyOrigins() = runTest {
        for ((code, url) in listOf(
            "+84" to "https://user.grit-cloud.com/prod/oauth",
            "+86" to "https://user.grit-cloud.cn/prod/oauth",
            "0086" to "https://user.grit-cloud.cn/prod/oauth"
        )) {
            Fixture(profile = null).use { f ->
                val result = f.cloud.login(credentials(code)) as PilotAuthProbeOutcome.QuarantinedDynamicOrigins
                assertFalse(result.summary.provenanceVerified)
                assertTrue(result.summary.apiOrigin == "https://example.invalid:443")
                assertTrue(result.summary.wssOrigin == "wss://example.invalid:443")
                assertFalse(result.summary.toString().contains(TOKEN))
                val request = f.http.single()
                assertTrue(request.url.toString() == url)
                assertEquals("POST", request.method)
                assertTrue(request.header("token") == null && request.header("region") == null)
                assertJsonBody(request, """
                    {"header":{"api_version":"6.1.7","app_name":"WeBack","calling_code":"$code",
                    "account":"$ACCOUNT","client_id":"yugong_app","language":"en"},
                    "payload":{"opt":"login","pwd":"$SECRET"}}
                """)
                assertTrue(f.upgrades.isEmpty())
            }
        }
    }

    @Test
    fun approvedUrlsReceiveSessionHeadersAndInventoryCannotSupplyTelemetry() = runTest {
        for (status in listOf(
            """{"connected":true,"error_info":"NoError","vendor_firmware_version":"1.2.3",
                "battery_level":88,"working_status":"Standby"}""",
            """{"connected":[],"error_info":{"unknown":1},"battery_level":"unavailable"}"""
        )) {
            Fixture(inventory = rows("""$IDENTITY,"thing_status":$status""")).use { f ->
                val session = f.signIn()
                val result = f.cloud.inventory(session) as InventoryFetchResult.Success
                val item = result.items.single()
                assertTrue(item.thingName == THING && item.subType == "rapido-r8s-")
                assertEquals("Kitchen", item.nickname)
                assertEquals(true, item.isAdmin)
                assertNull(item.initialState)
                assertNull(item.observation)
                assertEquals(2, f.http.size)
                val request = f.http.last()
                assertEquals("POST", request.method)
                assertTrue(request.url.toString() == API)
                assertSessionHeaders(request)
                assertJsonBody(request, """{"opt":"user_thing_list_get"}""")
                assertTrue(f.upgrades.isEmpty())

                f.cloud.open(session, listener)
                val upgrade = f.upgrades.single()
                // OkHttp represents a WSS handshake as a secure HTTP GET.
                assertTrue(upgrade.url.toString() == "https://example.invalid/ws")
                assertEquals("GET", upgrade.method)
                assertNull(upgrade.body)
                assertSessionHeaders(upgrade)
                f.assertCannotOpen(session)
                assertEquals(1, f.upgrades.size)
            }
        }
    }

    @Test
    fun changedOriginPathOrSchemePreventsTokenUse() = runTest {
        for (body in listOf(
            LOGIN.replace(API, "https://other.example.invalid/api"),
            LOGIN.replace(WSS, "wss://other.example.invalid/ws"),
            LOGIN.replace(API, "$API/other"),
            LOGIN.replace(WSS, "$WSS/other"),
            LOGIN.replace(API, "http://example.invalid/api"),
            LOGIN.replace(WSS, "ws://example.invalid/ws")
        )) {
            Fixture(login = body).use { f ->
                assertTrue(f.cloud.login(credentials()) is PilotAuthProbeOutcome.Failed)
                assertEquals(1, f.http.size)
                assertTrue(f.upgrades.isEmpty())
            }
        }
    }

    @Test
    fun ambiguousOrMistypedLoginCannotIssueSession() = runTest {
        for ((index, body) in listOf(
            LOGIN.replace(""""code":1""", """"code":0,"code":1"""),
            LOGIN.replace(""""api_url":""", """"api_url":"https://other.example.invalid/api","api_url":"""),
            LOGIN.replace(""""code":1""", """"code":"1""""),
            LOGIN.replace(""""expired_time":120""", """"expired_time":"120""""),
            LOGIN.replace(""""region_name":"$REGION"""", """"region_name":123""")
        ).withIndex()) {
            Fixture(login = body).use { f ->
                assertTrue("Login case $index", f.cloud.login(credentials()) is PilotAuthProbeOutcome.Failed)
                assertEquals(1, f.http.size)
                assertTrue(f.upgrades.isEmpty())
            }
        }
    }

    @Test
    fun challengeAndHttpRejectionsDoNotRetry() = runTest {
        for ((code, expected) in listOf(
            200 to AuthFailureReason.ChallengeRequired,
            302 to AuthFailureReason.RedirectRejected,
            401 to AuthFailureReason.InvalidCredentials,
            403 to AuthFailureReason.InvalidCredentials
        )) {
            Fixture(login = """{"captcha":true,"code":0}""", loginCode = code).use { f ->
                val result = f.cloud.login(credentials()) as PilotAuthProbeOutcome.Failed
                assertEquals(expected, result.reason)
                assertEquals(1, f.http.size)
                assertTrue(f.upgrades.isEmpty())
            }
        }
    }

    @Test
    fun duplicateOrMistypedInventoryFieldsCannotAuthorizeAnUpgrade() = runTest {
        for ((index, body) in listOf(
            rows(IDENTITY).replace(""""code":1""", """"code":"1""""),
            rows(IDENTITY).replace(""""thing_list":""", """"thing_list":[],"thing_list":"""),
            rows(""""is_admin":false,$IDENTITY"""),
            rows(IDENTITY.replace("true", """"true"""")),
            rows(IDENTITY.replace("true", "1")),
            rows(IDENTITY.replace(""""$THING"""", "42")),
            rows(IDENTITY.replace(""""rapido-r8s-"""", "[]")),
            """{"code":1,"data":{"thing_list":null}}"""
        ).withIndex()) {
            Fixture(inventory = body).use { f ->
                val session = f.signIn()
                assertTrue("Inventory case $index", f.cloud.inventory(session) is InventoryFetchResult.Failure)
                f.assertCannotOpen(session)
                assertEquals(2, f.http.size)
                assertTrue(f.upgrades.isEmpty())
            }
        }
    }

    @Test
    fun missingAmbiguousOrNonOwnerTargetCannotOpenSocket() = runTest {
        for (body in listOf(
            rows(),
            rows(IDENTITY.replace(THING, "rapido-r8s-unit002")),
            rows(IDENTITY.replace("true", "false")),
            rows(IDENTITY.substringBeforeLast(',')),
            rows(IDENTITY, IDENTITY.replace("true", "false"))
        )) {
            Fixture(inventory = body).use { f ->
                val session = f.signIn()
                f.cloud.inventory(session)
                f.assertCannotOpen(session)
                assertEquals(2, f.http.size)
                assertTrue(f.upgrades.isEmpty())
            }
        }
    }

    @Test
    fun tokenExpiryStopsInventoryOrUpgradeWithoutAnotherRequest() = runTest {
        for (fetchFirst in listOf(false, true)) {
            Fixture(login = LOGIN.replace("120", "1")).use { f ->
                val session = f.signIn()
                if (fetchFirst) assertTrue(f.cloud.inventory(session) is InventoryFetchResult.Success)
                f.elapsed += 1_000L
                if (!fetchFirst) assertTrue(f.cloud.inventory(session) is InventoryFetchResult.Failure)
                f.assertCannotOpen(session)
                assertEquals(if (fetchFirst) 2 else 1, f.http.size)
                assertTrue(f.upgrades.isEmpty())
            }
        }
    }

    @Test
    fun closeRevokesUnusedInventoryAndSocketAccessAndPreventsNewLogin() = runTest {
        for (fetchFirst in listOf(false, true)) {
            Fixture().use { f ->
                val session = f.signIn()
                if (fetchFirst) assertTrue(f.cloud.inventory(session) is InventoryFetchResult.Success)
                f.cloud.close()
                assertTrue(f.cloud.login(credentials()) is PilotAuthProbeOutcome.Failed)
                assertTrue(f.cloud.inventory(session) is InventoryFetchResult.Failure)
                f.assertCannotOpen(session)
                assertEquals(if (fetchFirst) 2 else 1, f.http.size)
                assertTrue(f.upgrades.isEmpty())
            }
        }
    }

    @Test fun expiryWhileLoginIsBeingPreparedPreventsHttpDispatch() = runTest {
        var utc = approved.validUntilUtcMs - 100L
        Fixture(utcMs = { utc }, onBuild = { utc += 100L }).use { f ->
            assertTrue(f.cloud.login(credentials()) is PilotAuthProbeOutcome.Failed)
            assertTrue(f.http.isEmpty())
            assertTrue(f.upgrades.isEmpty())
        }
    }

    private class Fixture(
        profile: ControlProfile? = approved,
        login: String = LOGIN,
        inventory: String = rows(IDENTITY),
        loginCode: Int = 200,
        utcMs: () -> Long = { 1_800_000_000_000L },
        onBuild: () -> Unit = {}
    ) : WebSocket.Factory, AutoCloseable {
        val http = mutableListOf<Request>()
        val upgrades = mutableListOf<Request>()
        var elapsed = 100_000L
        val cloud = OkHttpControlCloud(
            profile,
            AuthMonotonicClock { elapsed },
            clientFor = { policy ->
                onBuild()
                PilotClientFactory.buildPilotOkHttpClient(policy).newBuilder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        http += request
                        val first = http.size == 1
                        Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                            .code(if (first) loginCode else 200)
                            .message("Fixture")
                            .body((if (first) login else inventory).toResponseBody("application/json".toMediaType()))
                            .build()
                    }.build()
            },
            socketFactory = { this },
            utcMs = utcMs
        )

        suspend fun signIn() = (cloud.login(credentials()) as PilotAuthProbeOutcome.Authenticated).session

        fun assertCannotOpen(session: SessionCredentials) {
            assertThrows(IllegalStateException::class.java) { cloud.open(session, listener) }
        }

        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
            upgrades += request
            return object : WebSocket {
                override fun request() = request
                override fun queueSize() = 0L
                override fun send(text: String): Boolean = error("Unexpected text frame")
                override fun send(bytes: ByteString): Boolean = error("Unexpected binary frame")
                override fun close(code: Int, reason: String?) = true
                override fun cancel() = Unit
            }
        }

        override fun close() = cloud.close()
    }

    private companion object {
        const val ACCOUNT = "owner@example.invalid"
        const val SECRET = "fixture-đăng-nhập"
        const val TOKEN = "fixture-opaque-token"
        const val REGION = "fixture-region"
        const val API = "https://example.invalid/api"
        const val WSS = "wss://example.invalid/ws"
        const val THING = "rapido-r8s-unit001"
        const val LOGIN = """{"code":1,"data":{"api_url":"$API","wss_url":"$WSS",
            "region_name":"$REGION","jwt_token":"$TOKEN","expired_time":120}}"""
        const val IDENTITY = """"thing_name":"$THING","sub_type":"rapido-r8s-","thing_nickname":"Kitchen","is_admin":true"""
        val approved = ControlProfile(
            ACCOUNT, "+84", API, WSS, THING, "rapido-r8s-", "1.2.3", 27, setOf(R8sAction.START),
            validUntilUtcMs = 1_900_000_000_000L, sessionLimitMs = 30_000L,
            reportMaxAgeMs = 5_000L, outcomeTimeoutMs = 2_000L
        )
        val listener = object : WebSocketListener() {}

        fun credentials(code: String = "+84") = AuthCredentials(code, ACCOUNT, SECRET.toCharArray())

        fun rows(vararg fields: String): String {
            val items = fields.joinToString(",") { "{$it}" }
            return """{"code":1,"data":{"thing_list":[$items]}}"""
        }

        fun assertSessionHeaders(request: Request) {
            assertTrue(request.headers("token") == listOf(TOKEN))
            assertTrue(request.headers("region") == listOf(REGION))
        }

        fun assertJsonBody(request: Request, expected: String) {
            val buffer = Buffer()
            requireNotNull(request.body).writeTo(buffer)
            val actual = runCatching { Json.parseToJsonElement(buffer.readUtf8()) }.getOrNull()
            assertTrue("Unexpected JSON envelope", actual == Json.parseToJsonElement(expected))
        }
    }
}
