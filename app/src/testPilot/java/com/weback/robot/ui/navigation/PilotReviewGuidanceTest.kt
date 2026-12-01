package com.weback.robot.ui.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.PilotAppContainer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w360dp-h740dp-port-mdpi")
class PilotReviewGuidanceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun unprovisionedReviewCanReloadAndCancelWithoutActivating() {
        val gate = ((ui.activity.application as WeBackApplication).container as PilotAppContainer).pilotAuthorizationGate
        fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()
        click("btn_open_pilot_readiness")
        click("btn_open_live_auth_review")
        ui.onNodeWithTag("btn_validate_live_auth").performScrollTo().assertTextContains("Verify & Activate")
        ui.onNodeWithTag("btn_refresh_provisioned_auth").assertTextContains("Reload")
        click("btn_refresh_provisioned_auth")
        ui.onNodeWithTag("live_auth_provisioned_status").performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("btn_cancel_live_auth").performScrollTo().assertTextContains("Cancel Review").performClick()
        ui.onNodeWithTag("live_auth_review_panel").assertDoesNotExist()
        ui.onNodeWithTag("pilot_input_password").assertDoesNotExist()
        assertFalse(gate.isAuthorized)

        val resources = ui.activity.resources
        for ((name, text) in listOf(
            "pilot_review_activate" to "Verify & Activate",
            "pilot_review_reload" to "Reload",
            "pilot_review_cancel" to "Cancel Review",
            "pilot_review_fetch_inventory" to "Fetch Target Inventory (Single Read-Only Request)",
            "pilot_review_cleanup_failed" to "Live storage cleanup failed; resolve cleanup before dismissing."
        )) {
            val id = resources.getIdentifier(name, "string", ui.activity.packageName)
            assertNotEquals("Missing resource: $name", 0, id)
            assertEquals(text, resources.getString(id))
        }
    }

    @Test fun reviewAndCleanupPresentationUseCentralizedOperatorText() {
        val relative = "src/cloudPilot/java/com/weback/robot"
        val root = listOf(File(relative), File("app", relative)).single { it.isDirectory }
        val sheet = File(root, "ui/pilot/PilotReadinessSheet.kt").readText()
        val bridge = File(root, "core/PilotAppContainer.kt").readText()
        for (inline in listOf("Verify & Activate", "Cancel Review", "Fetch Target Inventory (Single Read-Only Request)")) {
            assertFalse("Inline review label: $inline", sheet.contains(inline))
        }
        assertFalse(bridge.contains("Live storage cleanup failed; resolve cleanup before dismissing."))
    }
}
