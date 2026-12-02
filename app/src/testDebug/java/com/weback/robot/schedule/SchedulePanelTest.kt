package com.weback.robot.schedule

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SchedulePanelTest {
    @get:Rule val compose = createComposeRule()

    @Test fun reloadShowsCompetingScheduleBeforeUserCanChangeIt() {
        val schedules = SimulatorSchedules(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)) {
            FixtureReply.DELAY_READBACK
        }
        val create = schedules.review(Action.CREATE, timing = Countdown(12))!!
        schedules.confirm(create)
        schedules.readback(create)
        val original = schedules.state.value.rows.single()
        val edit = schedules.review(Action.EDIT, original, Countdown(7))!!
        schedules.confirm(edit)
        schedules.readback(edit, ScheduleRow(original.id, 3, Countdown(9), true, Instant.ofEpochSecond(540)))
        compose.setContent { SchedulePanel(schedules) }
        compose.onNodeWithText("Countdown · 12 minutes").assertIsDisplayed()
        compose.onNodeWithText("Disable").performClick()
        compose.onNodeWithText("Confirm").assertDoesNotExist()
        compose.onNodeWithText("Reload simulator schedules").performClick()
        compose.onNodeWithText("Countdown · 9 minutes").assertIsDisplayed()
        compose.onNodeWithText("Countdown · 12 minutes").assertDoesNotExist()
        compose.onNodeWithText("Disable").performClick()
        compose.onNodeWithText("Confirm").assertIsDisplayed()
    }

    @Test fun reviewCancelConfirmEditAndRemoveFromList() {
        val schedules = SimulatorSchedules(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
        compose.setContent { SchedulePanel(schedules) }
        fun tap(label: String) = compose.onNodeWithText(label).performClick()
        tap("Add schedule")
        tap("Countdown")
        compose.onNodeWithText("Minutes").performTextReplacement("12")
        tap("Review")
        tap("Cancel")
        compose.onNodeWithText("No verified schedules").assertIsDisplayed()
        tap("Add schedule")
        tap("Countdown")
        compose.onNodeWithText("Minutes").performTextReplacement("12")
        tap("Review")
        tap("Confirm")
        compose.onNodeWithText("Countdown · 12 minutes", substring = true).assertIsDisplayed()
        tap("Edit")
        compose.onNodeWithText("Minutes").performTextReplacement("7")
        tap("Review")
        tap("Confirm")
        tap("Disable")
        tap("Confirm")
        compose.onNodeWithText("Countdown · 7 minutes", substring = true).assertIsDisplayed()
        tap("Delete")
        tap("Confirm")
        compose.onNodeWithText("No verified schedules").assertIsDisplayed()
    }
}
