package com.weback.robot.ui.pilot

import androidx.activity.ComponentActivity
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.pilot.PilotSessionController
import com.weback.robot.app.session.DeviceInventoryRepository
import com.weback.robot.app.session.SessionCoordinator
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.domain.model.*
import com.weback.robot.domain.pilot.*
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.protocol.auth.OfflineFixtureAuthGateway
import com.weback.robot.protocol.inventory.OfflineFixtureInventoryGateway
import com.weback.robot.protocol.pilot.PilotReadOnlyFixtureTransport
import com.weback.robot.protocol.ws.OfflineFixtureRealtimeTransport
import com.weback.robot.security.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PilotFreshChallengeTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val origin = "https://loopback.offline.invalid:443"
    private val clock = AuthMonotonicClock { 5000L }
    private val identity = ExpectedCandidateIdentity("a".repeat(40), "com.weback.robot", "fixture", "b".repeat(64))
    private val endpoints = PilotEndpointConfig(origin, pinnedApiOrigin = origin, pinnedWssOrigin = "wss://loopback.offline.invalid:443")
    private val gate = PilotAuthorizationGate(allowedAuthOrigins = setOf(origin),
        allowedEnvironment = PilotEnvironment.OFFLINE_MOCK_FIXTURE, clock = PilotClock { 5000L })
    private var calls = 0
    private var submissions = 0
    private var starts = 0
    private val simulator = SimulatorRobotTransport()
    private val gateway = OfflineFixtureAuthGateway(clock) { credentials ->
        calls++
        val secret = credentials.copySecretChars()
        try {
            assertEquals("+1", credentials.regionCallingCode)
            assertEquals("owner@fixture.invalid", credentials.account)
            assertArrayEquals((if (calls == 1) "first-fixture" else "second-fixture").toCharArray(), secret)
        } finally {
            secret.fill('\u0000')
        }
        if (calls == 1) AuthResult.Failure(AuthFailureReason.ChallengeRequired, "fixture challenge")
        else OfflineFixtureAuthGateway(clock).signIn(credentials)
    }
    private val coordinator = SessionCoordinator(gateway, object : TokenStore {
        override suspend fun save(record: PersistedSessionRecord) = TokenSaveResult.Success
        override suspend fun load() = TokenLoadResult.Empty
        override suspend fun clear() = TokenClearResult.Success
    }, { BootTimeSnapshot("fixture-boot", 5000L, 1_700_000_000_000L) })
    private val controller = PilotSessionController(gate = gate, expectedRuntimeIdentity = identity,
        trustPolicy = AuthorizedPilotEndpointTrustPolicy(endpoints, allowedAuthOrigins = setOf(origin)),
        sessionCoordinator = coordinator, inventoryRepository = DeviceInventoryRepository(coordinator, OfflineFixtureInventoryGateway()),
        pilotAuthGateway = null, pilotWsDelegate = null, simulatorTransport = simulator, authClock = clock,
        telemetryTransportOverride = PilotReadOnlyFixtureTransport(OfflineFixtureRealtimeTransport(clock)), ownsScope = true)
    private var revision by mutableStateOf(0)

    @After fun close() {
        controller.close()
        simulator.close()
    }

    private fun mount() {
        ui.setContent {
            var visible by remember { mutableStateOf(true) }
            if (visible) {
                val mode by controller.pilotModeState.collectAsState()
                val reason by controller.lastAbortReason.collectAsState()
                PilotReadinessSheet(
                    state = PilotSheetUiState(modeState = mode, authorizationId = gate.currentContext?.authorizationId.orEmpty(),
                        modeLabel = "Mock fixture $revision", approvedAuthOrigin = origin, pinnedApiOrigin = null,
                        pinnedWssOrigin = null, remainingObservationMs = 60_000L, connectionState = ConnectionState.Disconnected(),
                        inventoryState = InventoryState.Idle, selectedDevice = null, lastAbortReason = reason,
                        lastDisconnectResult = controller.lastDisconnectResult.collectAsState().value),
                    onStartMockPilot = {
                        starts++
                        controller.activatePilot(PilotAuthorizationContext("mock-$starts", identity,
                            PilotAccountScope(PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT, "+1", "o***@fixture.invalid", "owner@fixture.invalid"),
                            PilotTargetDevice("LaserSlam", "fixture_device", "FIXTURE"), PilotOperation.values().toSet(), endpoints,
                            readOnlyMode = true, physicalRobotCommandsPermitted = false, budgets = PilotRequestBudgets(observationWindowMs = 60_000L),
                            authorizedAtElapsedMs = 5000L, observationDeadlineElapsedMs = 65_000L,
                            externalApproval = PilotExternalApproval("fixture", "fixture", "fixture-$starts"),
                            environment = PilotEnvironment.OFFLINE_MOCK_FIXTURE))
                    },
                    onSubmitCredentials = {
                        submissions++
                        runBlocking { controller.submitCredentials(it) }
                    },
                    onCancelCredentialEntry = {}, onRefreshInventory = {}, onSelectDevice = {},
                    onEmergencyDisconnect = {}, onDismissSheet = { visible = false })
            } else {
                Button(onClick = { visible = true }) { Text("Reopen fixture") }
            }
        }
    }

    private fun tap(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
    private fun input(field: String, value: String) =
        ui.onNodeWithTag("pilot_input_$field").performScrollTo().performTextInput(value)

    private fun challenge() {
        mount()
        tap("btn_start_mock_pilot")
        input("region", "+1")
        input("account", "owner@fixture.invalid")
        input("password", "first-fixture")
        tap("btn_pilot_submit_login")
        ui.onNodeWithTag("pilot_disconnect_status").performScrollTo()
            .assertTextContains("Sign-in stopped. Complete verification manually with the account provider.")
        ui.runOnIdle {
            assertFalse(gate.isAuthorized)
            assertEquals(PilotAbortReason.ChallengeRequired, controller.lastAbortReason.value)
            assertEquals(1, submissions)
            assertEquals(1, calls)
        }
    }

    @Test fun manualHandoffHasOnlyAnInertAccountDisclosure() {
        challenge()
        val disclosure = "Account registration and account recovery are unavailable in this pilot."
        ui.onNodeWithText(disclosure, useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertHasNoClickAction()
        ui.onAllNodes(hasClickAction() and (hasText("registration", substring = true, ignoreCase = true) or
            hasText("recovery", substring = true, ignoreCase = true))).assertCountEquals(0)
        ui.onNodeWithTag("btn_pilot_submit_login").assertDoesNotExist()
    }

    @Test fun clearingTheLastPasswordCharacterBeforeAQueuedSubmitPreservesTheFreshAttempt() {
        challenge()
        tap("btn_start_mock_pilot")
        input("region", "+1")
        input("account", "owner@fixture.invalid")
        input("password", "x")
        val clear = requireNotNull(ui.onNodeWithTag("pilot_input_password")
            .fetchSemanticsNode().config[SemanticsActions.SetText].action)
        val submit = requireNotNull(ui.onNodeWithTag("btn_pilot_submit_login").assertIsEnabled()
            .fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        ui.runOnIdle {
            clear(AnnotatedString(""))
            submit()
            assertEquals("A queued click must recheck the current fields", 1, submissions)
            assertEquals(1, calls)
        }
        input("password", "second-fixture")
        tap("btn_pilot_submit_login")
        ui.runOnIdle {
            assertTrue(controller.pilotModeState.value is PilotModeState.Observing)
            assertEquals(2, submissions)
            assertEquals(2, calls)
        }
    }

    @Test fun onlyAnExplicitCompleteSecondSubmissionCanSignInAfterAChallenge() {
        challenge()
        ui.runOnIdle { revision++ }
        ui.mainClock.advanceTimeBy(1_000)
        tap("btn_pilot_close_sheet")
        ui.onNodeWithText("Reopen fixture").performClick()
        ui.runOnIdle {
            assertFalse(gate.isAuthorized)
            assertEquals(1, starts)
            assertEquals(1, submissions)
            assertEquals(1, calls)
        }
        tap("btn_start_mock_pilot")
        for (field in listOf("region", "account", "password")) {
            val node = ui.onNodeWithTag("pilot_input_$field").fetchSemanticsNode()
            assertEquals("", node.config[SemanticsProperties.EditableText].text)
        }
        input("region", "+1")
        input("account", "owner@fixture.invalid")
        val submit = ui.onNodeWithTag("btn_pilot_submit_login").performScrollTo()
        submit.performTouchInput { click() }
        ui.runOnIdle {
            assertEquals("Incomplete input must not reach the submit callback", 1, submissions)
            assertEquals("Incomplete input must not reach the gateway", 1, calls)
        }
        submit.assertIsNotEnabled()
        input("password", "second-fixture")
        submit.assertIsEnabled()
        ui.runOnIdle { assertEquals(1, submissions); assertEquals(1, calls) }
        submit.performClick()
        ui.runOnIdle {
            assertTrue(controller.pilotModeState.value is PilotModeState.Observing)
            assertEquals(2, starts)
            assertEquals(2, submissions)
            assertEquals(2, calls)
        }
    }
}
