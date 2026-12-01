package com.weback.robot.schedule

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class LocalizedScheduleWeekdayTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun weekdayMenuReviewAndReadbackFollowTheDashboardLanguage() {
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
        ui.onNodeWithText("Xác nhận").performClick()
        ui.onNodeWithText("Đã xác minh qua kết quả đọc lại từ trình mô phỏng").performScrollTo().assertIsDisplayed()
        friday.performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("English").performScrollTo().performClick()
        ui.onNodeWithText("Weekly · FRIDAY at 09:00").performScrollTo().assertIsDisplayed()
    }
}
