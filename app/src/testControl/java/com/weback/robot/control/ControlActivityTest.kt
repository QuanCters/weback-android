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
import java.security.MessageDigest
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
