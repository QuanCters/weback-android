package com.weback.robot.control

import com.weback.robot.control.R8sAction.DOCK
import com.weback.robot.control.R8sAction.STANDBY
import com.weback.robot.control.R8sAction.START
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.ControlCompatibility
import com.weback.robot.domain.model.DeviceCapability
import com.weback.robot.domain.model.DeviceCapabilityCategory
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.ObservedOriginSummary
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.pilot.PilotAuthProbeOutcome
import java.io.IOException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlSessionTest {
    @Test
    fun signInWithoutProfileCannotForwardEvenAnAuthenticatedToken() = runTest {
        val f = Fixture(profile = null)
        assertFalse(f.state.profileAvailable)
        f.session.login(credentials())
        f.attemptControl()
        assertEquals(listOf("login"), f.requests)
    }

    @Test
    fun quarantineChallengeAndFailedLoginEndWithoutRetries() = runTest {
        val quarantine = PilotAuthProbeOutcome.QuarantinedDynamicOrigins(
            ObservedOriginSummary("https://example.invalid", "wss://example.invalid", false, "unverified")
        )
        val challenge = PilotAuthProbeOutcome.Failed(AuthFailureReason.ChallengeRequired, "challenge")
        val failed = PilotAuthProbeOutcome.Failed(AuthFailureReason.InvalidCredentials, "denied")
        val offline = PilotAuthProbeOutcome.Failed(AuthFailureReason.NetworkUnavailable, "unreachable")
        val timeout = PilotAuthProbeOutcome.Failed(AuthFailureReason.Timeout, "timeout")
        val rejected = PilotAuthProbeOutcome.Failed(AuthFailureReason.ServerRejected(200, 0, "rejected"), "denied")
        val unverified = PilotAuthProbeOutcome.Failed(AuthFailureReason.UntrustedEndpoint, "TLS")
        for ((result, phase) in listOf(
            quarantine to ControlPhase.UNVERIFIED_ORIGINS,
            challenge to ControlPhase.CHALLENGE,
            offline to ControlPhase.NETWORK_FAILED,
            timeout to ControlPhase.NETWORK_FAILED,
            rejected to ControlPhase.SERVER_REJECTED,
            unverified to ControlPhase.UNTRUSTED_RESPONSE,
            failed to ControlPhase.AUTH_FAILED
        )) {
            val f = Fixture()
            f.auth = result
            f.session.login(credentials())
            assertEquals(phase, f.state.phase)
            f.attemptControl()
            assertEquals(listOf("login"), f.requests)
        }
    }

    @Test
    fun wrongOwnerOrCallingCodeCannotUseTheApprovedAccount() = runTest {
        for (input in listOf(credentials(account = "other@example.invalid"), credentials(code = "+1"))) {
            val f = Fixture()
            f.session.login(input)
            f.attemptControl()
            assertTrue(f.requests.isEmpty())
        }
    }

    @Test
    fun mismatchedApiOrSocketUrlCannotReceiveTheToken() = runTest {
        for (unapproved in listOf(
            token.copy(apiUrl = "https://other.example.invalid/api"),
            token.copy(wssUrl = "wss://other.example.invalid/ws"),
            token.copy(apiUrl = "$API/other"),
            token.copy(wssUrl = "$WSS/other")
        )) {
            val f = Fixture()
            f.auth = PilotAuthProbeOutcome.Authenticated(unapproved)
            f.session.login(credentials())
            f.attemptControl()
            assertEquals(listOf("login"), f.requests)
        }
    }

    @Test
    fun expiredOrFutureIssuedTokenCannotFetchInventory() = runTest {
        for (invalid in listOf(
            token.copy(expiresInSeconds = 0L),
            token.copy(issuedAtElapsedMs = ELAPSED + 1L),
            token.copy(expiresInSeconds = 10L, issuedAtElapsedMs = ELAPSED - 10_000L)
        )) {
            val f = Fixture()
            f.auth = PilotAuthProbeOutcome.Authenticated(invalid)
            f.session.login(credentials())
            f.attemptControl()
            assertEquals(listOf("login"), f.requests)
        }
    }

    @Test
    fun emptyAndFailedInventoryHaveDistinctOutcomesAndNoSocket() = runTest {
        for ((result, phase) in listOf(
            InventoryFetchResult.Success(emptyList()) to ControlPhase.EMPTY,
            InventoryFetchResult.Failure(ConnectivityError.NetworkUnavailable) to ControlPhase.INVENTORY_FAILED
        )) {
            val f = Fixture()
            f.inventory = result
            f.session.login(credentials())
            assertEquals(phase, f.state.phase)
            f.attemptControl()
            assertEquals(listOf("login", "inventory"), f.requests)
        }
    }

    @Test
    fun onlyOneUnambiguousAdminRowCanBeSelected() = runTest {
        for (items in listOf(
            listOf(robot.copy(thingName = OTHER)),
            listOf(robot.copy(subType = "rapido-r7s-")),
            listOf(robot.copy(isAdmin = null)),
            listOf(robot.copy(isAdmin = false)),
            listOf(robot, robot.copy(nickname = "Duplicate")),
            listOf(robot, robot.copy(isAdmin = false))
        )) {
            val f = Fixture()
            f.inventory = InventoryFetchResult.Success(items)
            f.session.login(credentials())
            f.attemptControl()
            assertEquals(listOf("login", "inventory"), f.requests)
            assertNull(f.state.deviceLabel)
        }
    }

    @Test
    fun closeDuringLoginOrInventoryDiscardsTheLateResult() = runTest {
        for (stage in listOf("login", "inventory")) {
            val f = Fixture()
            f.beforeResponse = { if (it == stage) f.session.close() }
            f.session.login(credentials())
            f.attemptControl()
            assertEquals(ControlPhase.DISCONNECTED, f.state.phase)
            assertEquals(if (stage == "login") listOf("login") else listOf("login", "inventory"), f.requests)
        }
    }

    @Test
    fun selectionAndOpenWaitForAPassiveReportEvenWithInventoryTelemetry() = runTest {
        val f = Fixture()
        f.inventory = InventoryFetchResult.Success(listOf(robot.copy(thingName = OTHER, nickname = "Other"), robot))
        f.session.login(credentials())
        assertEquals(ControlPhase.SELECT, f.state.phase)
        assertEquals("Kitchen", f.state.deviceLabel)
        assertEquals(listOf("login", "inventory"), f.requests)
        f.session.select()
        assertEquals(ControlPhase.CONNECTING, f.state.phase)
        f.session.select()
        f.socket.open()
        assertEquals(ControlPhase.WAITING, f.state.phase)
        assertNull(f.state.battery)
        assertNull(f.state.mode)
        f.attemptControl()
        assertEquals(listOf("login", "inventory", "open"), f.requests)

        f.socket.receive(report())
        assertEquals(ControlPhase.READY, f.state.phase)
        assertEquals(88, f.state.battery)
        assertEquals("1.2.3", f.state.firmware)
        assertEquals(R8sMode.STANDBY, f.state.mode)
        assertEquals(setOf(START, DOCK), f.state.available)
        assertTrue(f.socket.sent.isEmpty())
    }

    @Test
    fun incompleteAmbiguousAndUntrustedReportsCannotAuthorizeMovement() = runTest {
        val good = report()
        val invalid = mapOf(
            "wrong target" to good.replace(THING, OTHER),
            "wrong event" to good.replace("thing_status_update", "other"),
            "truncated" to good.dropLast(1),
            "missing firmware" to good.replace("vendor_firmware_version", "other"),
            "wrong firmware" to good.replace("1.2.3", "1.2.4"),
            "missing error" to good.replace("error_info", "other"),
            "fault" to good.replace("NoError", "UnknownFault"),
            "offline" to good.replace("true", "false"),
            "string connection" to good.replace("true", "\"true\""),
            "missing battery" to good.replace("battery_level", "other"),
            "negative" to good.replace("88", "-1"),
            "out of range" to good.replace("88", "101"),
            "string battery" to good.replace("88", "\"88\""),
            "unknown mode" to report("Unknown"),
            "conflicting connection" to good.replace("true", "false,\"connected\":true"),
            "oversized" to good.dropLast(1) + ""","padding":"${"x".repeat(1_048_576)}"}"""
        )
        for ((reason, frame) in invalid) {
            val f = Fixture()
            f.connect()
            f.socket.receive(frame)
            assertTrue(reason, f.state.available.isEmpty())
            f.attemptControl()
        }
    }

    @Test
    fun startUsesTheApprovedThresholdAndDockIsUnavailableWhileCharging() = runTest {
        val f = Fixture()
        f.connect()
        f.socket.receive(report(battery = 26))
        assertFalse(START in f.state.available)
        f.deny(START)
        f.socket.receive(report(battery = 27))
        assertEquals(setOf(START, DOCK), f.state.available)
        f.socket.receive(report("Charging", 27))
        assertEquals(R8sMode.CHARGING, f.state.mode)
        assertEquals(setOf(START), f.state.available)
        f.deny(DOCK)
        f.socket.receive(report("Cleaning"))
        assertEquals(R8sMode.CLEANING, f.state.mode)
        assertEquals(setOf(STANDBY, DOCK), f.state.available)
        f.deny(START)
        f.socket.receive(report("Backcharging"))
        assertEquals(R8sMode.RETURNING, f.state.mode)
        assertEquals(setOf(STANDBY), f.state.available)
        f.deny(DOCK)
    }

    @Test
    fun profileCanWithholdAnOtherwiseEligibleAction() = runTest {
        val f = Fixture(approvedProfile(allowed = setOf(START)))
        f.ready()
        assertEquals(setOf(START), f.state.available)
        f.deny(DOCK)
    }

    @Test
    fun cancelledFabricatedAndCrossSessionReviewsCannotConfirmANewReview() = runTest {
        val f = Fixture()
        f.ready()
        val cancelled = f.review(START)
        f.session.cancelReview()
        assertNull(f.state.review)
        val current = f.review(START)
        assertNotSame(cancelled, current)
        val other = Fixture()
        other.ready()
        f.session.confirm(cancelled)
        f.session.confirm(CommandReview(START))
        f.session.confirm(other.review(START))
        assertTrue(f.socket.sent.isEmpty())
        assertTrue(other.socket.sent.isEmpty())
    }

    @Test
    fun changingStatusWithinTheSameModeRevokesTheReview() = runTest {
        for ((before, after, action) in listOf(
            Triple("Charging", "DirCharging", START),
            Triple("DirCharging", "Pilecharging", START),
            Triple("Cleaning", "AutoClean", DOCK)
        )) {
            val f = Fixture()
            f.ready(before)
            val consent = f.review(action)
            f.socket.receive(report(before))
            assertTrue(f.state.review === consent)
            f.socket.receive(report(after))
            f.session.confirm(consent)
            assertTrue("Stale review sent after $before changed to $after", f.socket.sent.isEmpty())
            assertNull(f.state.review)
            assertTrue(action in f.state.available)
            f.session.confirm(f.review(action))
            f.assertOnlyCommand(if (action == START) "AutoClean" else "BackCharging")
        }
    }

    @Test
    fun unsafeReportsRevokeReviewEvenIfEligibilityLaterReturns() = runTest {
        for (unsafe in listOf(
            report("Cleaning"),
            report(battery = 26),
            report().replace("NoError", "UnknownFault"),
            report().replace("1.2.3", "1.2.4"),
            report().replace("vendor_firmware_version", "other"),
            report().replace("true", "false")
        )) {
            val f = Fixture()
            f.ready()
            val review = f.review(START)
            f.socket.receive(unsafe)
            assertNull(f.state.review)
            assertFalse(START in f.state.available)
            f.socket.receive(report())
            f.session.confirm(review)
            assertTrue(f.socket.sent.isEmpty())
        }
    }

    @Test
    fun staleReportCannotBeConfirmedEvenBeforeNextTick() = runTest {
        val f = Fixture()
        f.ready()
        val review = f.review(START)
        f.elapsed += MAX_REPORT_AGE + 1L
        f.session.confirm(review)
        assertTrue(f.socket.sent.isEmpty())
        f.session.tick()
        assertTrue(f.state.available.isEmpty())
        assertNull(f.state.review)
        f.socket.receive(report())
        f.session.confirm(review)
        assertTrue(f.socket.sent.isEmpty())
    }

    @Test
    fun anotherRobotCannotRefreshOrReplaceTheSelectedReport() = runTest {
        val f = Fixture()
        f.ready()
        val consent = f.review(START)
        f.elapsed += MAX_REPORT_AGE - 1L
        f.socket.receive(report("Cleaning", 99).replace(THING, OTHER))
        assertEquals(ControlPhase.READY, f.state.phase)
        assertTrue(f.state.review === consent)
        assertEquals(setOf(START, DOCK), f.state.available)
        assertEquals(R8sMode.STANDBY, f.state.mode)
        assertEquals(88, f.state.battery)
        f.elapsed += 2L
        f.session.tick()
        f.attemptControl()
    }

    @Test
    fun expiryBeforeSelectionCannotOpenASocket() = runTest {
        val f = Fixture()
        f.session.login(credentials())
        assertEquals(ControlPhase.SELECT, f.state.phase)
        f.elapsed += SESSION_LIMIT + 1L
        f.session.select()
        assertEquals(ControlPhase.EXPIRED, f.state.phase)
        assertEquals(listOf("login", "inventory"), f.requests)
    }

    @Test
    fun tokenProfileAndSessionExpiryEachPreventConfirmationWithoutATick() = runTest {
        for (deadline in listOf("token", "profile", "session")) {
            val f = Fixture()
            if (deadline == "token") f.auth = PilotAuthProbeOutcome.Authenticated(token.copy(expiresInSeconds = 1L))
            f.connect()
            if (deadline == "session") f.elapsed += SESSION_LIMIT - 500L
            f.socket.receive(report())
            val review = f.review(START)
            if (deadline == "profile") f.utc = APPROVAL_END + 1L else f.elapsed += 1_000L
            f.session.confirm(review)
            assertEquals(deadline, ControlPhase.EXPIRED, f.state.phase)
            assertNull(f.state.review)
            f.socket.receive(report())
            f.attemptControl()
            assertEquals(ControlPhase.EXPIRED, f.state.phase)
        }
    }

    @Test
    fun startRequiresConfirmationAndSendsOneFlatAutoCleanRequest() = runTest {
        val f = Fixture()
        f.ready()
        val review = f.review(START)
        var atEnqueue: ControlState? = null
        f.socket.enqueue = {
            atEnqueue = f.state
            true
        }
        f.session.confirm(review)
        assertEquals(ControlOutcome.PENDING, atEnqueue?.outcome)
        assertEquals(ControlOutcome.QUEUED, f.state.outcome)
        assertEquals(START, f.state.lastAction)
        assertEquals(R8sMode.STANDBY, f.state.mode)
        assertNull(f.state.review)
        assertTrue(f.state.available.isEmpty())
        f.session.confirm(review)
        f.socket.receive(report("Cleaning"))
        assertEquals(R8sMode.CLEANING, f.state.mode)
        assertEquals(ControlOutcome.QUEUED, f.state.outcome)
        f.session.review(STANDBY)
        assertNull(f.state.review)
        f.assertOnlyCommand("AutoClean")
    }

    @Test
    fun standbyWhileCleaningUsesTheReviewedStandbyToken() = runTest {
        val f = Fixture()
        f.ready("Cleaning")
        f.session.confirm(f.review(STANDBY))
        f.assertOnlyCommand("Standby")
        assertEquals(ControlOutcome.QUEUED, f.state.outcome)
        assertEquals(R8sMode.CLEANING, f.state.mode)
    }

    @Test
    fun dockSeparatesQueueingReturningAndChargingWithoutInferringAcknowledgement() = runTest {
        val f = Fixture()
        f.ready()
        val review = f.review(DOCK)
        f.session.confirm(review)
        assertEquals(R8sMode.STANDBY, f.state.mode)
        assertEquals(ControlOutcome.QUEUED, f.state.outcome)
        f.socket.receive(report("Charging").replace(THING, OTHER))
        assertEquals(R8sMode.STANDBY, f.state.mode)
        assertEquals(ControlOutcome.QUEUED, f.state.outcome)
        f.socket.receive(report("Backcharging"))
        assertEquals(R8sMode.RETURNING, f.state.mode)
        assertEquals(ControlOutcome.QUEUED, f.state.outcome)
        f.socket.receive(report("Charging"))
        assertEquals(R8sMode.CHARGING, f.state.mode)
        assertEquals(ControlOutcome.QUEUED, f.state.outcome)
        f.elapsed += OUTCOME_TIMEOUT + 1L
        f.session.tick()
        assertEquals(ControlOutcome.UNKNOWN, f.state.outcome)
        f.socket.receive(report("Charging"))
        f.session.confirm(review)
        f.session.review(START)
        assertNull(f.state.review)
        assertTrue(f.state.available.isEmpty())
        assertEquals(ControlOutcome.UNKNOWN, f.state.outcome)
        f.assertOnlyCommand("BackCharging")
    }

    @Test
    fun rejectedEnqueueIsDistinctFromAnUncertainSendAndDoesNotRetry() = runTest {
        val f = Fixture()
        f.ready()
        val review = f.review(DOCK)
        f.socket.enqueue = { false }
        f.session.confirm(review)
        assertEquals(ControlOutcome.REJECTED, f.state.outcome)
        f.session.confirm(review)
        f.elapsed += OUTCOME_TIMEOUT + 1L
        f.session.tick()
        assertEquals(ControlOutcome.REJECTED, f.state.outcome)
        f.assertOnlyCommand("BackCharging")
    }

    @Test
    fun interruptedSendCannotBeTreatedAsSafelyRejectedOrRetried() = runTest {
        val f = Fixture()
        f.ready()
        val review = f.review(START)
        f.socket.enqueue = { throw IOException("Send interrupted") }
        f.session.confirm(review)
        assertEquals(ControlOutcome.UNKNOWN, f.state.outcome)
        f.session.confirm(review)
        f.session.tick()
        f.assertOnlyCommand("AutoClean")
    }

    @Test
    fun serverClosingRevokesReviewBeforeTheFinalCloseCallback() = runTest {
        val f = Fixture()
        f.ready()
        val review = f.review(DOCK)
        f.socket.listener.onClosing(f.socket, 1000, "Closing")
        f.session.confirm(review)
        assertNull(f.state.review)
        f.socket.listener.onClosed(f.socket, 1000, "Closed")
        f.socket.receive(report())
        f.attemptControl()
        assertEquals(ControlPhase.DISCONNECTED, f.state.phase)
        assertEquals(listOf("login", "inventory", "open"), f.requests)
    }

    @Test
    fun closeDuringEnqueueCannotBeOverwrittenByTheReturningReceipt() = runTest {
        val f = Fixture()
        f.ready()
        f.socket.enqueue = {
            f.session.close()
            true
        }
        f.session.confirm(f.review(START))
        assertEquals(ControlPhase.DISCONNECTED, f.state.phase)
        assertEquals(ControlOutcome.UNKNOWN, f.state.outcome)
        f.assertOnlyCommand("AutoClean")
    }

    @Test
    fun disconnectFailureOrExpiryAfterEnqueueLeavesAnUnknownOutcome() = runTest {
        for (event in listOf("disconnect", "failure", "expiry")) {
            val f = Fixture()
            f.ready()
            val review = f.review(START)
            f.session.confirm(review)
            assertEquals(ControlOutcome.QUEUED, f.state.outcome)
            when (event) {
                "disconnect" -> f.session.close()
                "failure" -> f.socket.fail()
                "expiry" -> {
                    f.utc = APPROVAL_END + 1L
                    f.session.tick()
                }
            }
            val expected = if (event == "expiry") ControlPhase.EXPIRED else ControlPhase.DISCONNECTED
            assertEquals(event, expected, f.state.phase)
            assertEquals(ControlOutcome.UNKNOWN, f.state.outcome)
            f.socket.open()
            f.socket.receive(report("Cleaning"))
            f.session.confirm(review)
            f.session.select()
            f.session.tick()
            assertEquals(expected, f.state.phase)
            assertEquals(ControlOutcome.UNKNOWN, f.state.outcome)
            assertTrue(f.state.available.isEmpty())
            f.assertOnlyCommand("AutoClean")
        }
    }

    @Test
    fun closedSessionCannotResumeFromALateOpenOrReport() = runTest {
        val f = Fixture()
        f.ready()
        val review = f.review(DOCK)
        f.session.close()
        assertTrue(f.socket.closed)
        assertTrue(f.closed)
        f.socket.open()
        f.socket.receive(report())
        f.session.confirm(review)
        f.session.login(credentials())
        f.attemptControl()
        assertNull(f.state.mode)
        assertEquals(ControlPhase.DISCONNECTED, f.state.phase)
        assertEquals(listOf("login", "inventory", "open"), f.requests)
    }

    internal class Fixture(profile: ControlProfile? = approvedProfile()) : ControlCloud {
        var elapsed = ELAPSED
        var utc = APPROVAL_END - 60_000L
        val socket = FakeSocket()
        val requests = mutableListOf<String>()
        var auth: PilotAuthProbeOutcome = PilotAuthProbeOutcome.Authenticated(token)
        var inventory: InventoryFetchResult = InventoryFetchResult.Success(listOf(robot))
        var beforeResponse: (String) -> Unit = {}
        var closed = false
        val session = ControlSession(profile, this, AuthMonotonicClock { elapsed }) { utc }
        val state get() = session.state.value

        override suspend fun login(credentials: AuthCredentials): PilotAuthProbeOutcome {
            requests += "login"
            beforeResponse("login")
            return auth
        }

        override suspend fun inventory(session: SessionCredentials): InventoryFetchResult {
            requests += "inventory"
            beforeResponse("inventory")
            return inventory
        }

        override fun open(session: SessionCredentials, listener: WebSocketListener): WebSocket {
            requests += "open"
            socket.listener = listener
            return socket
        }

        override fun close() {
            closed = true
        }

        suspend fun connect() {
            session.login(credentials())
            session.select()
            socket.open()
            assertEquals(ControlPhase.WAITING, state.phase)
        }

        suspend fun ready(mode: String = "Standby") {
            connect()
            socket.receive(report(mode))
            assertEquals(ControlPhase.READY, state.phase)
            assertTrue(socket.sent.isEmpty())
        }

        fun review(action: R8sAction): CommandReview {
            session.review(action)
            val review = checkNotNull(state.review)
            assertEquals(action, review.action)
            assertTrue(socket.sent.isEmpty())
            return review
        }

        fun deny(action: R8sAction) {
            session.review(action)
            assertNull(state.review)
            session.confirm(CommandReview(action))
            assertTrue(socket.sent.isEmpty())
        }

        fun attemptControl() {
            session.select()
            session.tick()
            assertTrue(state.available.isEmpty())
            for (action in R8sAction.entries) deny(action)
        }

        fun assertOnlyCommand(status: String) {
            val expected = """
                {
                  "opt":"send_to_device",
                  "sub_type":"rapido-r8s-",
                  "thing_name":"rapido-r8s-unit001",
                  "topic_name":"${'$'}aws/things/rapido-r8s-unit001/shadow/update",
                  "topic_payload":{"state":{"working_status":"$status"}}
                }
            """
            assertEquals(listOf("login", "inventory", "open"), requests)
            assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(socket.sent.single()))
        }
    }

    internal class FakeSocket : WebSocket {
        lateinit var listener: WebSocketListener
        val sent = mutableListOf<String>()
        var closed = false
        var enqueue: () -> Boolean = { true }

        override fun request() = Request.Builder().url(WSS).build()
        override fun queueSize() = 0L
        override fun send(text: String): Boolean {
            sent += text
            return enqueue()
        }

        override fun send(bytes: ByteString): Boolean {
            sent += "unexpected binary message"
            return false
        }

        override fun close(code: Int, reason: String?): Boolean {
            closed = true
            return true
        }

        override fun cancel() {
            closed = true
        }

        fun open() {
            val response = Response.Builder().request(request()).protocol(Protocol.HTTP_1_1)
                .code(101).message("Switching Protocols").build()
            listener.onOpen(this, response)
        }

        fun receive(frame: String) = listener.onMessage(this, frame)
        fun fail() = listener.onFailure(this, IOException("Fixture disconnect"), null)
    }

    private companion object {
        const val API = "https://example.invalid/api"
        const val WSS = "wss://example.invalid/ws"
        const val ELAPSED = 100_000L
        const val APPROVAL_END = 1_900_000_000_000L
        const val SESSION_LIMIT = 30_000L
        const val MAX_REPORT_AGE = 5_000L
        const val OUTCOME_TIMEOUT = 2_000L
        const val THING = "rapido-r8s-unit001"
        const val OTHER = "rapido-r8s-unit002"
        const val OWNER = "owner@example.invalid"

        val token = SessionCredentials("synthetic-token", API, WSS, "fixture", 120L, ELAPSED)
        val robot = DeviceInventoryItem(
            thingName = THING,
            subType = "rapido-r8s-",
            nickname = "Kitchen",
            isAdmin = true,
            capability = DeviceCapability(
                "rapido-r8s-", DeviceCapabilityCategory.LASER_SLAM, ControlCompatibility.MvpSupportedShadowWs
            ),
            initialState = RobotState(batteryPercentage = 92, mode = RobotMode.IDLE)
        )

        fun credentials(account: String = OWNER, code: String = "+84") =
            AuthCredentials(code, account, "fixture".toCharArray())

        fun approvedProfile(allowed: Set<R8sAction> = setOf(START, STANDBY, DOCK)) = ControlProfile(
            account = OWNER,
            callingCode = "+84",
            apiUrl = API,
            wssUrl = WSS,
            thing = THING,
            subType = "rapido-r8s-",
            firmware = "1.2.3",
            minStartBattery = 27,
            allowed = allowed,
            validUntilUtcMs = APPROVAL_END,
            sessionLimitMs = SESSION_LIMIT,
            reportMaxAgeMs = MAX_REPORT_AGE,
            outcomeTimeoutMs = OUTCOME_TIMEOUT
        )

        fun report(mode: String = "Standby", battery: Int = 88) = """
            {"notify_info":"thing_status_update","thing_name":"$THING",
             "thing_status":{"connected":true,"vendor_firmware_version":"1.2.3",
             "battery_level":$battery,"error_info":"NoError","working_status":"$mode"}}
        """.trimIndent()
    }
}
