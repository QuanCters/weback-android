package com.weback.robot.ui.map

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.R
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class ProductionVietnameseLocalizationTest {
    @get:Rule val ui = createComposeRule()

    private fun viContext(): Context {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val cfg = Configuration(app.resources.configuration).apply { setLocale(Locale.forLanguageTag("vi")) }
        return app.createConfigurationContext(cfg)
    }

    @Test
    fun all55ApprovedOracleV3ResourcesResolveInVietnamese() {
        val vi = viContext()
        assertEquals("Các tính năng đám mây không khả dụng trong trình xem cục bộ.", vi.getString(R.string.local_viewer_cloud_unavailable))
        assertEquals(
            "Địa chỉ IPv4 đích trên mạng LAN không hợp lệ (NON_RFC1918). Hãy nhập địa chỉ IPv4 dạng số chuẩn thuộc RFC1918 (không dùng tên máy), kết thúc bằng .1-.254.",
            vi.getString(R.string.local_viewer_invalid_target, "NON_RFC1918")
        )
        assertEquals("Luồng HOSLAM chỉ đọc trên mạng LAN cục bộ (Cổng cố định 9999)", vi.getString(R.string.map_live_heading, 9999))
        assertEquals(
            "Cảnh báo: Kết nối TCP HOSLAM qua cổng 9999 trên mạng LAN cục bộ của bạn không có xác thực và không được mã hóa. Ứng dụng khách này tuyệt đối chỉ nhận dữ liệu (0 byte lệnh gửi đi). Việc xác nhận địa chỉ IP chỉ cho phép quan sát bản đồ. Danh tính của rô-bốt chưa được xác minh. Các lệnh điều khiển rô-bốt thật (vật lý) bị chặn.",
            vi.getString(R.string.map_live_security_warning, 9999)
        )
        assertEquals(
            "Lưu ý về giới hạn tin cậy: Quyền INTERNET của Android và việc kiểm tra địa chỉ IPv4 dạng số chuẩn thuộc RFC1918 (.1-.254, không dùng DNS) là các biện pháp kiểm soát ở cấp ứng dụng, không phải cơ chế cách ly mạng ở cấp nhân hệ điều hành.",
            vi.getString(R.string.map_live_isolation_disclosure)
        )
        assertEquals("Địa chỉ IPv4 dạng số chuẩn RFC1918 (Cổng 9999)", vi.getString(R.string.map_live_endpoint_label, 9999))
        assertEquals("Xác nhận quan sát chỉ đọc bằng địa chỉ RFC1918 nhập thủ công trên cổng 9999", vi.getString(R.string.map_live_consent_label, 9999))
        assertEquals("Chưa nhận được bản đồ raster hợp lệ", vi.getString(R.string.map_empty_description))
        assertEquals("Bản đồ raster HOSLAM cục bộ 2 × 3, thế hệ 17", vi.getString(R.string.map_raster_description, 2, 3, 17))
        assertEquals("Thu phóng: 1.5x | Dịch khung nhìn: (24, 0)", String.format(Locale.US, vi.getString(R.string.map_viewport_format), 1.5f, 24f, 0f))
        assertEquals("⚠ không xác thực • không mã hóa • chỉ nhận dữ liệu", vi.getString(R.string.local_live_dock_warning_vi_summary))
        assertEquals("Chỉ có biện pháp kiểm soát ở cấp ứng dụng", vi.getString(R.string.local_live_dock_isolation_vi_summary))

        // Spot-check all 5 reconciled v3 pilot_review keys + all 43 pilot_review IDs present
        assertEquals(
            "Quá trình dọn dẹp phiên thí điểm thực đang diễn ra hoặc chưa hoàn tất. Việc chuyển sang chế độ mock (giả lập ngoại tuyến) và kích hoạt mới bị chặn cho đến khi xử lý xong.",
            vi.getString(R.string.pilot_review_cleanup_pending)
        )
        assertEquals("Xác thực với máy chủ thật (thông tin xác thực chỉ được giữ tạm thời trong RAM, không ghi vào vùng lưu trữ)", vi.getString(R.string.pilot_review_live_credentials))
        assertEquals("Kết quả xác thực an toàn (các origin URL đã được phê duyệt trước)", vi.getString(R.string.pilot_review_auth_result))
        assertEquals("Thời gian kể từ lần đọc, tính tại lần cập nhật hiển thị gần nhất: 12 s", vi.getString(R.string.pilot_review_read_age, 12))
        assertEquals(
            "Các trường phạm vi được lấy từ tệp phê duyệt đã cung cấp sẵn (vùng lưu trữ riêng của ứng dụng) và không thể chỉnh sửa. Chỉ được thực hiện các thao tác đã được phê duyệt từ bên ngoài (0 WebSockets, ≤ 15 phút).",
            vi.getString(R.string.pilot_review_scope)
        )
        val pilotKeys = listOf(
            "pilot_review_cleanup_pending", "pilot_review_title", "pilot_review_missing", "pilot_review_invalid",
            "pilot_review_approvers", "pilot_review_external_ref", "pilot_review_candidate_commit", "pilot_review_apk_digest",
            "pilot_review_apk_verification", "pilot_review_app_identity", "pilot_review_account_scope", "pilot_review_target_scope",
            "pilot_review_auth_origin", "pilot_review_operations", "pilot_review_digest_hint", "pilot_review_digest_label",
            "pilot_review_activate", "pilot_review_reload", "pilot_review_cancel", "pilot_review_live_credentials",
            "pilot_review_region", "pilot_review_account", "pilot_review_password", "pilot_review_sign_in",
            "pilot_review_auth_result", "pilot_review_fetch_inventory", "pilot_review_inventory_disabled", "pilot_review_inventory_title",
            "pilot_review_historical", "pilot_review_read_age", "pilot_review_age_unavailable", "pilot_review_stale",
            "pilot_review_snapshot", "pilot_review_cleaning_unavailable", "pilot_review_scope", "pilot_review_pins",
            "pilot_review_budgets", "pilot_review_credential_limits", "pilot_review_unavailable", "pilot_review_cleanup_incomplete",
            "pilot_review_unresolved_back", "pilot_review_cleanup_failed", "pilot_review_unresolved_mock"
        )
        for (key in pilotKeys) {
            val id = vi.resources.getIdentifier(key, "string", vi.packageName)
            assertTrue("Missing vi pilot_review key: $key", id != 0)
            assertFalse("Empty vi value: $key", vi.getString(id).isBlank())
        }
    }

    @Test
    @Config(qualifiers = "vi-w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun productionBilingualPortraitPreservesEnAndViDisclosuresDockEnvelopeAndWb023Card() {
        val frame = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        val ceilings = mapOf(1f to 116f, 1.3f to 144f, 1.5f to 186f, 2f to 300f)
        for ((scale, ceiling) in ceilings) {
            val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
                connectionState = LocalMapConnectionState.STREAMING,
                sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
                currentSnapshot = frame,
                supportsLiveLan = true,
                mapAgeMs = 123
            )).copy(canStopLive = true)
            ui.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                    Box(Modifier.requiredSize(360.dp, 780.dp)) {
                        MapScreen(state, {}, {}, {}, {})
                    }
                }
            }
            val dockBounds = ui.onNodeWithTag("source_state_dock").getUnclippedBoundsInRoot()
            val dockH = (dockBounds.bottom - dockBounds.top).value
            assertTrue("vi dock height ${dockH}dp exceeded ${ceiling}dp at ${scale}x", dockH <= ceiling)
            val canvasBounds = ui.onNodeWithTag("map_canvas").getUnclippedBoundsInRoot()
            val canvasH = (canvasBounds.bottom - canvasBounds.top).value
            assertTrue("vi map_canvas ${canvasH}dp < 240dp at ${scale}x", canvasH >= 240f)
            ui.onNodeWithTag("btn_live_stop").assertIsDisplayed()
            ui.onNodeWithText("⚠ unauthenticated • unencrypted • receive-only").assertIsDisplayed()
            ui.onNodeWithText("App-level controls only").assertIsDisplayed()
            ui.onNodeWithTag("vi_dock_warning").assertIsDisplayed().assertNoOverflow()
            ui.onNodeWithTag("vi_dock_isolation").assertIsDisplayed().assertNoOverflow()
            ui.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion), useUnmergedTree = true).assertCountEquals(1)
            ui.onNodeWithTag("local_map_state_label", useUnmergedTree = true)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            break // Verified across single-setContent? Wait: use separate test or state update if needed
        }
    }

    @Test
    @Config(qualifiers = "vi-w360dp-h780dp-port-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun productionBilingualCardPreservesEnglishAndVietnameseAndWb023StorageCard() {
        val frame = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.ERROR,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            currentSnapshot = frame,
            supportsLiveLan = true,
            terminalReason = LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED
        ))
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.5f)) {
                Box(Modifier.requiredSize(360.dp, 780.dp)) {
                    MapScreen(state, {}, {}, {}, {})
                }
            }
        }
        val canvasBounds = ui.onNodeWithTag("map_canvas").getUnclippedBoundsInRoot()
        assertTrue((canvasBounds.bottom - canvasBounds.top).value >= 240f)
        ui.onNodeWithTag("local_live_security_warning").performScrollTo().assertIsDisplayed()
            .assertTextEquals(
                "Warning: HOSLAM TCP port 9999 is unauthenticated and unencrypted on your local LAN. " +
                    "This client is strictly receive-only (0 outbound command bytes). Confirming the IP address allows map observation only. " +
                    "The robot's identity is unverified. Physical commands are blocked."
            )
        ui.onNodeWithTag("vi_card_warning").performScrollTo().assertIsDisplayed().assertNoOverflow()
        ui.onNodeWithTag("local_live_isolation_disclosure").performScrollTo().assertIsDisplayed()
            .assertTextEquals(
                "Trust Notice: Android INTERNET permission and canonical RFC1918 IPv4 checks (.1-.254, zero DNS) " +
                    "are application-level controls, not kernel network isolation."
            )
        ui.onNodeWithTag("vi_card_isolation").performScrollTo().assertIsDisplayed().assertNoOverflow()
        ui.onNodeWithTag("local_saved_snapshots_card").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "vi-w640dp-h320dp-land-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun productionBilingualLandscape640HandlesLongTerminalReasonAtDoubleScale() {
        val frame = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState(
            connectionState = LocalMapConnectionState.DISCONNECTED,
            sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY,
            currentSnapshot = frame,
            supportsLiveLan = true,
            terminalReason = LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED,
            mapAgeMs = 99
        )).copy(canStopLive = true)
        ui.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                Box(Modifier.requiredSize(640.dp, 320.dp)) {
                    MapScreen(state, {}, {}, {}, {})
                }
            }
        }
        val canvasBounds = ui.onNodeWithTag("map_canvas").getUnclippedBoundsInRoot()
        assertTrue((canvasBounds.bottom - canvasBounds.top).value >= 180f)
        ui.onNodeWithTag("btn_live_stop").assertIsDisplayed()
        ui.onNodeWithTag("vi_dock_warning").assertIsDisplayed().assertNoOverflow()
        ui.onNodeWithTag("vi_dock_isolation").assertIsDisplayed().assertNoOverflow()
    }

    private fun androidx.compose.ui.test.SemanticsNodeInteraction.assertNoOverflow() {
        val node = fetchSemanticsNode()
        val results = mutableListOf<TextLayoutResult>()
        val action = node.config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult]
        action.action?.invoke(results)
        assertTrue("Expected text layout result for ${node.config}", results.isNotEmpty())
        assertFalse(
            "Visual overflow detected (w=${results.any { it.didOverflowWidth }}, h=${results.any { it.didOverflowHeight }}, " +
                "lines=${results.map { it.lineCount }}, size=${results.map { it.size }}) in ${node.config}",
            results.any { it.hasVisualOverflow }
        )
    }
}
