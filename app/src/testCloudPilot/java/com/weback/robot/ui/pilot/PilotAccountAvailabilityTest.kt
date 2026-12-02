package com.weback.robot.ui.pilot

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.pilot.PilotAbortReason
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.ui.theme.WeBackTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PilotAccountAvailabilityTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun mockSignInDisclosesUnavailableAccountActionsAndStopsForManualVerification() {
        val unavailable = "Account registration and account recovery are unavailable in this pilot."
        val manualVerification = "Sign-in stopped. Complete verification manually with the account provider."
        var submissions = 0
        var state by mutableStateOf(
            PilotSheetUiState(
                modeState = PilotModeState.OfflineDefault,
                authorizationId = "MOCK-OFFLINE",
                modeLabel = "Offline mock",
                approvedAuthOrigin = "https://fixture.invalid",
                pinnedApiOrigin = null,
                pinnedWssOrigin = null,
                remainingObservationMs = 0L,
                connectionState = ConnectionState.Disconnected(),
                inventoryState = InventoryState.Idle,
                selectedDevice = null,
                lastAbortReason = null,
                lastDisconnectResult = null
            )
        )
        compose.setContent {
            WeBackTheme(dynamicColor = false) {
                PilotReadinessSheet(
                    state = state,
                    onStartMockPilot = {
                        state = state.copy(modeState = PilotModeState.AuthorizedReady("MOCK-OFFLINE", 60_000L))
                    },
                    onSubmitCredentials = { credentials ->
                        credentials.wipeSecret()
                        submissions++
                        state = state.copy(
                            modeState = PilotModeState.OfflineDefault,
                            lastAbortReason = PilotAbortReason.ChallengeRequired
                        )
                    },
                    onCancelCredentialEntry = {},
                    onRefreshInventory = {},
                    onSelectDevice = {},
                    onEmergencyDisconnect = {},
                    onDismissSheet = {}
                )
            }
        }

        compose.onNodeWithTag("btn_pilot_submit_login").assertDoesNotExist()
        compose.onNodeWithTag("btn_start_mock_pilot").performScrollTo().performClick()
        compose.onNodeWithText(unavailable).performScrollTo().assertIsDisplayed().assertHasNoClickAction()
        compose.onNodeWithText(manualVerification).assertDoesNotExist()
        compose.onNodeWithTag("pilot_input_region").performScrollTo().performTextInput("+1")
        compose.onNodeWithTag("pilot_input_account").performScrollTo().performTextInput("owner@fixture.invalid")
        compose.onNodeWithTag("pilot_input_password").performScrollTo().performTextInput("synthetic")
        compose.runOnIdle { assertEquals(0, submissions) }
        compose.onNodeWithTag("btn_pilot_submit_login").performScrollTo().performClick()

        compose.onNodeWithTag("pilot_disconnect_status").performScrollTo().assertIsDisplayed()
            .assertTextContains("Last Abort: CHALLENGE_REQUIRED")
            .assertTextContains(manualVerification)
        compose.onNodeWithTag("btn_pilot_submit_login").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, submissions) }
    }
}
