package com.weback.robot.ui.navigation

import android.net.ConnectivityManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.AppContainerDependency
import com.weback.robot.core.DefaultPilotContainer
import com.weback.robot.domain.pilot.PilotModeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(AndroidJUnit4::class)
class PilotProductNavigationTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun click(tag: String) = ui.onNodeWithTag(tag).performScrollTo().performClick()

    @Test fun bridgePresentWithoutNetworkLeavesMapAndDashboardAvailable() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val network = requireNotNull(app.getSystemService(ConnectivityManager::class.java))
        shadowOf(network).setActiveNetworkInfo(null)
        shadowOf(network).clearAllNetworks()
        val resolved = CopyOnWriteArrayList<AppContainerDependency>()
        DefaultPilotContainer(context = app, dependencyResolutionObserver = { resolved.add(it) }).use { container ->
            app.replaceContainerForTesting(container)
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                assertNull(network.activeNetwork)
                ui.onNodeWithTag("simulator_badge").assertIsDisplayed()
                click("btn_open_pilot_readiness")
                ui.onNodeWithTag("pilot_mode_badge").assertIsDisplayed().assertTextContains("OFFLINE", substring = true)
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                ui.onNodeWithTag("pilot_mode_badge").assertDoesNotExist()
                ui.onNodeWithTag("simulator_badge").assertIsDisplayed()
                click("btn_open_local_map")
                ui.onNodeWithTag("local_map_source_badge").assertIsDisplayed().assertTextContains("SYNTHETIC REPLAY")
                ui.onNodeWithTag("btn_back_to_simulator").performClick()
                ui.onNodeWithTag("simulator_badge").assertIsDisplayed()
                assertNull(network.activeNetwork)
                assertFalse(container.pilotAuthorizationGate.isAuthorized)
                assertEquals(PilotModeState.OfflineDefault, container.pilotSessionController.pilotModeState.value)
                val cloud = setOf(AppContainerDependency.AUTH_GATEWAY, AppContainerDependency.INVENTORY_GATEWAY,
                    AppContainerDependency.REALTIME_TRANSPORT, AppContainerDependency.INVENTORY_REPOSITORY,
                    AppContainerDependency.SESSION_COORDINATOR)
                assertEquals(emptyList<AppContainerDependency>(), resolved.filter { it in cloud })
            }
        }
    }

    @Test fun selectedFixtureSourceRemainsVisibleWhileScrollingAndClearsOnDisconnect() {
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            click("btn_open_pilot_readiness")
            click("btn_start_mock_pilot")
            ui.onNodeWithTag("pilot_input_region").performScrollTo().performTextInput("+1")
            ui.onNodeWithTag("pilot_input_account").performScrollTo().performTextInput("mock-pilot@offline.invalid")
            ui.onNodeWithTag("pilot_input_password").performScrollTo().performTextInput("MockSecret1!")
            click("btn_pilot_submit_login")
            click("btn_pilot_refresh_inventory")
            click("btn_observe_offline_laser_01")
            ui.onNodeWithTag("pilot_selected_status").performScrollTo().assertTextContains("Source: offline telemetry fixture")
            val disconnect = ui.onNodeWithTag("btn_pilot_emergency_disconnect")
            disconnect.performScrollTo().assertIsDisplayed()
            ui.onNodeWithTag("pilot_mode_badge").assertIsDisplayed().assertTextContains("Source: offline telemetry fixture")
            ui.onNodeWithTag("pilot_selected_source", useUnmergedTree = true)
                .assertIsDisplayed().assertTextContains("Source: offline telemetry fixture")
            disconnect.performClick()
            ui.waitForIdle()
            ui.onNodeWithTag("pilot_selected_status").performScrollTo().assertTextContains("No active read-only telemetry observation")
            ui.onNodeWithTag("pilot_mode_badge").assertIsDisplayed().assertTextContains("OFFLINE", substring = true)
            ui.onNodeWithTag("pilot_selected_source", useUnmergedTree = true).assertDoesNotExist()
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            ui.onNodeWithTag("pilot_mode_badge").assertDoesNotExist()
            ui.onNodeWithTag("simulator_badge").assertIsDisplayed()
        }
    }
}
