package com.weback.robot.app.pilot

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.pilot.PilotAbortReason
import com.weback.robot.domain.pilot.PilotAccountScope
import com.weback.robot.domain.pilot.PilotAccountScopeType
import com.weback.robot.domain.pilot.PilotAuthorizationContext
import com.weback.robot.domain.pilot.PilotEndpointConfig
import com.weback.robot.domain.pilot.PilotExternalApproval
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.pilot.PilotOperation
import com.weback.robot.domain.pilot.PilotRequestBudgets
import com.weback.robot.domain.pilot.PilotTargetDevice
import com.weback.robot.protocol.auth.AuthEnvelopeConfig
import com.weback.robot.protocol.auth.OkHttpAuthGateway
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.pilot.PilotAuthProbeOutcome
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedAuthGateway
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.DiagnosticLogger
import com.weback.robot.security.InMemoryDiagnosticLogger
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.UriValidator
import com.weback.robot.security.OkHttpSecurityGuard
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class PilotProtocolProbeTest {

    @Test
    fun pinnedEndpointsMustMatchTheirReturnedRoles() = runTest {
        val auth = "https://auth.fixture.invalid"
        val api = "https://api.fixture.invalid"
        val ws = "wss://ws.fixture.invalid"
        val policy = AuthorizedPilotEndpointTrustPolicy(
            PilotEndpointConfig(approvedAuthOrigin = auth, pinnedApiOrigin = api, pinnedWssOrigin = ws),
            allowedAuthOrigins = setOf("$auth:443")
        )
        var returnedApi = ws
        var returnedWs = api
        val client = OkHttpSecurityGuard.buildHardenedClient(policy).newBuilder().addInterceptor { chain ->
            val body = """{"code":1,"data":{"api_url":"$returnedApi","wss_url":"$returnedWs","region_name":"us","jwt_token":"fixture","expired_time":60}}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(body.toResponseBody()).build()
        }.build()
        val gateway = PilotCapabilityRestrictedAuthGateway(
            RegionEndpointRouter(globalOverrideUrl = "$auth/prod/oauth"), policy,
            authClock = AuthMonotonicClock { 1000L }, baseClient = client
        )
        val outcome = gateway.probeLogin(AuthCredentials("+1", "pilot@example.invalid", "fixture".toCharArray()))
        assertTrue("Swapped API and WSS must fail sign-in", outcome is PilotAuthProbeOutcome.Failed)
        assertEquals(AuthFailureReason.UntrustedEndpoint, (outcome as PilotAuthProbeOutcome.Failed).reason)
        returnedApi = api
        returnedWs = ws
        val valid = gateway.probeLogin(AuthCredentials("+1", "pilot@example.invalid", "fixture".toCharArray()))
        assertTrue("Correctly paired pinned origins", valid is PilotAuthProbeOutcome.Authenticated)
    }

    @Test
    fun classifiesWholeCallDeadlineAndSocketTimeout() = runTest {
        val origin = UriValidator.NormalizedOrigin("http", "127.0.0.1", 8080)
        val policy = TestLoopbackTrustPolicy(setOf(origin))
        val attempts = AtomicInteger()
        val canceled = CountDownLatch(1)
        val client = OkHttpSecurityGuard.buildHardenedClient(policy).newBuilder()
            .callTimeout(250, TimeUnit.MILLISECONDS)
            .eventListener(object : EventListener() {
                override fun canceled(call: Call) = canceled.countDown()
            })
            .addInterceptor {
                when (attempts.incrementAndGet()) {
                    1 -> {
                        // Real OkHttp call timer cancels this stalled exchange before any DNS or socket.
                        check(canceled.await(5, TimeUnit.SECONDS))
                        throw IOException("exchange canceled")
                    }
                    2 -> throw SocketTimeoutException()
                    else -> throw IOException("unavailable")
                }
            }.build()
        val gateway = PilotCapabilityRestrictedAuthGateway(
            RegionEndpointRouter(globalOverrideUrl = "http://127.0.0.1:8080/prod/oauth"),
            policy, authClock = AuthMonotonicClock { 1000L }, baseClient = client
        )
        for (reason in listOf(AuthFailureReason.Timeout, AuthFailureReason.Timeout, AuthFailureReason.NetworkUnavailable)) {
            val outcome = gateway.probeLogin(AuthCredentials("+1", "pilot@example.invalid", "fixture".toCharArray()))
            assertEquals(reason, (outcome as PilotAuthProbeOutcome.Failed).reason)
        }
        assertEquals(3, attempts.get())
    }

    @Test
    fun redirectedLoginNeverReachesSecondLoopbackOrigin() = runTest {
        MockWebServer().use { source ->
            MockWebServer().use { target ->
                val loopback = InetAddress.getByName("127.0.0.1")
                source.start(loopback, 0)
                target.start(loopback, 0)
                source.enqueue(MockResponse().setResponseCode(302)
                    .addHeader("Location", "http://127.0.0.1:${target.port}/target"))
                target.enqueue(MockResponse().setResponseCode(403))
                val origin = UriValidator.NormalizedOrigin("http", "127.0.0.1", source.port)
                val gateway = PilotCapabilityRestrictedAuthGateway(
                    RegionEndpointRouter(globalOverrideUrl = "http://127.0.0.1:${source.port}/prod/oauth"),
                    TestLoopbackTrustPolicy(setOf(origin)), authClock = AuthMonotonicClock { 1000L }
                )
                val outcome = gateway.probeLogin(AuthCredentials("+1", "pilot@example.invalid", "fixture".toCharArray()))
                assertEquals(AuthFailureReason.RedirectRejected, (outcome as PilotAuthProbeOutcome.Failed).reason)
                assertEquals(1, source.requestCount)
                assertTrue(source.takeRequest().body.readUtf8().contains("\"pwd\":\"fixture\""))
                assertEquals(0, target.requestCount)
            }
        }
    }

    @Test
    fun testCaptchaAbortsWithoutAutomationAndUtf8RejectionAbortsWithoutMd5Fallback() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val logs = mutableListOf<String>()
            val logger: DiagnosticLogger = InMemoryDiagnosticLogger(logs)
            val origin = UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port)
            val policy = TestLoopbackTrustPolicy(setOf(origin))
            val router = RegionEndpointRouter(
                globalOverrideUrl = "http://127.0.0.1:${server.port}/prod/oauth"
            )
            val pilotAuth = PilotCapabilityRestrictedAuthGateway(
                router = router,
                trustPolicy = policy,
                authClock = AuthMonotonicClock { 1_000L },
                logger = logger
            )

            // 1. CAPTCHA challenge response -> ChallengeRequired, zero retry, zero CAPTCHA automation
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"code":4001,"msg":"get_image_captcha_required","captcha":true}""")
            )
            val captchaRes = pilotAuth.probeLogin(
                AuthCredentials("+1", "pilot@example.invalid", "SuperSecret123!".toCharArray())
            )
            assertTrue(captchaRes is PilotAuthProbeOutcome.Failed)
            assertEquals(AuthFailureReason.ChallengeRequired, (captchaRes as PilotAuthProbeOutcome.Failed).reason)
            assertEquals(1, server.requestCount)

            // 2. Password rejection -> ProtocolMismatchAbort/AuthRejected, ZERO MD5 fallback request
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"code":-1,"msg":"invalid_password_format"}""")
            )
            val rejectRes = pilotAuth.probeLogin(
                AuthCredentials("+1", "pilot@example.invalid", "SuperSecret123!".toCharArray())
            )
            assertTrue(rejectRes is PilotAuthProbeOutcome.Failed)
            assertEquals(2, server.requestCount)
            val req2Body = server.takeRequest().let { server.takeRequest().body.readUtf8() }
            assertTrue("Expected raw UTF-8 payload, not MD5 fallback", req2Body.contains("SuperSecret123!"))
            assertFalse("Must never emit raw request/response bodies to diagnostics", logs.any { it.contains("SuperSecret123!") || it.contains("invalid_password_format") })
        } finally {
            server.shutdown()
        }
    }
}
