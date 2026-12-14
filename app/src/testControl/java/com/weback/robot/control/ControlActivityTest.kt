package com.weback.robot.control

import android.view.WindowManager
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.BuildConfig
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "vi-rVN")
class ControlActivityTest {
    @get:Rule val ui = createAndroidComposeRule<ControlActivity>()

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
