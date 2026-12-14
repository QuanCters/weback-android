package com.weback.robot.control

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsProperties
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
import com.weback.robot.security.PilotClientFactory
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "vi-rVN")
class ControlActivityTest {
    @get:Rule val ui = createAndroidComposeRule<ControlActivity>()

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

    @Test fun emptyOwnerInventoryShowsLinkingInstructions() {
        val service = OwnerService("""{"code":1,"data":{"thing_list":[]}}""")
        signIn(service, "Chưa liên kết thiết bị nào")
        ui.onNodeWithText("Hãy liên kết R8S với tài khoản này trong WeBack.").assertExists()
        closeWithoutSelection(service)
    }

    @Test fun failedInventoryIsNotAnEmptyAccount() {
        val service = OwnerService("""{"code":0}""")
        signIn(service, "Không tải được danh sách thiết bị")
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
        ui.onNodeWithText(button).assertIsNotEnabled()
        ui.onNodeWithTag("control_region").performScrollTo().performTextInput("+86")
        ui.onNodeWithTag("control_account").performScrollTo().performTextInput("owner@example.invalid")
        ui.onNodeWithTag("control_password").performScrollTo().performTextInput("fixture")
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

    private class OwnerService(inventory: String?) : WebSocket.Factory {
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
                    "https://user.grit-cloud.cn/prod/oauth" -> """{"code":1,"data":{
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
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            pick(bytes + ' '.code.toByte())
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
