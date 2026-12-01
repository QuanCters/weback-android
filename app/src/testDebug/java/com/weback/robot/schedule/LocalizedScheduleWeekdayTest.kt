package com.weback.robot.schedule

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.protocol.SimulatorRobotTransport
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class LocalizedScheduleWeekdayTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun weekdayMenuReviewAndReadbackFollowTheDashboardLanguage() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val robot = app.container.robotTransport as SimulatorRobotTransport
        val clock = Clock.fixed(Instant.parse("2026-12-04T13:59:59Z"), ZoneOffset.UTC)
        val schedules = SimulatorSchedules(clock, lifetime = robot.simulatorLifetime)
        assertSame(schedules, simulatorSchedules(robot) { schedules })
        ActivityScenario.launch(MainActivity::class.java).use { checkWeeklySchedule() }
    }

    private fun checkWeeklySchedule() {
        ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
        ui.onNodeWithText("Thêm lịch").performScrollTo().performClick()
        ui.onNodeWithText("Thứ Hai").assertHasClickAction().performClick()
        val menu = hasAnyAncestor(isPopup())
        for (day in listOf("Thứ Hai", "Thứ Ba", "Thứ Tư", "Thứ Năm", "Thứ Sáu", "Thứ Bảy", "Chủ nhật")) {
            ui.onNode(menu and hasText(day)).performScrollTo().assertIsDisplayed().assertHasClickAction()
        }
        ui.onNode(menu and hasText("Thứ Sáu")).performScrollTo().performClick()
        ui.onNodeWithText("Xem lại").performClick()
        val friday = ui.onNodeWithText("Hằng tuần · Thứ Sáu lúc 09:00")
        friday.assertIsDisplayed()
        ui.onNodeWithText("2026-12-04 09:00:00 -05:00 · America/New_York").assertIsDisplayed()
        ui.onNodeWithText("Xác nhận").performClick()
        ui.onNodeWithText("Đã xác minh qua kết quả đọc lại từ trình mô phỏng").performScrollTo().assertIsDisplayed()
        friday.performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("English").performScrollTo().performClick()
        ui.onNodeWithText("Weekly · FRIDAY at 09:00").performScrollTo().assertIsDisplayed()
    }
}
