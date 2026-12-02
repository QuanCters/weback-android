package com.weback.robot

import android.content.ComponentName
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.app.local.diagnostics.DiagnosticSummary
import com.weback.robot.ui.map.DiagnosticInspectorScreen
import com.weback.robot.ui.theme.WeBackTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression test for DEF-01:
 * Verifies [MainActivity] declares `windowSoftInputMode="adjustResize"` so focusing text inputs on
 * [DiagnosticInspectorScreen] or [com.weback.robot.ui.map.MapScreen] does not pan top controls
 * and safety disclosures off-screen (`bounds=(0,0,0,0)`).
 */
@RunWith(RobolectricTestRunner::class)
class MainActivitySoftInputModeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    @Suppress("DEPRECATION")
    fun mainActivityDeclaresAdjustResizeSoftInputMode() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val component = ComponentName(context, MainActivity::class.java)
        val activityInfo = context.packageManager.getActivityInfo(component, 0)
        val adjustMode = activityInfo.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        assertEquals(
            "MainActivity must declare android:windowSoftInputMode=\"adjustResize\" so IME never pans headers off-screen",
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            adjustMode
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h360dp-port-mdpi")
    fun diagnosticHeaderRemainsDisplayedUnderImeResizedHeight() {
        val summary = DiagnosticSummary.from(LocalMapRepositoryState())
        composeRule.setContent {
            WeBackTheme(dynamicColor = false) {
                DiagnosticInspectorScreen(summary, emptyList(), {}) { _, _, _ -> null }
            }
        }
        composeRule.onNodeWithTag("diagnostic_header").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_diagnostic_copy_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("btn_diagnostic_export_details").assertIsDisplayed()
        composeRule.onNodeWithTag("diagnostic_non_capability_footer").assertIsDisplayed()
    }
}
