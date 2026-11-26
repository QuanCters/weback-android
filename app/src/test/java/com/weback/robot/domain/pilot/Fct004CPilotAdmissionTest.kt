package com.weback.robot.domain.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Fct004CPilotAdmissionTest {

    private val pilotRuntimeIdentity = RuntimeAppIdentity(
        applicationId = "com.weback.robot.pilot",
        versionName = "0.1.0-alpha",
        versionCode = 1,
        pilotBuildEnabled = true
    )

    private val offlineRuntimeIdentity = RuntimeAppIdentity(
        applicationId = "com.weback.robot",
        versionName = "0.1.0-alpha",
        versionCode = 1,
        pilotBuildEnabled = false
    )

    private val candidateIdentity = ExpectedCandidateIdentity(
        candidateCommitSha = "b0ce6ff1b3f65da67673d1e0cf7959b4266250ca",
        applicationId = "com.weback.robot.pilot",
        versionName = "0.1.0-alpha",
        apkSha256 = "3c933db2160c4407f44b3393dffdd3cf372074e5b06f8b29089ee0408e9fa90e"
    )

    private fun validFct004CContext(
        authorizationId: String = "FCT004C-PILOT-20261126-01",
        identity: ExpectedCandidateIdentity = candidateIdentity,
        accountScope: PilotAccountScope = PilotAccountScope(
            scopeType = PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT,
            regionCallingCode = "+1",
            authorizedAccountAlias = "t***@test.invalid",
            authorizedAccountIdentifier = "pilot-test@test.invalid"
        ),
        targetDevice: PilotTargetDevice = PilotTargetDevice(
            expectedSubTypeFamily = "LaserSlam",
            expectedTargetThingName = "laser_target_01",
            redactedTag = "LASER_TARGET_01"
        ),
        permittedOperations: Set<PilotOperation> = setOf(
            PilotOperation.LOGIN,
            PilotOperation.USER_THING_LIST_GET
        ),
        endpointConfig: PilotEndpointConfig = PilotEndpointConfig(
            approvedAuthOrigin = "https://user.grit-cloud.com:443",
            approvedAuthPath = "/prod/oauth",
            pinnedApiOrigin = "https://api-us.grit-cloud.com:443",
            pinnedWssOrigin = null,
            requireProvenanceVerification = true
        ),
        budgets: PilotRequestBudgets = PilotRequestBudgets.zeroWebSocketPilot(),
        authorizedAtElapsedMs: Long = 10_000L,
        observationDeadlineElapsedMs: Long = 10_000L + budgets.observationWindowMs,
        externalApproval: PilotExternalApproval? = PilotExternalApproval(
            approvedByProductOwner = "PO-Human",
            approvedByLeadMaintainer = "Lead-Human",
            externalRecordRef = "EXT-AUTH-FCT004C-20261126-01",
            productOwnerApproved = true,
            leadMaintainerApproved = true
        ),
        uiConsentCheckedOnly: Boolean = false,
        environment: PilotEnvironment = PilotEnvironment.LIVE_PILOT
    ) = PilotAuthorizationContext(
        authorizationId = authorizationId,
        candidateIdentity = identity,
        accountScope = accountScope,
        targetDevice = targetDevice,
        permittedOperations = permittedOperations,
        endpointConfig = endpointConfig,
        readOnlyMode = true,
        physicalRobotCommandsPermitted = false,
        budgets = budgets,
        authorizedAtElapsedMs = authorizedAtElapsedMs,
        observationDeadlineElapsedMs = observationDeadlineElapsedMs,
        externalApproval = externalApproval,
        uiConsentCheckedOnly = uiConsentCheckedOnly,
        environment = environment
    )

    @Test
    fun ac461_1_validZeroWsFct004CContextActivatesAndBlocksWebSocketOperations() {
        var nowMs = 10_000L
        val gate = PilotAuthorizationGate(clock = PilotClock { nowMs })
        val ctx = validFct004CContext()

        val activation = gate.activate(ctx, pilotRuntimeIdentity, nowMs)
        assertTrue("Expected zero-WS FCT-004C context to activate: $activation", activation is GateActivationResult.Activated)
        assertTrue(gate.isAuthorized)

        // LOGIN admitted once, second denied by budget
        val login1 = gate.acquireAdmission(PilotOperation.LOGIN, nowElapsedMs = nowMs)
        assertTrue(login1 is AdmissionResult.Admitted)
        val login2 = gate.acquireAdmission(PilotOperation.LOGIN, nowElapsedMs = nowMs)
        assertTrue(login2 is AdmissionResult.Denied)
        assertEquals(PilotAbortReason.BudgetExhausted, (login2 as AdmissionResult.Denied).reason)

        // USER_THING_LIST_GET admitted once, second denied by budget
        val inv1 = gate.acquireAdmission(PilotOperation.USER_THING_LIST_GET, nowElapsedMs = nowMs)
        assertTrue(inv1 is AdmissionResult.Admitted)
        val inv2 = gate.acquireAdmission(PilotOperation.USER_THING_LIST_GET, nowElapsedMs = nowMs)
        assertTrue(inv2 is AdmissionResult.Denied)
        assertEquals(PilotAbortReason.BudgetExhausted, (inv2 as AdmissionResult.Denied).reason)

        // WS_TELEMETRY_OBSERVE strictly denied (0 WS initial and 0 reconnect)
        assertTrue(gate.authorizeOperation(PilotOperation.WS_TELEMETRY_OBSERVE, nowMs) is GateCheckResult.Denied)
        assertTrue(
            gate.acquireAdmission(
                operation = PilotOperation.WS_TELEMETRY_OBSERVE,
                nowElapsedMs = nowMs,
                isReconnect = false
            ) is AdmissionResult.Denied
        )
        assertTrue(
            gate.acquireAdmission(
                operation = PilotOperation.WS_TELEMETRY_OBSERVE,
                nowElapsedMs = nowMs,
                isReconnect = true
            ) is AdmissionResult.Denied
        )
    }

    @Test
    fun ac461_1_rejectsInvalidZeroWsBudgetsWhilePreservingFct004ABChecks() {
        val gate = PilotAuthorizationGate()

        // Zero-WS FCT-004C must reject maxInitialWsConnections > 0, reconnects > 0, window > 900_000L, timeout > 15_000L, commands > 0
        assertTrue(
            gate.activate(
                validFct004CContext(budgets = PilotRequestBudgets.zeroWebSocketPilot().copy(maxInitialWsConnections = 1)),
                pilotRuntimeIdentity,
                nowElapsedMs = 10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(budgets = PilotRequestBudgets.zeroWebSocketPilot().copy(maxWsReconnectAttempts = 1)),
                pilotRuntimeIdentity,
                nowElapsedMs = 10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(budgets = PilotRequestBudgets.zeroWebSocketPilot(observationWindowMs = 900_001L)),
                pilotRuntimeIdentity,
                nowElapsedMs = 10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(budgets = PilotRequestBudgets.zeroWebSocketPilot(httpCallTimeoutMs = 15_001L)),
                pilotRuntimeIdentity,
                nowElapsedMs = 10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(budgets = PilotRequestBudgets.zeroWebSocketPilot().copy(maxPhysicalRobotCommands = 1)),
                pilotRuntimeIdentity,
                nowElapsedMs = 10_000L
            ) is GateActivationResult.Rejected
        )

        // FCT-004A/B context with WS_TELEMETRY_OBSERVE rejects > 1 initial WS connection, accepts 0..1 and 30m window
        assertTrue(
            gate.activate(
                validFct004CContext(
                    authorizationId = "FCT004B-TOO-MANY-WS",
                    permittedOperations = setOf(PilotOperation.LOGIN, PilotOperation.USER_THING_LIST_GET, PilotOperation.WS_TELEMETRY_OBSERVE),
                    budgets = PilotRequestBudgets(maxInitialWsConnections = 2)
                ),
                pilotRuntimeIdentity,
                nowElapsedMs = 10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(
                    authorizationId = "FCT004B-ZERO-WS-ALLOWED",
                    permittedOperations = setOf(PilotOperation.LOGIN, PilotOperation.USER_THING_LIST_GET, PilotOperation.WS_TELEMETRY_OBSERVE),
                    budgets = PilotRequestBudgets(maxInitialWsConnections = 0, maxWsReconnectAttempts = 3, observationWindowMs = 1_800_000L)
                ),
                pilotRuntimeIdentity,
                nowElapsedMs = 10_000L
            ) is GateActivationResult.Activated
        )
    }

    @Test
    fun ac461_1_rejectsUnapprovedExternalApprovalAndIdentityOrScopeMismatches() {
        val gate = PilotAuthorizationGate()

        // Missing or unapproved countersigned flags
        assertTrue(gate.activate(validFct004CContext(externalApproval = null), pilotRuntimeIdentity, 10_000L) is GateActivationResult.Rejected)
        assertTrue(
            gate.activate(
                validFct004CContext(externalApproval = PilotExternalApproval.pendingTemplate()),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(
                    externalApproval = PilotExternalApproval("PO-Human", "Lead-Human", "REF-1", productOwnerApproved = false, leadMaintainerApproved = true)
                ),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(
                    externalApproval = PilotExternalApproval("PO-Human", "Lead-Human", "REF-1", productOwnerApproved = true, leadMaintainerApproved = false)
                ),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )

        // Runtime identity mismatches
        assertTrue(
            gate.activate(
                validFct004CContext(),
                pilotRuntimeIdentity.copy(applicationId = "com.other.app"),
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(),
                pilotRuntimeIdentity.copy(versionName = "9.9.9"),
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(),
                pilotRuntimeIdentity.copy(versionCode = 0),
                10_000L
            ) is GateActivationResult.Rejected
        )

        // Unapproved auth origin or path
        assertTrue(
            gate.activate(
                validFct004CContext(
                    endpointConfig = PilotEndpointConfig(
                        approvedAuthOrigin = "https://evil.example.invalid:443",
                        approvedAuthPath = "/prod/oauth"
                    )
                ),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(
                    endpointConfig = PilotEndpointConfig(
                        approvedAuthOrigin = "https://user.grit-cloud.com:443",
                        approvedAuthPath = "/other/path"
                    )
                ),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )
    }

    @Test
    fun ac461_2_rejectsOfflineBuildCheckboxOnlyMockAndPlaceholderAuthorizationsAndNeverPersists() {
        val gate = PilotAuthorizationGate()

        // Defaults to OFFLINE_DEFAULT / disabled
        assertFalse(gate.isAuthorized)
        assertNull(gate.currentContext)

        // Offline build (pilotBuildEnabled = false) MUST reject LIVE_PILOT
        val offlineCtx = validFct004CContext(
            identity = candidateIdentity.copy(applicationId = "com.weback.robot")
        )
        assertTrue(gate.activate(offlineCtx, offlineRuntimeIdentity, 10_000L) is GateActivationResult.Rejected)

        // UI checkbox alone MUST NOT authorize live networking
        assertTrue(
            gate.activate(validFct004CContext(uiConsentCheckedOnly = true), pilotRuntimeIdentity, 10_000L)
                is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(validFct004CContext(), pilotRuntimeIdentity, 10_000L, isUiCheckboxOnly = true)
                is GateActivationResult.Rejected
        )

        // OFFLINE_MOCK_FIXTURE environment MUST NOT authorize live gate
        assertTrue(
            gate.activate(
                validFct004CContext(environment = PilotEnvironment.OFFLINE_MOCK_FIXTURE),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )

        // Mock-shaped authorizations (even if environment = LIVE_PILOT) MUST be rejected
        assertTrue(
            gate.activate(
                validFct004CContext(
                    authorizationId = "MOCK-OFFLINE-PILOT-1",
                    externalApproval = PilotExternalApproval("SYNTHETIC_MOCK_WORKFLOW_ONLY", "SYNTHETIC_MOCK_WORKFLOW_ONLY", "MOCK-FIXTURE-1")
                ),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(
                    identity = candidateIdentity.copy(applicationId = "com.weback.robot.mock")
                ),
                pilotRuntimeIdentity.copy(applicationId = "com.weback.robot.mock"),
                10_000L
            ) is GateActivationResult.Rejected
        )

        // Placeholder template fields MUST be rejected
        assertTrue(
            gate.activate(
                validFct004CContext(authorizationId = "FCT004C-PILOT-AUTH-PENDING"),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(
                    externalApproval = PilotExternalApproval("PO-Human", "Lead-Human", "EXT-AUTH-FCT004C-PENDING")
                ),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(
                    identity = candidateIdentity.copy(
                        candidateCommitSha = "0".repeat(40),
                        apkSha256 = "0".repeat(64)
                    )
                ),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(
                    accountScope = PilotAccountScope(
                        PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT,
                        "+1",
                        "t***@test.invalid",
                        "TEST_ACCOUNT_EMAIL_PLACEHOLDER"
                    )
                ),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )
        assertTrue(
            gate.activate(
                validFct004CContext(
                    targetDevice = PilotTargetDevice(
                        "LaserSlam",
                        "AUTHORIZED_ROBOT_THING_NAME_PLACEHOLDER",
                        "LASER_TARGET_PLACEHOLDER"
                    )
                ),
                pilotRuntimeIdentity,
                10_000L
            ) is GateActivationResult.Rejected
        )

        assertFalse(gate.isAuthorized)

        // Simulated restart has zero persisted authorization
        assertTrue(gate.activate(validFct004CContext(), pilotRuntimeIdentity, 10_000L) is GateActivationResult.Activated)
        val restartedGate = PilotAuthorizationGate()
        assertFalse(restartedGate.isAuthorized)
        assertNull(restartedGate.currentContext)
    }

    @Test
    fun ac461_1_enforces15MinMonotonicWindowExpiryAndNonReplayability() {
        var nowMs = 10_000L
        var expiredCallbackGen: Long? = null
        val gate = PilotAuthorizationGate(clock = PilotClock { nowMs })
        gate.attachOnWindowExpiredListener { gen -> expiredCallbackGen = gen }

        val ctx = validFct004CContext(authorizedAtElapsedMs = 10_000L)
        assertTrue(gate.activate(ctx, pilotRuntimeIdentity, nowMs) is GateActivationResult.Activated)
        val activeGen = gate.currentGeneration()

        // Just before 15-min deadline (900_000L ms)
        nowMs = 909_999L
        assertTrue(gate.authorizeOperation(PilotOperation.LOGIN, nowMs) is GateCheckResult.Allowed)

        // At exact 15-min deadline -> expired & revoked
        nowMs = 910_000L
        val expired = gate.authorizeOperation(PilotOperation.USER_THING_LIST_GET, nowMs)
        assertTrue(expired is GateCheckResult.Denied)
        assertEquals(PilotAbortReason.ObservationWindowExpired, (expired as GateCheckResult.Denied).reason)
        assertFalse(gate.isAuthorized)
        assertEquals(activeGen, expiredCallbackGen)

        // Consumed authorization ID cannot be replayed
        nowMs = 15_000L
        val replay = gate.activate(ctx, pilotRuntimeIdentity, nowMs)
        assertTrue(replay is GateActivationResult.Rejected)
    }
}
