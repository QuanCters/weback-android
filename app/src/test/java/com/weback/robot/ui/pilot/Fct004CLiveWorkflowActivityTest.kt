package com.weback.robot.ui.pilot

import android.content.Context
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.BuildConfig
import com.weback.robot.MainActivity
import com.weback.robot.app.pilot.PilotSessionController
import com.weback.robot.app.session.DeviceInventoryRepository
import com.weback.robot.app.session.SessionCoordinator
import com.weback.robot.core.AppContainer
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.BootSessionTimeProvider
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.core.DefaultAppContainer
import com.weback.robot.core.DefaultDispatcherProvider
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.PersistedSessionRecord
import com.weback.robot.domain.pilot.ExpectedCandidateIdentity
import com.weback.robot.domain.pilot.GateActivationResult
import com.weback.robot.domain.pilot.PilotAbortReason
import com.weback.robot.domain.pilot.PilotAccountScope
import com.weback.robot.domain.pilot.PilotAccountScopeType
import com.weback.robot.domain.pilot.PilotAuthorizationContext
import com.weback.robot.domain.pilot.PilotAuthorizationGate
import com.weback.robot.domain.pilot.PilotClock
import com.weback.robot.domain.pilot.PilotEndpointConfig
import com.weback.robot.domain.pilot.PilotEnvironment
import com.weback.robot.domain.pilot.PilotExternalApproval
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.pilot.PilotOperation
import com.weback.robot.domain.pilot.PilotRequestBudgets
import com.weback.robot.domain.pilot.PilotTargetDevice
import com.weback.robot.domain.pilot.RuntimeAppIdentity
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.protocol.auth.AuthEnvelopeConfig
import com.weback.robot.protocol.auth.DisabledPasswordlessRefreshStrategy
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedAuthGateway
import com.weback.robot.protocol.pilot.PilotCapabilityRestrictedInventoryGateway
import com.weback.robot.protocol.ws.ConnectionConfig
import com.weback.robot.protocol.ws.OkHttpWebSocketTransport
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.InMemoryDiagnosticLogger
import com.weback.robot.security.PilotActiveCallRegistry
import com.weback.robot.security.PilotClientFactory
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.TokenClearResult
import com.weback.robot.security.TokenLoadResult
import com.weback.robot.security.TokenSaveResult
import com.weback.robot.security.TokenStore
import com.weback.robot.security.UriValidator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress

@RunWith(AndroidJUnit4::class)
class Fct004CLiveWorkflowActivityTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private var activeHarness: LiveActivityHarness? = null

    @After
    fun tearDown() {
        MainActivity.testContainerOverride = null
        MainActivity.testLiveAuthorizationContext = null
        activeHarness?.close()
        activeHarness = null
    }

    @Test
    fun test11StepLiveWorkflowInPilotBuildAndOfflineIsolationInDebugBuild() {
        if (!BuildConfig.PILOT_INTERNET_CAPABLE) {
            verifyOfflineDebugBuildBlocksLiveWorkflow()
            return
        }

        val harness = createLiveHarness(preApproveDynamicOrigins = true)
        activeHarness = harness
        MainActivity.testContainerOverride = harness.container
        MainActivity.testLiveAuthorizationContext = harness.liveContext

        harness.server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "code": 1,
                      "data": {
                        "api_url": "${harness.originHttp}/api",
                        "wss_url": "ws://127.0.0.1:${harness.server.port}/ws",
                        "region_name": "us",
                        "jwt_token": "jwt_live_pilot_test_token_123",
                        "expired_time": 3600
                      }
                    }
                    """.trimIndent()
                )
        )
        harness.server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "code": 1,
                      "data": {
                        "thing_list": [
                          {
                            "thing_name": "live_laser_target_01",
                            "sub_type": "xs-x8-eu",
                            "thing_nickname": "Living Laser",
                            "is_admin": true
                          },
                          {
                            "thing_name": "unrelated_gyro_02",
                            "sub_type": "x20-gyro",
                            "thing_nickname": "Unrelated Gyro",
                            "is_admin": false
                          }
                        ]
                      }
                    }
                    """.trimIndent()
                )
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()

            // Step 1: Default OFFLINE_DEFAULT startup + preserved simulator
            composeRule.onNodeWithTag("simulator_badge").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_clean").performScrollTo().assertIsEnabled()
            assertFalse(harness.container.pilotAuthorizationGate.isAuthorized)
            assertEquals(PilotModeState.OfflineDefault, harness.controller.pilotModeState.value)

            // Step 2: Open PilotReadinessSheet -> explicit live authorization review
            composeRule.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("btn_review_live_pilot").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("pilot_live_auth_review_card").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("pilot_auth_summary").performScrollTo().assertTextContains("LIVE_AUTH_REVIEW", substring = true)
            assertEquals(0, harness.server.requestCount)

            // Step 3: External approval context validation -> AuthorizedReady
            composeRule.onNodeWithTag("btn_validate_live_auth").performScrollTo().performClick()
            composeRule.waitForIdle()
            assertTrue(harness.controller.pilotModeState.value is PilotModeState.AuthorizedReady)

            // Step 4: FLAG_SECURE active during credential entry & buffer captures mutable secret
            var capturedBuffer: EphemeralPasswordBuffer? = null
            scenario.onActivity { activity ->
                val flags = activity.window.attributes.flags
                assertTrue(
                    "FLAG_SECURE must be active during credential entry",
                    (flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
                )
                capturedBuffer = activity.activePasswordBuffer
            }
            composeRule.onNodeWithTag("pilot_input_region").performScrollTo().performTextInput("+1")
            composeRule.onNodeWithTag("pilot_input_account").performScrollTo().performTextInput("pilot-live@test.invalid")
            composeRule.onNodeWithTag("pilot_input_password").performScrollTo().performTextInput("LiveSecret99!")
            assertNotNull(capturedBuffer)
            assertTrue(capturedBuffer!!.length > 0)

            // Step 5 & 6: Single LOGIN -> sanitized auth result (buffer wiped, FLAG_SECURE cleared)
            composeRule.onNodeWithTag("btn_pilot_submit_login").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                harness.controller.pilotModeState.value is PilotModeState.Observing
            }
            composeRule.waitForIdle()

            assertTrue("EphemeralPasswordBuffer must be wiped after submit", capturedBuffer!!.isWiped())
            scenario.onActivity { activity ->
                val flagsAfterLogin = activity.window.attributes.flags
                assertEquals(0, flagsAfterLogin and WindowManager.LayoutParams.FLAG_SECURE)
            }
            assertEquals(1, harness.server.requestCount)
            val loginReq = harness.server.takeRequest()
            assertEquals("/prod/oauth", loginReq.path)
            val loginJson = Json.parseToJsonElement(loginReq.body.readUtf8()).jsonObject
            val loginHeader = loginJson["header"]!!.jsonObject
            val loginPayload = loginJson["payload"]!!.jsonObject
            assertEquals("6.1.7", loginHeader["api_version"]!!.jsonPrimitive.content)
            assertEquals("WeBack", loginHeader["app_name"]!!.jsonPrimitive.content)
            assertEquals("yugong_app", loginHeader["client_id"]!!.jsonPrimitive.content)
            assertEquals("en", loginHeader["language"]!!.jsonPrimitive.content)
            assertEquals("login", loginPayload["opt"]!!.jsonPrimitive.content)

            composeRule.onNodeWithTag("pilot_auth_summary").performScrollTo()
                .assertTextContains("AUTHENTICATED_READ_ONLY (ZERO_WS)", substring = true)

            // Step 7: Pre-approved continuation -> zero WS connections
            assertTrue(harness.controller.connectionState.value is ConnectionState.Disconnected)
            composeRule.onNodeWithTag("pilot_selected_status").performScrollTo()
                .assertTextContains("Zero WebSocket policy active", substring = true)

            // Step 8 & 9: Single USER_THING_LIST_GET -> exact target robot & capability summary (zero WS)
            composeRule.onNodeWithTag("btn_pilot_refresh_inventory").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                harness.controller.targetInventorySummary.value != null
            }
            composeRule.waitForIdle()

            assertEquals(2, harness.server.requestCount)
            val invReq = harness.server.takeRequest()
            assertEquals("/api", invReq.path)
            val invJson = Json.parseToJsonElement(invReq.body.readUtf8()).jsonObject
            assertEquals("user_thing_list_get", invJson["opt"]!!.jsonPrimitive.content)
            assertTrue(harness.controller.connectionState.value is ConnectionState.Disconnected)

            composeRule.onNodeWithTag("pilot_target_inventory_summary", useUnmergedTree = true)
                .assertExists()
            composeRule.onNodeWithTag("pilot_device_list").performScrollTo()
                .assertIsDisplayed()
                .assertTextContains("Living Laser [LIVE_LASER_01]", substring = true)
                .assertTextContains("LASER_SLAM", substring = true)
                .assertTextContains("MvpSupportedShadowWs", substring = true)
                .assertTextContains("TARGET_VERIFIED_READ_ONLY (ZERO_WS)", substring = true)

            // Raw thing_name, unrelated robots, and Observe/WS buttons must NEVER be exposed
            composeRule.onNodeWithText("live_laser_target_01", substring = true).assertDoesNotExist()
            composeRule.onNodeWithText("Unrelated Gyro", substring = true).assertDoesNotExist()
            composeRule.onNodeWithText("unrelated_gyro_02", substring = true).assertDoesNotExist()
            assertTrue(composeRule.onAllNodesWithTag("btn_observe_live_laser_target_01").fetchSemanticsNodes().isEmpty())

            // Step 10: Emergency Disconnect & Wipe
            composeRule.onNodeWithTag("btn_pilot_emergency_disconnect").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                harness.controller.pilotModeState.value == PilotModeState.OfflineDefault &&
                    harness.controller.lastDisconnectResult.value != null
            }
            composeRule.waitForIdle()

            assertNull(harness.controller.targetInventorySummary.value)
            assertTrue(harness.tokenStore.clearCalls >= 1)
            assertNull(harness.tokenStore.savedRecord)
            composeRule.onNodeWithTag("pilot_auth_summary").performScrollTo()
                .assertTextContains("OFFLINE_DEFAULT", substring = true)
            composeRule.onNodeWithTag("pilot_disconnect_status").performScrollTo()
                .assertTextContains("USER_EMERGENCY_DISCONNECT", substring = true)
                .assertTextContains("Storage Cleared=true", substring = true)

            val sanitizedExport = harness.controller.exportSanitizedReport(
                harness.logBuffer + listOf(
                    """{"pwd":"LiveSecret99!","thing_name":"live_laser_target_01"}""",
                    "account=pilot-live@test.invalid",
                    "token: jwt_live_pilot_test_token_123"
                )
            )
            assertFalse(sanitizedExport.contains("LiveSecret99!"))
            assertFalse(sanitizedExport.contains("live_laser_target_01"))
            assertFalse(sanitizedExport.contains("pilot-live@test.invalid"))
            assertFalse(sanitizedExport.contains("jwt_live_pilot_test_token_123"))

            // Step 11: Return to OFFLINE_DEFAULT & preserved offline simulator
            composeRule.onNodeWithTag("btn_pilot_close_sheet").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("simulator_badge").assertIsDisplayed()
            composeRule.onNodeWithTag("btn_clean").performScrollTo().assertIsEnabled()
        }
    }

    @Test
    fun testQuarantineTerminationAndTeardownBufferWipeInPilotBuild() {
        if (!BuildConfig.PILOT_INTERNET_CAPABLE) {
            return
        }

        val harness = createLiveHarness(preApproveDynamicOrigins = false)
        activeHarness = harness
        MainActivity.testContainerOverride = harness.container
        MainActivity.testLiveAuthorizationContext = harness.liveContext

        // Server returns unapproved dynamic origins -> conservative quarantine termination
        harness.server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "code": 1,
                      "data": {
                        "api_url": "https://unapproved-api.example.invalid/api",
                        "wss_url": "wss://unapproved-wss.example.invalid/ws",
                        "region_name": "us",
                        "jwt_token": "jwt_untrusted_should_not_persist",
                        "expired_time": 3600
                      }
                    }
                    """.trimIndent()
                )
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("btn_review_live_pilot").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("btn_validate_live_auth").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("pilot_input_region").performScrollTo().performTextInput("+1")
            composeRule.onNodeWithTag("pilot_input_account").performScrollTo().performTextInput("pilot-live@test.invalid")
            composeRule.onNodeWithTag("pilot_input_password").performScrollTo().performTextInput("QuarantinePass1!")
            composeRule.onNodeWithTag("btn_pilot_submit_login").performScrollTo().performClick()

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                harness.controller.pilotModeState.value == PilotModeState.OfflineDefault &&
                    harness.controller.lastQuarantinedObservation.value != null &&
                    harness.controller.lastDisconnectResult.value != null
            }
            composeRule.waitForIdle()

            // Zero TokenStore saves, only 1 HTTP login request (zero inventory calls), authorization revoked
            assertEquals(0, harness.tokenStore.saveCalls)
            assertEquals(1, harness.server.requestCount)
            assertFalse(harness.container.pilotAuthorizationGate.isAuthorized)
            composeRule.onNodeWithTag("pilot_endpoint_review").performScrollTo()
                .assertTextContains("unapproved-api.example.invalid", substring = true)
                .assertTextContains("Quarantine Terminated", substring = true)
            composeRule.onNodeWithTag("pilot_disconnect_status").performScrollTo()
                .assertTextContains("UNTRUSTED_ORIGIN_REJECTED", substring = true)
            composeRule.onNodeWithTag("pilot_auth_summary").performScrollTo()
                .assertTextContains("OFFLINE_DEFAULT", substring = true)
            scenario.onActivity { activity ->
                assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    @Test
    fun testMissingExternalApprovalFailsClosedAndTeardownWipesBuffer() {
        if (!BuildConfig.PILOT_INTERNET_CAPABLE) {
            return
        }

        val harness = createLiveHarness(preApproveDynamicOrigins = true)
        activeHarness = harness
        MainActivity.testContainerOverride = harness.container
        MainActivity.testLiveAuthorizationContext = null

        var bufferRef: EphemeralPasswordBuffer? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("btn_review_live_pilot").performScrollTo().performClick()
            composeRule.waitForIdle()

            // Without countersigned external context, validation MUST fail closed
            composeRule.onNodeWithTag("btn_validate_live_auth").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("pilot_live_review_error").performScrollTo().assertIsDisplayed()
            assertFalse(harness.container.pilotAuthorizationGate.isAuthorized)
            assertEquals(0, harness.server.requestCount)

            // Now stage valid context, enter secret, and close Activity to verify teardown wipe
            MainActivity.testLiveAuthorizationContext = harness.liveContext
            composeRule.onNodeWithTag("btn_validate_live_auth").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("pilot_input_password").performScrollTo().performTextInput("TeardownSecret88!")
            scenario.onActivity { activity ->
                bufferRef = activity.activePasswordBuffer
                assertTrue(bufferRef!!.length > 0)
            }
        }
        composeRule.waitForIdle()
        assertNotNull(bufferRef)
        assertTrue("Activity teardown must wipe EphemeralPasswordBuffer", bufferRef!!.isWiped())
    }

    @Test
    fun testOfflineMockPilotWorkflowRemainsAvailableInCurrentBuild() {
        val harness = createLiveHarness(preApproveDynamicOrigins = true)
        activeHarness = harness
        MainActivity.testContainerOverride = harness.container

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("btn_start_mock_pilot").performScrollTo().performClick()
            composeRule.waitForIdle()
            assertTrue(harness.container.offlineMockPilotController.pilotModeState.value is PilotModeState.AuthorizedReady)
            assertEquals(0, harness.server.requestCount)
        }
    }

    private fun verifyOfflineDebugBuildBlocksLiveWorkflow() {
        val harness = createLiveHarness(preApproveDynamicOrigins = true)
        activeHarness = harness
        MainActivity.testContainerOverride = harness.container
        MainActivity.testLiveAuthorizationContext = harness.liveContext

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
            composeRule.waitForIdle()
            assertTrue(composeRule.onAllNodesWithTag("btn_review_live_pilot").fetchSemanticsNodes().isEmpty())

            val activation = harness.controller.activatePilot(harness.liveContext)
            assertTrue("Offline debug build must reject LIVE_PILOT", activation is GateActivationResult.Rejected)
            assertEquals(PilotModeState.OfflineDefault, harness.controller.pilotModeState.value)
            assertEquals(0, harness.server.requestCount)
        }
    }

    private fun createLiveHarness(preApproveDynamicOrigins: Boolean): LiveActivityHarness {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatchers = DefaultDispatcherProvider()
        val authClock = AuthMonotonicClock { 10_000L }
        val timeProvider = BootSessionTimeProvider { BootTimeSnapshot("boot_live_test", 10_000L, 1_700_000_000_000L) }
        val originHttp = "http://127.0.0.1:${server.port}"
        val endpointConfig = if (preApproveDynamicOrigins) {
            PilotEndpointConfig(
                approvedAuthOrigin = originHttp,
                approvedAuthPath = "/prod/oauth",
                pinnedApiOrigin = "https://127.0.0.1:${server.port}",
                pinnedWssOrigin = "wss://127.0.0.1:${server.port}",
                requireProvenanceVerification = true
            )
        } else {
            PilotEndpointConfig(
                approvedAuthOrigin = originHttp,
                approvedAuthPath = "/prod/oauth",
                pinnedApiOrigin = null,
                pinnedWssOrigin = null,
                requireProvenanceVerification = true
            )
        }

        val loopbackPolicy = TestLoopbackTrustPolicy(
            setOf(
                UriValidator.NormalizedOrigin("http", "127.0.0.1", server.port),
                UriValidator.NormalizedOrigin("ws", "127.0.0.1", server.port)
            )
        )
        val pilotTrust = AuthorizedPilotEndpointTrustPolicy(
            endpointConfig = endpointConfig,
            allowedAuthOrigins = setOf(originHttp),
            allowLoopbackForHermeticTests = true
        )
        val gate = PilotAuthorizationGate(
            allowedAuthOrigins = setOf(originHttp),
            allowedEnvironment = PilotEnvironment.LIVE_PILOT,
            clock = PilotClock { authClock.elapsedRealtimeMs() }
        )
        val logBuffer = mutableListOf<String>()
        val logger = InMemoryDiagnosticLogger(logBuffer)
        val activeCalls = PilotActiveCallRegistry()
        val pilotClient = PilotClientFactory.buildPilotOkHttpClient(
            trustPolicy = pilotTrust,
            activeCallRegistry = activeCalls,
            admissionGate = gate,
            authClock = authClock
        )
        val router = RegionEndpointRouter(globalOverrideUrl = "$originHttp/prod/oauth")
        val pilotAuth = PilotCapabilityRestrictedAuthGateway(
            router = router,
            trustPolicy = loopbackPolicy,
            authClock = authClock,
            logger = logger,
            dispatchers = dispatchers,
            envelopeConfig = AuthEnvelopeConfig(),
            baseClient = pilotClient,
            pilotEndpointTrustPolicy = pilotTrust,
            admissionGate = gate
        )
        val pilotInv = PilotCapabilityRestrictedInventoryGateway(
            delegate = OkHttpDeviceInventoryGateway(
                trustPolicy = loopbackPolicy,
                authClock = authClock,
                dispatchers = dispatchers,
                logger = logger,
                client = pilotClient
            ),
            admissionGate = gate,
            authClock = authClock,
            pilotEndpointTrustPolicy = pilotTrust
        )
        val tokenStore = RecordingTokenStore()
        val coordinator = SessionCoordinator(
            authGateway = pilotAuth,
            tokenStore = tokenStore,
            timeProvider = timeProvider,
            refreshStrategy = DisabledPasswordlessRefreshStrategy,
            logger = logger
        )
        val invRepo = DeviceInventoryRepository(coordinator, pilotInv)
        val wsDelegate = OkHttpWebSocketTransport(
            trustPolicy = loopbackPolicy,
            authClock = authClock,
            dispatchers = dispatchers,
            connectionConfig = ConnectionConfig(reconnectDelayMs = 4_000L, maxReconnectAttempts = 0),
            client = pilotClient
        )
        val baseContainer = DefaultAppContainer(
            dispatcherProvider = dispatchers,
            context = context,
            authClock = authClock
        )
        val controller = PilotSessionController(
            gate = gate,
            expectedRuntimeIdentity = null,
            trustPolicy = pilotTrust,
            sessionCoordinator = coordinator,
            inventoryRepository = invRepo,
            pilotAuthGateway = pilotAuth,
            pilotWsDelegate = wsDelegate,
            simulatorTransport = SimulatorRobotTransport(dispatcherProvider = dispatchers),
            authClock = authClock,
            dispatchers = dispatchers,
            logger = logger,
            activeCallRegistry = activeCalls,
            runtimeAppIdentity = RuntimeAppIdentity(
                applicationId = BuildConfig.APPLICATION_ID,
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                pilotBuildEnabled = BuildConfig.PILOT_INTERNET_CAPABLE
            )
        )
        val container = object : AppContainer by baseContainer {
            override val pilotAuthorizationGate: PilotAuthorizationGate = gate
            override val pilotSessionController: PilotSessionController = controller
            override fun close() {
                controller.close()
                baseContainer.close()
            }
        }
        val liveContext = PilotAuthorizationContext(
            authorizationId = "FCT004C-UI-ACTIVITY-01",
            candidateIdentity = ExpectedCandidateIdentity(
                candidateCommitSha = "bc7f6d61234567890abcdef1234567890abcdef1",
                applicationId = BuildConfig.APPLICATION_ID,
                versionName = BuildConfig.VERSION_NAME,
                apkSha256 = "d".repeat(64)
            ),
            accountScope = PilotAccountScope(
                scopeType = PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT,
                regionCallingCode = "+1",
                authorizedAccountAlias = "p***@test.invalid",
                authorizedAccountIdentifier = "pilot-live@test.invalid"
            ),
            targetDevice = PilotTargetDevice(
                expectedSubTypeFamily = "LaserSlam",
                expectedTargetThingName = "live_laser_target_01",
                redactedTag = "LIVE_LASER_01"
            ),
            permittedOperations = setOf(PilotOperation.LOGIN, PilotOperation.USER_THING_LIST_GET),
            endpointConfig = endpointConfig,
            readOnlyMode = true,
            physicalRobotCommandsPermitted = false,
            budgets = PilotRequestBudgets.zeroWebSocketPilot(),
            authorizedAtElapsedMs = 10_000L,
            observationDeadlineElapsedMs = 910_000L,
            externalApproval = PilotExternalApproval(
                approvedByProductOwner = "PO_TEST_SIGNER",
                approvedByLeadMaintainer = "LEAD_TEST_SIGNER",
                externalRecordRef = "EXT-FCT004C-TEST-01",
                productOwnerApproved = true,
                leadMaintainerApproved = true
            ),
            uiConsentCheckedOnly = false,
            environment = PilotEnvironment.LIVE_PILOT
        )
        return LiveActivityHarness(
            server = server,
            originHttp = originHttp,
            tokenStore = tokenStore,
            logBuffer = logBuffer,
            controller = controller,
            container = container,
            liveContext = liveContext
        )
    }

    private class RecordingTokenStore : TokenStore {
        var saveCalls: Int = 0
            private set
        var clearCalls: Int = 0
            private set
        var savedRecord: PersistedSessionRecord? = null
            private set

        override suspend fun save(record: PersistedSessionRecord): TokenSaveResult {
            saveCalls++
            savedRecord = record
            return TokenSaveResult.Success
        }

        override suspend fun load(): TokenLoadResult =
            savedRecord?.let { TokenLoadResult.Loaded(it) } ?: TokenLoadResult.Empty

        override suspend fun clear(): TokenClearResult {
            clearCalls++
            savedRecord = null
            return TokenClearResult.Success
        }
    }

    private class LiveActivityHarness(
        val server: MockWebServer,
        val originHttp: String,
        val tokenStore: RecordingTokenStore,
        val logBuffer: List<String>,
        val controller: PilotSessionController,
        val container: AppContainer,
        val liveContext: PilotAuthorizationContext
    ) : AutoCloseable {
        override fun close() {
            runCatching { container.close() }
            runCatching { server.shutdown() }
        }
    }
}
