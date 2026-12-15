package com.weback.robot.control

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.BuildConfig
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.PilotClientFactory
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "vi-rVN")
class ControlActivityTest {
    @get:Rule val ui = createAndroidComposeRule<ControlActivity>()
    @get:Rule val temporary = TemporaryFolder.builder().assureDeletion().build()

    @Test fun closeDismissesAnAlreadyDisconnectedReceiptInOneTap() {
        val robot = queuedSession()
        robot.socket.fail()
        ui.onNodeWithText("Đã ngắt kết nối").assertExists()
        dismissReceipt(robot)
    }

    @Test fun closeDismissesAnAlreadyExpiredReceiptInOneTap() {
        val robot = queuedSession()
        robot.elapsed += 30_001L
        robot.session.tick()
        ui.onNodeWithText("Phiên đã hết hạn").assertExists()
        dismissReceipt(robot)
    }

    @Test fun closingAQueuedRequestKeepsTheUnknownReceiptUntilAcknowledged() {
        val robot = queuedSession()
        ui.onNodeWithText("Đóng phiên").performScrollTo().performClick()
        ui.onNodeWithText("Chưa rõ kết quả. Hãy kiểm tra rô-bốt tại chỗ.").assertExists()
        ui.activityRule.scenario.recreate()
        dismissReceipt(robot)
    }

    private fun queuedSession(): ControlSessionTest.Fixture {
        val robot = ControlSessionTest.Fixture()
        runBlocking { robot.ready() }
        robot.session.confirm(robot.review(R8sAction.START))
        installSession(robot.session)
        ui.onNodeWithText("Yêu cầu đã vào hàng đợi. Rô-bốt chưa xác nhận.").assertExists()
        return robot
    }

    private fun installSession(session: ControlSession) {
        // Install the in-memory session only in Robolectric. No runtime test entry point.
        ui.activityRule.scenario.onActivity { activity ->
            val type = ControlActivity::class.java
            val existing = type.getDeclaredMethod("getSession").apply { isAccessible = true }
            (existing.invoke(activity) as ControlSession?)?.close()
            type.getDeclaredMethod("setSession", ControlSession::class.java)
                .apply { isAccessible = true }.invoke(activity, session)
        }
    }

    @Test fun chinaSignInCheckShowsOnlyOriginsAndEndsBeforeInventory() {
        val service = OwnerService(null)
        signIn(service, "Chưa xác minh được máy chủ")
        ui.onNodeWithText("WeBack đã chấp nhận đăng nhập.", substring = true).assertExists()
        ui.onNodeWithText("https://api.example.invalid:443\nwss://ws.example.invalid:443").assertExists()
        for (hidden in listOf("/prod", "fixture-token", "owner@example.invalid")) {
            ui.onNodeWithText(hidden, substring = true).assertDoesNotExist()
        }
        closeWithoutSelection(service)
    }

    @Test fun declinedSignInShowsOnlyTheCodeUntilClosed() {
        val service = OwnerService(null, loginReply = """{"code":-37,"msg":"private-message","data":{"jwt_token":"fixture-token"}}""")
        signIn(service, "WeBack đã từ chối yêu cầu đăng nhập. Ứng dụng chưa xác minh được tài khoản.")
        ui.onNodeWithText("Mã phản hồi WeBack: -37").performScrollTo().assertIsDisplayed()
        for (hidden in listOf("private-message", "fixture", "owner@example.invalid", "+86")) {
            ui.onNodeWithText(hidden, substring = true).assertDoesNotExist()
        }
        closeWithoutSelection(service)
        ui.onNodeWithText("Mã phản hồi WeBack", substring = true).assertDoesNotExist()
    }

    @Test fun declinedSignInSurvivesAppSwitchUntilDismissed() {
        val service = OwnerService(null, loginReply = """{"code":-37,"msg":"private-message","data":{"jwt_token":"fixture-token"}}""")
        val refused = "WeBack đã từ chối yêu cầu đăng nhập. Ứng dụng chưa xác minh được tài khoản."
        val code = "Mã phản hồi WeBack: -37"
        val scenario = ui.activityRule.scenario
        signIn(service, refused)
        ui.onNodeWithText(code).performScrollTo().assertIsDisplayed()

        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        ui.onNodeWithText(code).performScrollTo().assertIsDisplayed()
        ui.onNodeWithText(refused).assertExists()
        for (tag in listOf("control_region", "control_account", "control_password")) {
            ui.onNodeWithTag(tag).assertDoesNotExist()
        }
        for (hidden in listOf("private-message", "fixture", "owner@example.invalid", "+86", "Gửi lệnh")) {
            ui.onNodeWithText(hidden, substring = true).assertDoesNotExist()
        }
        closeWithoutSelection(service)
        ui.onNodeWithText(code).assertDoesNotExist()

        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.moveToState(Lifecycle.State.RESUMED)
        ui.onNodeWithText(code).assertDoesNotExist()
        ui.onNodeWithText(refused).assertDoesNotExist()
        assertEquals(listOf("POST https://user.grit-cloud.cn/prod/oauth"), service.posts)
        assertTrue(service.upgrades.isEmpty() && service.socket.sent.isEmpty())
    }

    @Test fun alternateCallingCodeSpellingDoesNotSendSignIn() {
        val service = OwnerService("""{"code":1,"data":{"thing_list":[]}}""")
        installSession(service.session)
        fillOwnerForm("Đăng nhập", code = "0086")
        ui.onNodeWithText("Đăng nhập").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithTag("control_password").assertDoesNotExist()
        assertTrue(service.posts.isEmpty() && service.upgrades.isEmpty() && service.socket.sent.isEmpty())
        ui.onNodeWithText("Chưa gửi yêu cầu đăng nhập").assertExists()
        ui.onNodeWithText("Nhập đúng tài khoản và mã gọi quốc tế như trong hồ sơ thiết bị.").assertExists()
        for (hidden in listOf("mật khẩu", "owner@example.invalid", "0086", "+86", "Gửi lệnh", "Chọn R8S")) {
            ui.onNodeWithText(hidden, substring = true).assertDoesNotExist()
        }
        closeSession()
        assertTrue(service.posts.isEmpty() && service.upgrades.isEmpty() && service.socket.sent.isEmpty())
    }

    @Test fun emptyOwnerInventoryShowsLinkingInstructions() {
        val service = OwnerService("""{"code":1,"data":{"thing_list":[]}}""")
        signIn(service, "WeBack không trả về thiết bị nào cho tài khoản này")
        ui.onNodeWithText("Kiểm tra tài khoản và vùng trong WeBack trước khi liên kết R8S.").assertExists()
        ui.onNodeWithText("Chưa liên kết thiết bị nào").assertDoesNotExist()
        closeWithoutSelection(service)
    }

    @Test fun failedInventoryIsNotAnEmptyAccount() {
        val service = OwnerService("""{"code":0}""")
        signIn(service, "Không tải được danh sách thiết bị")
        ui.onNodeWithText("WeBack không trả về thiết bị nào cho tài khoản này").assertDoesNotExist()
        ui.onNodeWithText("Chưa liên kết thiết bị nào").assertDoesNotExist()
        closeWithoutSelection(service)
    }

    @Test fun nonOwnerCannotSelectTheMatchingRobot() {
        val service = OwnerService("""{"code":1,"data":{"thing_list":[
            {"thing_name":"rapido-r8s-unit001","sub_type":"rapido-r8s-","thing_nickname":"Bếp","is_admin":false}
        ]}}""")
        signIn(service, "Không tìm thấy R8S đã xác minh")
        ui.onNodeWithText("Bếp").assertDoesNotExist()
        closeWithoutSelection(service)
    }

    @Test fun onlyExplicitSelectionOpensTheVerifiedRobotAndWaitsForAReport() {
        val service = OwnerService("""{"code":1,"data":{"thing_list":[
            {"thing_name":"rapido-r8s-unit002","sub_type":"rapido-r8s-","thing_nickname":"Phòng khách","is_admin":true},
            {"thing_name":"rapido-r8s-unit001","sub_type":"rapido-r8s-","thing_nickname":"Bếp","is_admin":true}
        ]}}""")
        signIn(service, "R8S đã xác minh")
        ui.onNodeWithText("Bếp").assertExists()
        ui.onNodeWithText("Phòng khách").assertDoesNotExist()
        ui.onNodeWithText("Chọn R8S").performScrollTo().assertIsEnabled().performClick()
        ui.onNodeWithText("Đang kết nối với R8S…").assertExists()
        assertEquals(listOf("https://ws.example.invalid/prod"), service.upgrades)
        service.socket.open()
        awaitText("Đang chờ rô-bốt cập nhật trạng thái…")
        for (action in listOf("Bắt đầu dọn dẹp", "Chuyển sang chế độ chờ", "Về đế sạc")) {
            ui.onNodeWithText(action).assertIsNotEnabled()
        }
        closeSession()
        assertTrue(service.socket.closed)
        assertTrue(service.socket.sent.isEmpty())
        assertEquals(1, service.upgrades.size)
        assertEquals(2, service.posts.size)
    }

    private fun signIn(service: OwnerService, expected: String) {
        installSession(service.session)
        val button = if (service.checkOnly) "Kiểm tra đăng nhập" else "Đăng nhập"
        fillOwnerForm(button)
        assertTrue(service.posts.isEmpty())
        ui.onNodeWithText(button).performScrollTo().assertIsEnabled().performClick()
        awaitText(expected)
        ui.onNodeWithTag("control_password").assertDoesNotExist()
        ui.onNodeWithText("Gửi lệnh").assertDoesNotExist()
        assertTrue(service.upgrades.isEmpty())
        val expectedPosts = mutableListOf("POST https://user.grit-cloud.cn/prod/oauth")
        if (!service.checkOnly) expectedPosts += "POST https://api.example.invalid/prod"
        assertEquals(expectedPosts, service.posts)
    }

    private fun fillOwnerForm(button: String, code: String = "+86") {
        ui.onNodeWithText(button).assertIsNotEnabled()
        ui.onNodeWithTag("control_region").performScrollTo().performTextInput(code)
        ui.onNodeWithTag("control_account").performScrollTo().performTextInput("owner@example.invalid")
        ui.onNodeWithTag("control_password").performScrollTo().performTextInput("fixture")
    }

    private fun closeWithoutSelection(service: OwnerService) {
        ui.onNodeWithText("Chọn R8S").assertDoesNotExist()
        ui.onNodeWithText("Bắt đầu dọn dẹp").assertDoesNotExist()
        closeSession()
        assertTrue(service.upgrades.isEmpty())
        assertTrue(service.socket.sent.isEmpty())
        assertEquals(if (service.checkOnly) 1 else 2, service.posts.size)
    }

    private fun closeSession() {
        ui.onNodeWithText("Đóng phiên").performScrollTo().performClick()
        if (BuildConfig.CONTROL_PROFILE_SHA256.isEmpty()) {
            ui.onNodeWithText("Kiểm tra đăng nhập").assertIsNotEnabled()
            for (tag in listOf("control_region", "control_account", "control_password")) {
                val input = ui.onNodeWithTag(tag).fetchSemanticsNode()
                assertTrue(input.config[SemanticsProperties.EditableText].text.isEmpty())
            }
        } else {
            ui.onNodeWithText("Chọn hồ sơ thiết bị").assertExists()
            ui.onNodeWithTag("control_password").assertDoesNotExist()
        }
    }

    private class OwnerService(inventory: String?, loginReply: String? = null) : WebSocket.Factory {
        val checkOnly = inventory == null
        val posts = CopyOnWriteArrayList<String>()
        val upgrades = mutableListOf<String>()
        val socket = ControlSessionTest.FakeSocket()
        private val profile = if (checkOnly) null else {
            val bytes = requireNotNull(javaClass.getResourceAsStream("/control/synthetic-profile.json"))
                .use { it.readBytes() }
            val pin = "c16d55e8333fb0480e9de39a54bb3a65036e19b38c6244b348aea5de0cd1b7f7"
            requireNotNull(ControlProfile.parse(bytes, pin))
        }
        private val clock = AuthMonotonicClock { 10_000L }
        private val utc = { 1_800_000_000_000L }
        private val cloud = OkHttpControlCloud(profile, clock, clientFor = { policy ->
            PilotClientFactory.buildPilotOkHttpClient(policy).newBuilder().addInterceptor { chain ->
                val request = chain.request()
                posts += "${request.method} ${request.url}"
                val body = when (request.url.toString()) {
                    "https://user.grit-cloud.cn/prod/oauth" -> loginReply ?: """{"code":1,"data":{
                        "api_url":"https://api.example.invalid/prod","wss_url":"wss://ws.example.invalid/prod",
                        "region_name":"fixture-region","jwt_token":"fixture-token","expired_time":120}}"""
                    "https://api.example.invalid/prod" -> requireNotNull(inventory)
                    else -> error("Unexpected destination")
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                    .message("Fixture").body(body.toResponseBody()).build()
            }.build()
        }, socketFactory = { this }, utcMs = utc)
        val session = ControlSession(profile, cloud, clock, utc)

        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
            upgrades += request.url.toString()
            socket.listener = listener
            return socket
        }
    }

    private fun dismissReceipt(robot: ControlSessionTest.Fixture) {
        val unknown = ui.onNodeWithText("Chưa rõ kết quả. Hãy kiểm tra rô-bốt tại chỗ.")
        unknown.assertExists()
        ui.onNodeWithText("Đóng phiên không làm rô-bốt dừng lại.").assertExists()
        ui.onNodeWithText("Đóng phiên").performScrollTo().performClick()
        unknown.assertDoesNotExist()
        if (BuildConfig.CONTROL_PROFILE_SHA256.isEmpty()) {
            ui.onNodeWithText("Kiểm tra đăng nhập").assertIsNotEnabled()
        } else {
            ui.onNodeWithText("Chọn hồ sơ thiết bị").assertExists()
        }
        assertTrue(robot.closed && robot.socket.closed)
        robot.assertOnlyCommand("AutoClean")
    }

    @Test fun profileAccessFollowsTheBuildPinAndEndsOnPause() {
        val picker = ui.onNodeWithText("Chọn hồ sơ thiết bị")
        val signIn = ui.onNodeWithText("Đăng nhập")
        val invalid = "Hồ sơ không hợp lệ, đã hết hạn hoặc không khớp với bản ứng dụng này."
        val pin = BuildConfig.CONTROL_PROFILE_SHA256
        if (pin.isEmpty()) {
            picker.assertDoesNotExist()
            signIn.assertDoesNotExist()
            ui.onNodeWithText("Kiểm tra đăng nhập").assertIsNotEnabled()
        } else {
            val bytes = requireNotNull(javaClass.getResourceAsStream("/control/synthetic-profile.json"))
                .use { it.readBytes() }
            val digest = profileDigest(bytes)
            val altered = bytes + ' '.code.toByte()
            pick(if (pin == profileDigest(altered)) bytes else altered)
            awaitText(invalid)
            ui.onNodeWithTag("control_password").assertDoesNotExist()
            if (pin == digest) {
                pick(bytes)
                awaitText("Đăng nhập")
                signIn.assertIsNotEnabled()
                ui.onNodeWithTag("control_password").assertExists()
                ui.onNodeWithText(invalid).assertDoesNotExist()
                picker.assertDoesNotExist()
                ui.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
                ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            }
            picker.assertExists()
            ui.onNodeWithTag("control_password").assertDoesNotExist()
            signIn.assertDoesNotExist()
        }
        ui.onNodeWithText("Chọn R8S").assertDoesNotExist()
        ui.onNodeWithText("Gửi lệnh").assertDoesNotExist()
    }

    @Test fun launchThroughLoginUsesOnlyTheImportedGrant() {
        val pin = BuildConfig.CONTROL_PROFILE_SHA256
        if (pin.isNotEmpty()) {
            val bytes = requireNotNull(javaClass.getResourceAsStream("/control/synthetic-profile.json"))
                .use { it.readBytes() }
            pick(bytes)
            if (pin != profileDigest(bytes)) {
                awaitText("Hồ sơ không hợp lệ, đã hết hạn hoặc không khớp với bản ứng dụng này.")
                ui.onNodeWithText("Chọn hồ sơ thiết bị").assertExists()
                ui.onNodeWithTag("control_password").assertDoesNotExist()
                ui.onNodeWithText("Đăng nhập").assertDoesNotExist()
                ui.onNodeWithText("Chọn R8S").assertDoesNotExist()
                ui.onNodeWithText("Gửi lệnh").assertDoesNotExist()
                return
            }
            awaitText("Đăng nhập")
        }
        runOwnerFlow("Standby", if (pin.isNotEmpty()) "Bắt đầu dọn dẹp" else null, "AutoClean")
    }

    @Test fun cancelAfterCheckingTheBoxSendsNothing() {
        runOwnerFlow("Standby", "Bắt đầu dọn dẹp", null, R8sAction.START)
    }

    @Test fun standbyButtonSendsOnceWhileCleaning() {
        runOwnerFlow("AutoClean", "Chuyển sang chế độ chờ", "Standby", R8sAction.STANDBY)
    }

    @Test fun dockButtonSendsOnceFromStandby() {
        runOwnerFlow("Standby", "Về đế sạc", "BackCharging", R8sAction.DOCK)
    }

    private fun runOwnerFlow(mode: String, button: String?, command: String?, fixture: R8sAction? = null) {
        MockWebServer().use { server ->
            val client = temporary.startSecureServer(
                server, "https://user.grit-cloud.cn/prod/oauth",
                "https://api.example.invalid/prod", "https://ws.example.invalid/prod"
            )
            try {
                val capture = FrameCapture(mode)
                server.enqueue(MockResponse().setBody("""{"code":1,"data":{
                    "api_url":"https://api.example.invalid/prod","wss_url":"wss://ws.example.invalid/prod",
                    "region_name":"fixture-region","jwt_token":"fixture-token","expired_time":120}}"""))
                server.enqueue(MockResponse().setBody("""{"code":1,"data":{"thing_list":[
                    {"thing_name":"rapido-r8s-unit001","sub_type":"rapido-r8s-","thing_nickname":"Bếp","is_admin":true}
                ]}}"""))
                server.enqueue(MockResponse().withWebSocketUpgrade(capture))

                if (fixture != null) installFixture(fixture, client)
                val session = activitySession()
                if (fixture == null) routeToLoopback(session, client)
                val login = if (button == null) "Kiểm tra đăng nhập" else "Đăng nhập"
                fillOwnerForm(login)
                assertEquals(0, server.requestCount)
                ui.onNodeWithText(login).performScrollTo().assertIsEnabled().performClick()
                awaitText(if (button == null) "Chưa xác minh được máy chủ" else "R8S đã xác minh")
                checkRequest(server, "POST", "/prod/oauth")
                if (button == null) {
                    ui.onNodeWithText("https://api.example.invalid:443\nwss://ws.example.invalid:443").assertExists()
                    ui.onNodeWithText("Chọn R8S").assertDoesNotExist()
                    closeSession()
                    assertEquals(1, server.requestCount)
                    return
                }
                checkRequest(server, "POST", "/prod")
                assertEquals(2, server.requestCount)
                ui.onNodeWithText("Bếp").assertExists()
                ui.onNodeWithText("Chọn R8S").performScrollTo().performClick()
                awaitText("Trạng thái R8S")
                checkRequest(server, "GET", "/prod")
                ui.onNodeWithText("Pin: 85%").assertExists()
                ui.onNodeWithText("Phiên bản phần mềm: 1.2.3").assertExists()
                for (label in listOf("Bắt đầu dọn dẹp", "Chuyển sang chế độ chờ", "Về đế sạc") - button) {
                    ui.onNodeWithText(label).assertIsNotEnabled()
                }
                ui.onNodeWithText(button).performScrollTo().assertIsEnabled().performClick()
                ui.onNodeWithText("Xem lại: $button").assertExists()
                val send = ui.onNodeWithText("Gửi lệnh")
                send.assertIsNotEnabled()
                ui.onNodeWithText("Khu vực an toàn và tôi biết cách dừng rô-bốt tại chỗ.")
                    .performScrollTo().assertIsOff().performClick()
                send.assertIsEnabled()
                if (command == null) {
                    ui.onNodeWithText("Hủy").performScrollTo().performClick()
                    ui.onNodeWithText(button).assertIsEnabled()
                } else {
                    send.performScrollTo().performClick()
                    ui.onNodeWithText("Yêu cầu đã vào hàng đợi. Rô-bốt chưa xác nhận.").assertExists()
                    ui.onNodeWithText(button).assertIsNotEnabled()
                }
                // The client close is ordered after all earlier writes. Drain before counting frames.
                val socket = ControlSession::class.java.getDeclaredField("socket").apply { isAccessible = true }
                assertTrue((socket.get(session) as WebSocket).close(1000, null))
                val frames = runBlocking { withTimeout(5_000L) { capture.received.await() } }
                val expected = command?.let {
                    """{"opt":"send_to_device","sub_type":"rapido-r8s-","thing_name":"rapido-r8s-unit001",""" +
                        """"topic_name":"${'$'}aws/things/rapido-r8s-unit001/shadow/update",""" +
                        """"topic_payload":{"state":{"working_status":"$it"}}}"""
                }
                assertEquals(listOfNotNull(expected), frames)
                awaitText("Đã ngắt kết nối")
                val unknown = ui.onNodeWithText("Chưa rõ kết quả. Hãy kiểm tra rô-bốt tại chỗ.")
                if (command == null) unknown.assertDoesNotExist() else unknown.assertExists()
                closeSession()
                assertEquals(3, server.requestCount)
            } finally {
                client.dispatcher.cancelAll()
                client.dispatcher.executorService.shutdown()
                client.connectionPool.evictAll()
            }
        }
    }

    private fun activitySession() = ui.runOnIdle {
        val getter = ControlActivity::class.java.getDeclaredMethod("getSession").apply { isAccessible = true }
        getter.invoke(ui.activity) as ControlSession
    }

    // Preserve the Activity's session, parsed grant and clocks. Only the test transport changes.
    private fun routeToLoopback(session: ControlSession, client: OkHttpClient) {
        val field = ControlSession::class.java.getDeclaredField("cloud").apply { isAccessible = true }
        val cloud = field.get(session) as OkHttpControlCloud
        val factory: (AuthorizedPilotEndpointTrustPolicy) -> OkHttpClient = { client }
        OkHttpControlCloud::class.java.getDeclaredField("clientFor").apply { isAccessible = true }.set(cloud, factory)
    }

    private fun installFixture(action: R8sAction, client: OkHttpClient) {
        val profile = ControlProfile(
            "owner@example.invalid", "+86", "https://api.example.invalid/prod", "wss://ws.example.invalid/prod",
            "rapido-r8s-unit001", "rapido-r8s-", "1.2.3", 27, setOf(action),
            validUntilUtcMs = 1_900_000_000_000L, sessionLimitMs = 30_000L,
            reportMaxAgeMs = 5_000L, outcomeTimeoutMs = 2_000L
        )
        val clock = AuthMonotonicClock { 10_000L }
        val utc = { 1_800_000_000_000L }
        val cloud = OkHttpControlCloud(profile, clock, clientFor = { client }, utcMs = utc)
        installSession(ControlSession(profile, cloud, clock, utc))
    }

    private fun checkRequest(server: MockWebServer, method: String, path: String) {
        val request = requireNotNull(server.takeRequest(1, SECONDS))
        assertNotNull(request.handshake)
        assertEquals(method, request.method)
        assertEquals(path, request.path)
    }

    private fun profileDigest(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun pick(bytes: ByteArray) {
        ui.onNodeWithText("Chọn hồ sơ thiết bị").performScrollTo().performClick()
        ui.activityRule.scenario.onActivity { activity ->
            val launched = checkNotNull(shadowOf(activity).nextStartedActivityForResult).intent
            assertEquals(Intent.ACTION_OPEN_DOCUMENT, launched.action)
            assertEquals(listOf("application/json"), launched.getStringArrayExtra(Intent.EXTRA_MIME_TYPES)?.toList())
            val uri = Uri.parse("content://fixture.invalid/approved.json")
            shadowOf(activity.contentResolver).registerInputStream(uri, bytes.inputStream())
            shadowOf(activity).receiveResult(launched, Activity.RESULT_OK, Intent().setData(uri))
        }
    }

    private fun awaitText(text: String) {
        ui.waitUntil(5_000L) { ui.onAllNodesWithText(text).fetchSemanticsNodes().size == 1 }
    }

    @Test fun launchAndRecreationNeverRestoreCredentialsOrOfferUnverifiedCommands() {
        ui.runOnIdle {
            assertTrue(ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
        val scenario = ui.activityRule.scenario
        if (BuildConfig.CONTROL_PROFILE_SHA256.isNotEmpty()) {
            ui.onNodeWithText("Chọn hồ sơ thiết bị").assertExists()
            ui.onNodeWithTag("control_password").assertDoesNotExist()
        } else {
            ui.onNodeWithText("Kiểm tra đăng nhập").assertIsNotEnabled()
            ui.onNodeWithTag("control_account").performScrollTo().performTextInput("fixture@example.invalid")
            ui.onNodeWithTag("control_password").performScrollTo().performTextInput("fixture")
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            for (tag in listOf("control_region", "control_account", "control_password")) {
                val input = ui.onNodeWithTag(tag).fetchSemanticsNode()
                assertTrue(input.config[SemanticsProperties.EditableText].text.isEmpty())
            }
            ui.onNodeWithText("Kiểm tra đăng nhập").assertIsNotEnabled()

            ui.onNodeWithTag("control_region").performScrollTo().performTextInput("+84")
            ui.onNodeWithTag("control_account").performScrollTo().performTextInput("fixture@example.invalid")
            ui.onNodeWithTag("control_password").performScrollTo().performTextInput("fixture")
            ui.onNodeWithText("Kiểm tra đăng nhập").assertIsEnabled()
        }
        scenario.recreate()
        if (BuildConfig.CONTROL_PROFILE_SHA256.isEmpty()) {
            for (tag in listOf("control_region", "control_account", "control_password")) {
                val input = ui.onNodeWithTag(tag).fetchSemanticsNode()
                assertTrue(input.config[SemanticsProperties.EditableText].text.isEmpty())
            }
        }
        ui.onNodeWithText("Bắt đầu dọn dẹp").assertDoesNotExist()
        ui.onNodeWithText("Chuyển sang chế độ chờ").assertDoesNotExist()
        ui.onNodeWithText("Về đế sạc").assertDoesNotExist()
        ui.onNodeWithText("Gửi lệnh").assertDoesNotExist()
        if (BuildConfig.CONTROL_PROFILE_SHA256.isEmpty()) {
            ui.onNodeWithText("Kiểm tra đăng nhập").assertIsNotEnabled()
        } else {
            ui.onNodeWithText("Chọn hồ sơ thiết bị").assertExists()
        }
    }
}
