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
    @Test fun simulatorDetailsAndSafetyDisclosuresResolveInVietnamese() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val configuration = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag("vi")) }
        val vi = app.createConfigurationContext(configuration)
        assertEquals("Lịch dọn dẹp · Trình mô phỏng ngoại tuyến", vi.getString(R.string.schedule_title))
        assertEquals("Thời lượng: 42 s", vi.getString(R.string.history_duration, "42 s"))
        assertEquals("Bản đồ huấn luyện A", vi.getString(R.string.training_map_identity, "A"))
        assertEquals("⚠ chưa xác thực • không mã hóa • chỉ nhận", vi.getString(R.string.local_live_dock_warning_short))
        assertEquals("Chỉ kiểm soát ở cấp ứng dụng", vi.getString(R.string.local_live_dock_isolation))
    }
}
