package com.weback.robot.app.pilot

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.AuthResult
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.PilotEndpointConfig
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedAuthGateway
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.UriValidator
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RestrictedSessionResponseTest {
    private val auth = "https://auth.fixture.invalid"
    private val api = "https://inventory.fixture.invalid"
    private val wss = "wss://events.fixture.invalid"
    private val clock = AuthMonotonicClock { 1000L }
    private val policy = AuthorizedPilotEndpointTrustPolicy(
        PilotEndpointConfig(approvedAuthOrigin = auth, pinnedApiOrigin = api, pinnedWssOrigin = wss),
        allowedAuthOrigins = setOf("$auth:443")
    )

    private fun response(request: Request, code: Int, body: String) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("Fixture").body(body.toResponseBody())

    @Test fun restrictedLoginReportsTheFailureAfterOneAttempt() = runTest {
        val validFields = """"api_url":"$api/list","wss_url":"$wss/events","region_name":"fixture""""
        val cases = listOf(
            Triple(401, "{}", AuthFailureReason.InvalidCredentials),
            Triple(403, "{}", AuthFailureReason.InvalidCredentials),
            Triple(200, "{", AuthFailureReason.MalformedResponse),
            Triple(200, """{"code":1,"data":{$validFields,"jwt_token":"","expired_time":60}}""", AuthFailureReason.MalformedResponse),
            Triple(200, """{"code":1,"data":{$validFields,"jwt_token":"fixture","expired_time":0}}""", AuthFailureReason.MalformedResponse)
        )
        for ((code, body, reason) in cases) {
            val destinations = mutableListOf<String>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                destinations += chain.request().url.toString()
                response(chain.request(), code, body).build()
            }.build()
            val gateway = PilotCapabilityRestrictedAuthGateway(
                RegionEndpointRouter(globalOverrideUrl = "$auth/prod/oauth"), policy, authClock = clock, baseClient = client
            )
            val result = gateway.signIn(AuthCredentials("+1", "user@fixture.invalid", "fixture".toCharArray()))
            assertEquals(listOf("$auth/prod/oauth"), destinations)
            assertEquals(reason, (result as AuthResult.Failure).reason)
        }
    }

    @Test fun deniedInventoryEndpointsNeverDispatchTheToken() = runTest {
        val requests = mutableListOf<Pair<String, String?>>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.url.toString() to request.header("token")
            response(request, 200, """{"code":1,"data":{"thing_list":[]}}""").build()
        }.build()
        val gateway = OkHttpDeviceInventoryGateway(policy, clock, client = client)
        val valid = SessionCredentials("fixture-token", "$api/list", wss, "fixture", 3600L, 0L)
        for (url in listOf("https://other.fixture.invalid/list", "http://inventory.fixture.invalid/list",
            "$api:/list", "$api:0/list", "$api:65536/list", "$api:port/list", "$api:-1/list")) {
            assertEquals(url, InventoryFetchResult.Failure(ConnectivityError.UntrustedEndpoint), gateway.fetchThings(valid.copy(apiUrl = url)))
            assertTrue(url, requests.isEmpty())
        }
        assertTrue(gateway.fetchThings(valid) is InventoryFetchResult.Success)
        assertEquals(listOf("$api/list" to "fixture-token"), requests)
    }

    @Test fun inventoryRedirectDoesNotDeliverTheTokenToAnotherOrigin() = runTest {
        MockWebServer().use { origin ->
            MockWebServer().use { target ->
                val loopback = InetAddress.getByName("127.0.0.1")
                origin.start(loopback, 0)
                target.start(loopback, 0)
                val approved = UriValidator.NormalizedOrigin("http", "127.0.0.1", origin.port)
                val gateway = OkHttpDeviceInventoryGateway(TestLoopbackTrustPolicy(setOf(approved)), clock)
                val session = SessionCredentials("fixture-token", "http://127.0.0.1:${origin.port}/list",
                    wss, "fixture", 3600L, 0L)
                origin.enqueue(MockResponse().setResponseCode(302)
                    .addHeader("Location", "http://127.0.0.1:${target.port}/other"))
                target.enqueue(MockResponse().setResponseCode(403))
                assertEquals(InventoryFetchResult.Failure(ConnectivityError.RedirectRejected), gateway.fetchThings(session))
                assertEquals(1, origin.requestCount)
                assertEquals("fixture-token", origin.takeRequest(1, TimeUnit.SECONDS)?.getHeader("token"))
                assertEquals(0, target.requestCount)
            }
        }
    }
}
