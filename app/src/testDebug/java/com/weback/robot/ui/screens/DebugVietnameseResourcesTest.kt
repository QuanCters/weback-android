package com.weback.robot.ui.screens

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DebugVietnameseResourcesTest {
    private fun vietnameseContext(): Context {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val configuration = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag("vi")) }
        return app.createConfigurationContext(configuration)
    }

    @Test fun unavailableHistoryDoesNotClaimThereAreNoRuns() {
        val vi = vietnameseContext()
        assertEquals("Không thể xem lịch sử dọn dẹp của thiết bị này.", vi.getString(R.string.history_unavailable))
        assertEquals("Trang này chưa có lượt dọn dẹp nào.", vi.getString(R.string.history_empty))
    }

    @Test fun privacyDisclosureNamesTheInspectorAsTheScopeOfItsGuarantees() {
        val vi = vietnameseContext()
        assertEquals(
            "Dữ liệu chẩn đoán chỉ nằm trong RAM và sẽ bị xóa khi tiến trình ứng dụng kết thúc. " +
                "Trình chẩn đoán không tải dữ liệu lên, không thu thập dữ liệu đo từ xa và không ghi gì ra đĩa. " +
                "Trình chẩn đoán không bao giờ ghi lại khung dữ liệu thô, hình ảnh bản đồ, địa chỉ IP, tên mạng Wi-Fi hoặc thông báo lỗi.",
            vi.getString(R.string.diagnostic_disclosure_text)
        )
    }

    @Test fun simulatorDetailsAndSafetyDisclosuresResolveInVietnamese() {
        val vi = vietnameseContext()
        assertEquals("Lịch dọn dẹp · Trình mô phỏng ngoại tuyến", vi.getString(R.string.schedule_title))
        assertEquals("Thời lượng: 42 s", vi.getString(R.string.history_duration, "42 s"))
        assertEquals("Bản đồ huấn luyện A", vi.getString(R.string.training_map_identity, "A"))
        assertEquals("⚠ chưa xác thực • không mã hóa • chỉ nhận", vi.getString(R.string.local_live_dock_warning_short))
        assertEquals("Chỉ kiểm soát ở cấp ứng dụng", vi.getString(R.string.local_live_dock_isolation))
    }
}
