package com.weback.robot.control

import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.security.PilotClientFactory
import com.weback.robot.ui.theme.WeBackTheme
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(AndroidJUnit4::class)
class ControlScreenTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private val ready = ControlState(
        phase = ControlPhase.READY,
        profileAvailable = true,
        deviceLabel = "Living room",
        firmware = "1.2.3",
        battery = 64,
        mode = R8sMode.STANDBY,
        available = setOf(R8sAction.START, R8sAction.DOCK)
    )
    private var state by mutableStateOf(ControlState())
    private var signIns = 0
    private var selections = 0
    private var cancellations = 0
    private var disconnections = 0
    private val reviews = mutableListOf<R8sAction>()
    private val confirmations = mutableListOf<CommandReview>()

    private fun show(
        initial: ControlState = ControlState(),
        fontScale: Float = 1f,
        checkLogin: (AuthCredentials) -> Unit = {}
    ) {
        state = initial
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                WeBackTheme(dynamicColor = false) {
                    ControlScreen(
                        state = state,
                        onLogin = { credentials ->
                            signIns++
                            try {
                                checkLogin(credentials)
                            } finally {
                                credentials.wipeSecret()
                            }
                        },
                        onSelect = { selections++ },
                        onReview = { reviews.add(it) },
                        onConfirm = { confirmations.add(it) },
                        onCancel = { cancellations++ },
                        onDisconnect = { disconnections++ }
                    )
                }
            }
        }
    }

    private fun input(tag: String, value: String) =
        ui.onNodeWithTag(tag).performScrollTo().performTextInput(value)

    private fun assertBlankForm() {
        for (tag in listOf("control_region", "control_account", "control_password")) {
            val field = ui.onNodeWithTag(tag).fetchSemanticsNode()
            assertTrue(field.config[SemanticsProperties.EditableText].text.isEmpty())
        }
    }

    @Test fun signInCheckRequiresExplicitInputAndMasksTheSecret() {
        val password = "sample P@ss 84"
        show { credentials ->
            assertEquals("+84", credentials.regionCallingCode)
            assertEquals("fixture@example.invalid", credentials.account)
            val chars = credentials.copySecretChars()
            try {
                assertTrue(password.toCharArray().contentEquals(chars))
            } finally {
                chars.fill('\u0000')
            }
        }
        ui.onNodeWithText("WeBack Control").assertIsDisplayed()
        ui.onNodeWithText("Link your R8S in WeBack.", substring = true).assertExists()
        ui.onNodeWithText("an approved device profile", substring = true).assertExists()
        ui.onNodeWithText("does not save your password", substring = true).assertExists()
        ui.onNodeWithText("Close session").assertDoesNotExist()
        val check = ui.onNodeWithText("Check sign-in")
        check.assertIsNotEnabled()
        input("control_region", "bad")
        input("control_account", "fixture@example.invalid")
        input("control_password", password)
        check.assertIsNotEnabled()
        ui.onNodeWithTag("control_region").performScrollTo().performTextReplacement("+84")
        ui.onNodeWithTag("control_password")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        val nodes = ui.onAllNodes(SemanticsMatcher("all nodes") { true }, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertFalse(nodes.any { password in it.config.toString() })
        assertEquals(0, signIns)
        check.performScrollTo().assertIsEnabled().performClick()
        check.assertIsNotEnabled()
        assertBlankForm()
        assertEquals(1, signIns)
        assertFalse(ShadowLog.getLogs().any { password in it.msg.orEmpty() })
    }

    @Test fun credentialsStayOutOfSavedStateAndClearOnBackground() {
        show(ControlState(profileAvailable = true))
        val values = listOf("0086", "fixture@example.invalid", "sample-secret")
        fun fillForm() {
            input("control_region", values[0])
            input("control_account", values[1])
            input("control_password", values[2])
            ui.onNodeWithText("Sign in").assertIsEnabled()
        }
        fillForm()
        ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertBlankForm()
        ui.onNodeWithText("Sign in").assertIsNotEnabled()
        fillForm()
        val bytes = ui.runOnIdle {
            val bundle = Bundle()
            InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(ui.activity, bundle)
            bundle.putString("oracle", "positive-control")
            val parcel = Parcel.obtain()
            try {
                parcel.writeBundle(bundle)
                parcel.marshall()
            } finally {
                parcel.recycle()
            }
        }
        val decoded = listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE).map { bytes.toString(it) }
        assertTrue(decoded.any { "positive-control" in it })
        values.forEach { value -> assertFalse(decoded.any { value in it }) }
        assertEquals(0, signIns)
    }

    @Test fun quarantineAndSignInFailuresOnlyAllowClosingTheSession() {
        val origin = "https://fixture.invalid"
        show(ControlState(phase = ControlPhase.UNVERIFIED_ORIGINS, origins = origin))
        ui.onNodeWithText("Unverified servers").assertExists()
        ui.onNodeWithText(origin).performScrollTo().assertIsDisplayed()
        ui.onAllNodes(hasClickAction()).assertCountEquals(1)
        val statuses = mapOf(
            ControlPhase.SIGNING_IN to "Signing in…",
            ControlPhase.AUTH_FAILED to "Sign-in failed",
            ControlPhase.NETWORK_FAILED to "Could not reach WeBack. Check your internet connection.",
            ControlPhase.SERVER_REJECTED to "WeBack declined the sign-in request. This app could not verify the account.",
            ControlPhase.UNTRUSTED_RESPONSE to "Could not verify the connection or the WeBack response. The session has ended.",
            ControlPhase.CHALLENGE to "Verification required",
            ControlPhase.INVENTORY_FAILED to "Could not load devices",
            ControlPhase.EMPTY to "WeBack returned no devices for this account",
            ControlPhase.TARGET_MISSING to "No verified R8S",
            ControlPhase.DISCONNECTED to "Disconnected",
            ControlPhase.EXPIRED to "Session expired"
        )
        for ((phase, status) in statuses) {
            state = ready.copy(phase = phase, origins = origin)
            ui.onNodeWithText(status).performScrollTo().assertIsDisplayed()
            if (phase == ControlPhase.EMPTY) {
                ui.onNodeWithText("Check the account and region in WeBack before linking your R8S.").performScrollTo().assertIsDisplayed()
                ui.onNodeWithText("No devices linked").assertDoesNotExist()
            }
            ui.onNodeWithText(origin).assertDoesNotExist()
            ui.onNodeWithText("Living room").assertDoesNotExist()
            ui.onNodeWithTag("control_password").assertDoesNotExist()
            ui.onAllNodes(hasClickAction()).assertCountEquals(1)
            ui.onNodeWithText("Close session").performScrollTo().assertIsEnabled().performClick()
        }
        assertEquals(statuses.size, disconnections)
        assertEquals(0, signIns)
        assertEquals(0, selections)
        assertTrue(reviews.isEmpty())
        assertTrue(confirmations.isEmpty())
    }

    @Test
    @Config(qualifiers = "vi-rVN-w320dp-h480dp-port-mdpi")
    fun chinaLoginShowsTimeoutSeparatelyFromAnUnreachableHost() {
        show(failedSignIn("0086", UnknownHostException()), fontScale = 1.6f)
        val unreachable = "Không kết nối được với WeBack. Hãy kiểm tra kết nối Internet."
        ui.onNodeWithText(unreachable).performScrollTo().assertIsDisplayed()
        state = failedSignIn("+86", SocketTimeoutException())
        ui.onNodeWithText("Đã hết thời gian chờ đăng nhập WeBack. Hãy thử lại sau.")
            .performScrollTo().assertIsDisplayed()
        ui.onNodeWithText(unreachable).assertDoesNotExist()
        ui.onAllNodes(hasClickAction()).assertCountEquals(1)
        ui.onNodeWithText("Đóng phiên").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, disconnections)
    }

    @Test fun wholeCallDeadlineIsNotReportedAsNetworkLoss() {
        show(failedSignIn("0086", InterruptedIOException("timeout")))
        ui.onNodeWithText("WeBack sign-in timed out. Try again later.").assertIsDisplayed()
        ui.onAllNodes(hasClickAction()).assertCountEquals(1)
        ui.onNodeWithText("Close session").assertIsEnabled()
    }

    @Test fun invalidUtf8InSuccessfulResponseEndsAsUnverified() {
        assertEquals(ControlPhase.UNTRUSTED_RESPONSE, failedSignIn("+86", null).phase)
    }

    @Test fun failedPeerVerificationEndsAsUnverified() {
        assertEquals(ControlPhase.UNTRUSTED_RESPONSE, failedSignIn("0086", SSLPeerUnverifiedException("fixture")).phase)
    }

    @Test fun httpFailureDoesNotImplyAccountRejection() {
        show(failedSignIn("+86", null, httpStatus = 503))
        val neutral = "WeBack returned an error. This app could not verify the account."
        val declined = "WeBack declined the sign-in request. This app could not verify the account."
        ui.onNodeWithText(neutral).assertIsDisplayed()
        ui.onNodeWithText(declined).assertDoesNotExist()
        ui.onAllNodes(hasClickAction()).assertCountEquals(1)
        ui.onNodeWithText("Close session").assertIsEnabled()
        state = failedSignIn("+86", null, httpStatus = 200)
        ui.onNodeWithText(declined).assertIsDisplayed()
        ui.onNodeWithText(neutral).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "vi-rVN-w320dp-h480dp-port-mdpi")
    fun chinaServiceFailureDoesNotImplyAccountRejection() {
        show(failedSignIn("0086", null, httpStatus = 503), fontScale = 1.6f)
        ui.onNodeWithText("WeBack trả về lỗi. Ứng dụng chưa xác minh được tài khoản.")
            .performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("WeBack đã từ chối", substring = true).assertDoesNotExist()
        ui.onAllNodes(hasClickAction()).assertCountEquals(1)
        ui.onNodeWithText("Đóng phiên").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, disconnections)
    }

    @Test fun rejectionCodeIsSpecificToTheServiceResponse() {
        show(failedSignIn("0086", null, httpStatus = 200))
        ui.onNodeWithText("WeBack response code: 0").performScrollTo().assertIsDisplayed()
        ui.onAllNodes(hasClickAction()).assertCountEquals(1)
        for (other in listOf(
            failedSignIn("0086", null, httpStatus = 503),
            failedSignIn("+86", UnknownHostException()),
            failedSignIn("+86", null),
            failedSignIn("+86", null, 200, """{"code":0,"captcha":true}"""),
            failedSignIn("+86", null, 200, """{"code":"-37"}""")
        )) {
            state = other
            ui.onNodeWithText("WeBack response code", substring = true).assertDoesNotExist()
        }
    }

    private fun failedSignIn(
        code: String, error: IOException?, httpStatus: Int? = null, reply: String = """{"code":0}"""
    ): ControlState = runBlocking {
        val clock = AuthMonotonicClock { 10_000L }
        val calls = mutableListOf<String>()
        val cloud = OkHttpControlCloud(null, clock, clientFor = { policy ->
            PilotClientFactory.buildPilotOkHttpClient(policy).newBuilder().addInterceptor { chain ->
                val request = chain.request()
                calls += "${request.method} ${request.url}"
                if (error != null) throw error
                val body = if (httpStatus == null) byteArrayOf(0xc3.toByte(), 0x28).toResponseBody()
                    else reply.toResponseBody()
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(httpStatus ?: 200)
                    .message("fixture").body(body).build()
            }.build()
        }, socketFactory = { throw AssertionError("Unexpected socket after sign-in failure") })
        ControlSession(null, cloud, clock) { 1_800_000_000_000L }.use { session ->
            session.login(AuthCredentials(code, "owner@example.invalid", "fixture".toCharArray()))
            session.select()
            assertEquals(listOf("POST https://user.grit-cloud.cn/prod/oauth"), calls)
            session.state.value.also {
                assertTrue(it.available.isEmpty())
                assertEquals(ControlOutcome.NONE, it.outcome)
            }
        }
    }

    @Test fun differentAccountStopsBeforeSignInAndOnlyOffersClose() {
        val robot = ControlSessionTest.Fixture()
        runBlocking {
            robot.session.login(AuthCredentials("+84", "different@example.invalid", "fixture".toCharArray()))
        }
        assertTrue(robot.closed && robot.requests.isEmpty() && robot.socket.sent.isEmpty())
        show(robot.state)
        ui.onNodeWithText("Sign-in request not sent").assertIsDisplayed()
        ui.onNodeWithText("Enter the account and calling code exactly as shown in the device profile.").performScrollTo().assertIsDisplayed()
        for (hidden in listOf("password", "@example.invalid", "+84", "fixture")) {
            ui.onNodeWithText(hidden, substring = true).assertDoesNotExist()
        }
        ui.onAllNodes(hasClickAction()).assertCountEquals(1)
        ui.onNodeWithText("Close session").performScrollTo().performClick()
        assertEquals(1, disconnections)
    }

    @Test fun firmwareMismatchClearsConsentAndRequiresANewReviewAfterRecovery() {
        val robot = ControlSessionTest.Fixture()
        runBlocking { robot.ready() }
        val oldReview = robot.review(R8sAction.START)
        show(robot.state)
        ui.onNodeWithText("Review: Start cleaning").assertExists()
        ui.onNodeWithText("Firmware: 1.2.3").assertExists()
        ui.onNodeWithText("Battery: 88%").assertExists()
        val report = """{"notify_info":"thing_status_update","thing_name":"rapido-r8s-unit001",
            "thing_status":{"connected":true,"vendor_firmware_version":"1.2.4",
            "battery_level":88,"error_info":"NoError","working_status":"Standby"}}"""
        robot.socket.receive(report)
        state = robot.state
        for (hidden in listOf("Firmware:", "Battery:", "Standby", "1.2.4", "Review:", "Send command")) {
            ui.onNodeWithText(hidden, substring = true).assertDoesNotExist()
        }
        for (action in listOf("Start cleaning", "Request standby", "Return to dock")) {
            ui.onNodeWithText(action).assertIsNotEnabled()
        }
        robot.session.confirm(oldReview)
        assertTrue(robot.socket.sent.isEmpty())
        val mismatch = "The R8S firmware does not match the device profile. Check the profile before using the controls."
        ui.onNodeWithText(mismatch).performScrollTo().assertIsDisplayed()
        robot.socket.receive(report.replace("1.2.4", "1.2.3"))
        state = robot.state
        ui.onNodeWithText(mismatch).assertDoesNotExist()
        ui.onNodeWithText("Firmware: 1.2.3").assertExists()
        ui.onNodeWithText("Start cleaning").assertIsEnabled()
        ui.onNodeWithText("Send command").assertDoesNotExist()
        robot.session.confirm(oldReview)
        assertTrue(robot.socket.sent.isEmpty())
        robot.session.close()
    }

    @Test fun selectedFaultAndExpiredStatusHaveDifferentMessages() {
        val robot = ControlSessionTest.Fixture()
        runBlocking { robot.ready() }
        val oldReview = robot.review(R8sAction.START)
        val fault = """{"notify_info":"thing_status_update","thing_name":"rapido-r8s-unit001",
            "thing_status":{"connected":true,"vendor_firmware_version":"1.2.3",
            "battery_level":88,"error_info":"UnknownFault","working_status":"Standby"}}"""
        robot.elapsed += 1_000L
        robot.socket.receive(fault)
        show(robot.state)
        val message = "The robot reported an unknown fault. Check the robot in person."
        ui.onNodeWithText(message).assertIsDisplayed()
        ui.onNodeWithText("UnknownFault", substring = true).assertDoesNotExist()
        ui.onNodeWithText("Battery: 88%").assertDoesNotExist()
        ui.onNodeWithText("Start cleaning").assertIsNotEnabled()
        robot.elapsed += 4_999L
        robot.session.tick()
        state = robot.state
        ui.onNodeWithText(message).assertIsDisplayed()
        robot.elapsed += 1L
        robot.session.tick()
        state = robot.state
        ui.onNodeWithText("Robot status is out of date. Wait for a new report.").assertIsDisplayed()
        ui.onNodeWithText(message).assertDoesNotExist()
        robot.socket.receive(fault.replace("1.2.3", "1.2.4"))
        state = robot.state
        ui.onNodeWithText(message).assertDoesNotExist()
        ui.onNodeWithText("Start cleaning").assertIsNotEnabled()
        robot.socket.receive(fault.replace("UnknownFault", "NoError"))
        state = robot.state
        ui.onNodeWithText("Battery: 88%").assertIsDisplayed()
        ui.onNodeWithText("Start cleaning").assertIsEnabled()
        robot.session.confirm(oldReview)
        assertTrue(robot.socket.sent.isEmpty())
        robot.session.close()
    }

    @Test
    @Config(qualifiers = "vi-rVN-w320dp-h480dp-port-mdpi")
    fun staleRobotStatusIsVisibleAtTheFreshnessBoundary() {
        val robot = ControlSessionTest.Fixture()
        runBlocking { robot.ready() }
        robot.elapsed += 5_000L
        robot.session.tick()
        show(robot.state, fontScale = 1.6f)
        ui.onNodeWithText("Trạng thái rô-bốt đã cũ. Hãy chờ dữ liệu mới.")
            .performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Đóng phiên").performScrollTo().assertIsDisplayed()
        robot.attemptControl()
        robot.session.close()
    }

    @Test fun onlyTheVerifiedNicknameCanBeSelectedAndControlsWaitForFreshState() {
        show(ready.copy(phase = ControlPhase.SELECT))
        ui.onNodeWithText("Living room").assertExists()
        ui.onNodeWithText("Battery: 64%").assertDoesNotExist()
        ui.onNodeWithText("Start cleaning").assertDoesNotExist()
        assertEquals(0, selections)
        ui.onNodeWithText("Select R8S").performScrollTo().performClick()
        assertEquals(1, selections)
        for (phase in listOf(ControlPhase.CONNECTING, ControlPhase.WAITING, ControlPhase.BLOCKED)) {
            state = ControlState(phase, profileAvailable = true, deviceLabel = "Living room")
            ui.onNodeWithText("Start cleaning").assertIsNotEnabled()
            ui.onNodeWithText("Request standby").assertIsNotEnabled()
            ui.onNodeWithText("Return to dock").assertIsNotEnabled()
            ui.onNodeWithText("Close session").assertIsEnabled()
        }
        state = ready
        ui.onNodeWithText("Start cleaning").assertIsEnabled()
        ui.onNodeWithText("Request standby").assertIsNotEnabled()
        ui.onNodeWithText("Return to dock").assertIsEnabled()
        ui.onNodeWithText("Battery: 64%").assertExists()
        ui.onNodeWithText("Firmware: 1.2.3").assertExists()
        ui.onNodeWithText("Standby").assertExists()
        state = ready.copy(phase = ControlPhase.BLOCKED)
        ui.onNodeWithText("Battery: 64%").assertDoesNotExist()
        ui.onNodeWithText("Firmware: 1.2.3").assertDoesNotExist()
        ui.onNodeWithText("Standby").assertDoesNotExist()
        ui.onNodeWithText("Start cleaning").assertIsNotEnabled()
        state = ready.copy(profileAvailable = false)
        ui.onNodeWithText("Start cleaning").assertDoesNotExist()
        ui.onNodeWithText("Living room").assertDoesNotExist()
        assertTrue(reviews.isEmpty())
        assertTrue(confirmations.isEmpty())
    }

    @Test fun eachReviewRequiresFreshConsentAndCanOnlyBeSentOnce() {
        show(ready)
        ui.onNodeWithText("Start cleaning").performScrollTo().performClick()
        assertEquals(listOf(R8sAction.START), reviews)
        assertTrue(confirmations.isEmpty())
        state = ready.copy(review = CommandReview(R8sAction.START))
        ui.onNodeWithText("Review: Start cleaning").assertExists()
        val send = ui.onNodeWithText("Send command")
        val acknowledgement = ui.onNodeWithText(
            "The area is safe and I know how to stop the robot in person."
        )
        send.assertIsNotEnabled()
        acknowledgement.performScrollTo().assertIsOff().performClick()
        acknowledgement.assertIsOn()
        send.assertIsEnabled()
        val oldClick = checkNotNull(send.fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        val replacement = CommandReview(R8sAction.START)
        state = ready.copy(review = replacement)
        acknowledgement.assertIsOff()
        send.assertIsNotEnabled()
        ui.runOnIdle { oldClick() }
        assertTrue(confirmations.isEmpty())
        acknowledgement.performScrollTo().performClick()
        val click = checkNotNull(send.performScrollTo().fetchSemanticsNode().config[SemanticsActions.OnClick].action)
        ui.runOnIdle {
            click()
            click()
        }
        send.assertIsNotEnabled()
        assertSame(replacement, confirmations.single())
    }

    @Test fun cancellingStandbyOrLosingPermissionDoesNotDispatch() {
        val cleaning = ready.copy(mode = R8sMode.CLEANING, available = setOf(R8sAction.STANDBY))
        show(cleaning)
        ui.onNodeWithText("Request standby").performScrollTo().performClick()
        assertEquals(listOf(R8sAction.STANDBY), reviews)
        state = cleaning.copy(review = CommandReview(R8sAction.STANDBY))
        val cancel = checkNotNull(
            ui.onNodeWithText("Cancel").fetchSemanticsNode().config[SemanticsActions.OnClick].action
        )
        ui.onNodeWithText("Cancel").performScrollTo().performClick()
        assertEquals(1, cancellations)
        state = cleaning.copy(review = CommandReview(R8sAction.STANDBY))
        ui.onNodeWithText("The area is safe", substring = true).performScrollTo().performClick()
        ui.runOnIdle { cancel() }
        assertEquals(1, cancellations)
        ui.onNodeWithText("Send command").assertIsEnabled()
        state = state.copy(phase = ControlPhase.BLOCKED, available = emptySet())
        ui.onNodeWithText("Send command").assertDoesNotExist()
        ui.onNodeWithText("Request standby").assertIsNotEnabled()
        assertTrue(confirmations.isEmpty())
    }

    @Test fun queueReceiptsNeverTurnIntoTelemetryOrAClaimThatTheRobotStopped() {
        show(ready)
        ui.onNodeWithText("Return to dock").performScrollTo().performClick()
        assertEquals(listOf(R8sAction.DOCK), reviews)
        val request = ready.copy(lastAction = R8sAction.DOCK, available = emptySet())
        state = request.copy(outcome = ControlOutcome.PENDING)
        ui.onNodeWithText("Sending request…").assertExists()
        state = request.copy(outcome = ControlOutcome.QUEUED)
        ui.onNodeWithText("Request queued. The robot has not confirmed it.").assertExists()
        ui.onNodeWithText("Standby").assertExists()
        ui.onNodeWithText("Charging").assertDoesNotExist()
        state = state.copy(mode = R8sMode.RETURNING)
        ui.onNodeWithText("Returning to dock").assertExists()
        ui.onNodeWithText("Charging").assertDoesNotExist()
        state = state.copy(mode = R8sMode.CHARGING)
        ui.onNodeWithText("Returning to dock").assertDoesNotExist()
        ui.onNodeWithText("Charging").assertExists()
        state = request.copy(outcome = ControlOutcome.REJECTED)
        ui.onNodeWithText("Request rejected.").assertExists()
        state = ControlState(
            phase = ControlPhase.DISCONNECTED,
            lastAction = R8sAction.STANDBY,
            outcome = ControlOutcome.UNKNOWN
        )
        ui.onNodeWithText("Last request: Request standby").assertExists()
        ui.onNodeWithText("Outcome unknown. Check the robot in person.").assertExists()
        ui.onNodeWithText("Closing the session does not stop the robot.").assertExists()
        ui.onNodeWithText("Charging").assertDoesNotExist()
        ui.onNodeWithText("Close session").performScrollTo().performClick()
        assertEquals(1, disconnections)
        assertTrue(confirmations.isEmpty())
    }

    @Test
    @Config(qualifiers = "vi-rVN-w320dp-h480dp-port-mdpi")
    fun vietnameseReviewIsReachableWithLargeTextOnASmallScreen() {
        show(ready, fontScale = 1.6f)
        ui.onNodeWithText("Về đế sạc").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf(R8sAction.DOCK), reviews)
        val review = CommandReview(R8sAction.DOCK)
        state = ready.copy(review = review)
        ui.onNodeWithText("Xem lại: Về đế sạc").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Gửi lệnh").assertIsNotEnabled()
        ui.onNodeWithText("Khu vực an toàn và tôi biết cách dừng rô-bốt tại chỗ.")
            .performScrollTo().assertIsDisplayed().assertIsOff().performClick()
        ui.onNodeWithText("Gửi lệnh").performScrollTo().assertIsDisplayed().performClick()
        assertSame(review, confirmations.single())
        ui.onNodeWithText("Đóng phiên").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, disconnections)
    }
}
