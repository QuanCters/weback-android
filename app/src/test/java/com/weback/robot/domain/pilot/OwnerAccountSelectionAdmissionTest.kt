package com.weback.robot.domain.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** B7-R01/R02/R03/R09/R10, B10-VAL-01/03/10/11: synthetic inputs are not live authority. */
class OwnerAccountSelectionAdmissionTest {
    private val runtime = ExpectedCandidateIdentity(
        candidateCommitSha = "112233445566778899aabbccddeeff0011223344",
        applicationId = "com.weback.robot.pilot",
        versionName = "0.1.0-alpha",
        apkSha256 = "1234567890abcdef1234567890abcdef1234567890abcdef1234567890abcdef"
    )
    private val scope = PilotOwnerAccountSelectionScope(
        purpose = PilotOwnerAccountSelectionPurpose.AUTH_INVENTORY_LOCAL_SELECTION,
        identityEvidenceRef = "PRIVATE-IDENTITY-REVIEW-01",
        identityEvidenceSha256 = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
    )

    private fun ownerContext() = PilotAuthorizationContext(
        authorizationId = "OWNER-SCOPE-ADMISSION-01",
        candidateIdentity = runtime,
        accountScope = PilotAccountScope(
            scopeType = PilotAccountScopeType.PERSONAL_OR_PRODUCTION,
            regionCallingCode = "+1",
            authorizedAccountAlias = "owner***@example.invalid",
            authorizedAccountIdentifier = "owner@example.invalid"
        ),
        targetDevice = PilotTargetDevice("LaserSlam", "r8s_fixture_unit", "R8S-01"),
        permittedOperations = setOf(PilotOperation.LOGIN, PilotOperation.USER_THING_LIST_GET),
        endpointConfig = PilotEndpointConfig(
            approvedAuthOrigin = "https://user.grit-cloud.com:443",
            pinnedApiOrigin = "https://api-us.grit-cloud.com:443",
            endpointProvenanceRef = "PRIVATE-ENDPOINT-REVIEW-01"
        ),
        readOnlyMode = true,
        physicalRobotCommandsPermitted = false,
        budgets = PilotRequestBudgets.strictAuthAndInventoryOnly(),
        authorizedAtElapsedMs = 10_000L,
        observationDeadlineElapsedMs = 910_000L,
        externalApproval = PilotExternalApproval("PO-review-01", "Lead-review-01", "PRIVATE-APPROVAL-01"),
        ownerAccountSelectionScope = scope
    )

    private fun isolatedContext() = ownerContext().copy(
        accountScope = ownerContext().accountScope.copy(
            scopeType = PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT
        ),
        ownerAccountSelectionScope = null
    )

    private fun assertRejected(context: PilotAuthorizationContext, now: Long = 10_000L) {
        val gate = PilotAuthorizationGate()
        assertTrue(gate.activate(context, runtime, now) is GateActivationResult.Rejected)
        assertFalse(gate.isAuthorized)
        assertNull(gate.currentContext)
        assertTrue(gate.acquireAdmission(PilotOperation.LOGIN, now) is AdmissionResult.Denied)
    }

    @Test
    fun p01N01CompleteIsolatedAccountWithoutOwnerExceptionRemainsEligible() {
        val gate = PilotAuthorizationGate()
        assertTrue(gate.activate(isolatedContext(), runtime, 10_000L) is GateActivationResult.Activated)
        assertEquals(PilotAccountScopeType.DEDICATED_ISOLATED_TEST_ACCOUNT, gate.currentContext?.accountScope?.scopeType)
        assertNull(gate.currentContext?.ownerAccountSelectionScope)
    }

    @Test
    fun p02CompleteOwnerBranchPreservesActualAccountClassAndEvidenceBinding() {
        val gate = PilotAuthorizationGate()
        val expected = ownerContext()
        assertEquals(GateActivationResult.Activated(expected), gate.activate(expected, runtime, 10_000L))
        assertEquals(PilotAccountScopeType.PERSONAL_OR_PRODUCTION, gate.currentContext?.accountScope?.scopeType)
        assertEquals("owner@example.invalid", gate.currentContext?.accountScope?.authorizedAccountIdentifier)
        assertEquals("r8s_fixture_unit", gate.currentContext?.targetDevice?.expectedTargetThingName)
        assertEquals(scope, gate.currentContext?.ownerAccountSelectionScope)
    }

    @Test
    fun n02PopulatedOwnerIdentifierWithoutOwnerExceptionIsRejected() {
        assertRejected(ownerContext().copy(ownerAccountSelectionScope = null))
    }

    @Test
    fun n03IsolatedAccountWithEmptyIdentifierIsRejected() {
        assertRejected(isolatedContext().let { it.copy(accountScope = it.accountScope.copy(authorizedAccountIdentifier = " ")) })
    }

    @Test
    fun n04OwnerWithoutExceptionAndWithoutIdentifierIsRejected() {
        assertRejected(ownerContext().let {
            it.copy(accountScope = it.accountScope.copy(authorizedAccountIdentifier = ""), ownerAccountSelectionScope = null)
        })
    }

    @Test
    fun ownerBranchIndependentlyRejectsAnEmptyIdentifier() {
        assertRejected(ownerContext().let { it.copy(accountScope = it.accountScope.copy(authorizedAccountIdentifier = "")) })
    }

    @Test
    fun n05EvidenceDigestCannotReplaceEitherHumanApprovalOrExternalRecord() {
        val valid = ownerContext()
        assertRejected(valid.copy(externalApproval = null))
        assertRejected(valid.copy(externalApproval = valid.externalApproval!!.copy(approvedByProductOwner = "")))
        assertRejected(valid.copy(externalApproval = valid.externalApproval!!.copy(approvedByLeadMaintainer = "")))
        assertRejected(valid.copy(externalApproval = valid.externalApproval!!.copy(externalRecordRef = "")))
        assertRejected(valid.copy(uiConsentCheckedOnly = true))
    }

    @Test
    fun n06AuthorizationRejectsAtItsLiteralDeadline() {
        val gate = PilotAuthorizationGate()
        assertTrue(gate.activate(ownerContext(), runtime, 909_999L) is GateActivationResult.Activated)
        assertRejected(ownerContext(), now = 910_000L)
        assertRejected(ownerContext(), now = 9_999L)
    }

    @Test
    fun n14MissingOrUnsupportedTargetMetadataCannotAdmitOwnerScope() {
        val valid = ownerContext()
        assertRejected(valid.copy(targetDevice = valid.targetDevice.copy(expectedTargetThingName = "")))
        assertRejected(valid.copy(targetDevice = valid.targetDevice.copy(expectedSubTypeFamily = "GyroVacuum")))
        assertRejected(valid.copy(targetDevice = valid.targetDevice.copy(redactedTag = "")))
    }

    @Test
    fun ownerEvidenceReferenceMustBePresentAndNonPlaceholder() {
        for (reference in listOf("", " ", "PLACEHOLDER", "PENDING-REVIEW", "SYNTHETIC_MOCK_WORKFLOW_ONLY", "UI_CONFIRMED")) {
            assertRejected(ownerContext().copy(ownerAccountSelectionScope = scope.copy(identityEvidenceRef = reference)))
        }
    }

    @Test
    fun ownerEvidenceDigestMustBeNonzeroSha256() {
        for (digest in listOf("", "0".repeat(64), "a".repeat(63), "a".repeat(65), "g".repeat(64))) {
            assertRejected(ownerContext().copy(ownerAccountSelectionScope = scope.copy(identityEvidenceSha256 = digest)))
        }
    }

    @Test
    fun isolatedAccountCannotCarryContradictoryOwnerSelectionScope() {
        assertRejected(isolatedContext().copy(ownerAccountSelectionScope = scope))
    }

    @Test
    fun authenticationOnlyCannotCarryOwnerSelectionPurpose() {
        assertRejected(ownerContext().copy(
            permittedOperations = setOf(PilotOperation.LOGIN),
            budgets = PilotRequestBudgets.strictAuthAndInventoryOnly(maxInventoryRequests = 0)
        ))
    }

    @Test
    fun isolatedAuthenticationOnlyRemainsEligibleWithoutSelectionScope() {
        val gate = PilotAuthorizationGate()
        val context = isolatedContext().copy(
            permittedOperations = setOf(PilotOperation.LOGIN),
            budgets = PilotRequestBudgets.strictAuthAndInventoryOnly(maxInventoryRequests = 0)
        )
        assertTrue(gate.activate(context, runtime, 10_000L) is GateActivationResult.Activated)
        assertNull(gate.currentContext?.ownerAccountSelectionScope)
        assertTrue(gate.acquireAdmission(PilotOperation.USER_THING_LIST_GET, 10_000L) is AdmissionResult.Denied)
    }

    @Test
    fun selectionScopeCannotOmitLoginOrEnableWebSocketObservation() {
        assertRejected(ownerContext().copy(permittedOperations = setOf(PilotOperation.USER_THING_LIST_GET)))
        assertRejected(ownerContext().copy(permittedOperations = setOf(
            PilotOperation.LOGIN, PilotOperation.USER_THING_LIST_GET, PilotOperation.WS_TELEMETRY_OBSERVE
        )))
    }

    @Test
    fun ownerBudgetsRejectEachWidenedBoundaryIndependently() {
        val valid = ownerContext()
        val b = valid.budgets
        for (invalid in listOf(
            b.copy(maxLoginAttempts = 2), b.copy(maxPasswordRetries = 1), b.copy(maxCaptchaAutomation = 1),
            b.copy(maxInventoryRequests = 0), b.copy(maxInventoryRequests = 2),
            b.copy(maxInitialWsConnections = 1), b.copy(maxWsReconnectAttempts = 1),
            b.copy(maxPhysicalRobotCommands = 1), b.copy(httpCallTimeoutMs = 15_001L),
            b.copy(observationWindowMs = 900_001L)
        )) assertRejected(valid.copy(budgets = invalid))
        assertRejected(valid.copy(readOnlyMode = false))
        assertRejected(valid.copy(physicalRobotCommandsPermitted = true))
    }

    @Test
    fun ownerGetsOneLoginAndOneInventoryAdmissionAndNoWebSocketAdmission() {
        val gate = PilotAuthorizationGate()
        assertTrue(gate.activate(ownerContext(), runtime, 10_000L) is GateActivationResult.Activated)
        assertTrue(gate.acquireAdmission(PilotOperation.LOGIN, 10_000L) is AdmissionResult.Admitted)
        assertTrue(gate.acquireAdmission(PilotOperation.LOGIN, 10_000L) is AdmissionResult.Denied)
        assertTrue(gate.acquireAdmission(PilotOperation.USER_THING_LIST_GET, 10_000L) is AdmissionResult.Admitted)
        assertTrue(gate.acquireAdmission(PilotOperation.USER_THING_LIST_GET, 10_000L) is AdmissionResult.Denied)
        assertTrue(gate.acquireAdmission(PilotOperation.WS_TELEMETRY_OBSERVE, 10_000L) is AdmissionResult.Denied)
        assertTrue(gate.acquireAdmission(PilotOperation.WS_TELEMETRY_OBSERVE, 10_000L, isReconnect = true) is AdmissionResult.Denied)
    }

    @Test
    fun ownerScopeCannotReplaceExactCandidateOrApkIdentity() {
        val valid = ownerContext()
        assertRejected(valid.copy(candidateIdentity = runtime.copy(candidateCommitSha = "f".repeat(40))))
        assertRejected(valid.copy(candidateIdentity = runtime.copy(apkSha256 = "f".repeat(64))))
        assertRejected(valid.copy(candidateIdentity = runtime.copy(applicationId = "com.weback.robot")))
        assertRejected(valid.copy(candidateIdentity = runtime.copy(versionName = "other")))
    }

    @Test
    fun admissionRetainsExactCredentialAndTargetBindingWithoutCreatingSelection() {
        val gate = PilotAuthorizationGate()
        assertTrue(gate.activate(ownerContext(), runtime, 10_000L) is GateActivationResult.Activated)
        assertFalse(gate.verifyAccountCredentials("+1", "other@example.invalid").first)
        assertFalse(gate.verifyAccountCredentials("+84", "owner@example.invalid").first)
        assertTrue(gate.verifyAccountCredentials("+1", "owner@example.invalid").first)
        assertEquals("r8s_fixture_unit", gate.currentContext?.targetDevice?.expectedTargetThingName)
        assertFalse(PilotAuthorizationGate().isAuthorized)
    }

    @Test
    fun selectionGuardRejectsMissingAndObsoleteAuthorizationBeforeItsContinuation() {
        val gate = PilotAuthorizationGate()
        var called = false
        assertNull(gate.withOwnerSelectionAuthorization(0L) { called = true; true })
        assertFalse(called)
        assertTrue(gate.activate(ownerContext(), runtime, 10_000L) is GateActivationResult.Activated)
        val generation = gate.currentGeneration()
        assertNull(gate.withOwnerSelectionAuthorization(generation - 1L) { called = true; true })
        assertFalse(called)
        gate.revoke()
        assertNull(gate.withOwnerSelectionAuthorization(generation) { called = true; true })
        assertFalse(called)
    }

    @Test
    fun selectionGuardCannotUseAnOldGenerationAfterReplacement() {
        val gate = PilotAuthorizationGate()
        assertTrue(gate.activate(ownerContext(), runtime, 10_000L) is GateActivationResult.Activated)
        val oldGeneration = gate.currentGeneration()
        gate.revoke()
        val replacement = ownerContext().copy(authorizationId = "OWNER-SCOPE-ADMISSION-02")
        assertTrue(gate.activate(replacement, runtime, 10_000L) is GateActivationResult.Activated)
        var oldCalled = false
        assertNull(gate.withOwnerSelectionAuthorization(oldGeneration) { oldCalled = true; true })
        assertFalse(oldCalled)
        assertEquals("OWNER-SCOPE-ADMISSION-02", gate.withOwnerSelectionAuthorization(gate.currentGeneration()) {
            it.authorizationId
        })
    }

    @Test
    fun selectionGuardHoldsGateLockWithoutConsumingTransportBudgetsForEitherAccountBranch() {
        val lockField = PilotAuthorizationGate::class.java.getDeclaredField("lock").apply { isAccessible = true }
        for (context in listOf(ownerContext(), isolatedContext())) {
            val gate = PilotAuthorizationGate()
            assertTrue(gate.activate(context, runtime, 10_000L) is GateActivationResult.Activated)
            val gateLock = lockField.get(gate)
            repeat(2) {
                assertEquals("r8s_fixture_unit", gate.withOwnerSelectionAuthorization(gate.currentGeneration()) { current ->
                    assertTrue(Thread.holdsLock(gateLock))
                    current.targetDevice.expectedTargetThingName
                })
            }
            assertTrue(gate.acquireAdmission(PilotOperation.LOGIN, 10_000L) is AdmissionResult.Admitted)
            assertTrue(gate.acquireAdmission(PilotOperation.USER_THING_LIST_GET, 10_000L) is AdmissionResult.Admitted)
        }
    }

    @Test
    fun selectionGuardRejectsAuthenticationOnlyAndTelemetryScopesWithoutCallingItsContinuation() {
        val authOnly = isolatedContext().copy(
            permittedOperations = setOf(PilotOperation.LOGIN),
            budgets = PilotRequestBudgets.strictAuthAndInventoryOnly(maxInventoryRequests = 0)
        )
        val telemetry = isolatedContext().copy(
            permittedOperations = setOf(PilotOperation.LOGIN, PilotOperation.USER_THING_LIST_GET, PilotOperation.WS_TELEMETRY_OBSERVE),
            budgets = PilotRequestBudgets()
        )
        for (context in listOf(authOnly, telemetry)) {
            val gate = PilotAuthorizationGate()
            assertTrue(gate.activate(context, runtime, 10_000L) is GateActivationResult.Activated)
            var called = false
            assertNull(gate.withOwnerSelectionAuthorization(gate.currentGeneration()) { called = true; true })
            assertFalse(called)
        }
    }
}
