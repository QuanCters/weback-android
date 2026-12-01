package com.weback.robot.schedule

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.protocol.SimulatorRobotTransport
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog

@RunWith(AndroidJUnit4::class)
class ScheduleWorkspaceStatesTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun withSchedules(reply: () -> FixtureReply, check: (AtomicInteger) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val robot = SimulatorRobotTransport()
        val requests = AtomicInteger()
        simulatorSchedules(robot) {
            SimulatorSchedules(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), lifetime = robot.simulatorLifetime) {
                requests.incrementAndGet()
                reply()
            }
        }
        app.replaceContainerForTesting(OfflineAppContainer(context = app, robotTransportOverride = robot))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { check(requests) }
        } finally {
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }

    private fun tapInDashboard(label: String) = ui.onNodeWithText(label).performScrollTo().performClick()

    private fun reviewCountdown() {
        tapInDashboard("Add schedule")
        ui.onNodeWithText("Countdown").performClick()
        ui.onNodeWithText("Minutes").performTextReplacement("12")
        ui.onNodeWithText("Review").performClick()
    }

    private fun dialogBack() = ui.runOnIdle { requireNotNull(ShadowDialog.getLatestDialog()).onBackPressed() }

    @Test fun backFromEditorAndReviewLeaveZeroRequestsAndDelayedConfirmCreatesNoVerifiedRow() =
        withSchedules({ FixtureReply.DELAY_READBACK }) { requests ->
            tapInDashboard("Add schedule")
            ui.onNodeWithText("Simulator cleaning draft").assertIsDisplayed()
            dialogBack()
            ui.onNodeWithText("Simulator cleaning draft").assertDoesNotExist()
            reviewCountdown()
            ui.onNodeWithText("Confirm").assertIsDisplayed()
            dialogBack()
            ui.onNodeWithText("Confirm").assertDoesNotExist()
            ui.onNodeWithText("No verified schedules").performScrollTo().assertIsDisplayed()
            assertEquals(0, requests.get())
            reviewCountdown()
            ui.onNodeWithText("Confirm").performClick()
            ui.onNodeWithText("Accepted · awaiting simulator readback").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("No verified schedules").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Countdown · 12 minutes").assertDoesNotExist()
            assertEquals(1, requests.get())
        }

    @Test fun failedDeletionPreservesTheLastVerifiedCountdownInTheDashboard() {
        var reply = FixtureReply.READBACK
        withSchedules({ reply }) { requests ->
            reviewCountdown()
            ui.onNodeWithText("Confirm").performClick()
            ui.onNodeWithText("Verified by simulator readback").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Countdown · 12 minutes").performScrollTo().assertIsDisplayed()
            assertEquals(1, requests.get())
            reply = FixtureReply.FAIL
            tapInDashboard("Delete")
            ui.onNodeWithText("Confirm").performClick()
            ui.onNodeWithText("Simulator change failed").performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("Countdown · 12 minutes").performScrollTo().assertIsDisplayed()
            assertEquals(2, requests.get())
        }
    }
}
