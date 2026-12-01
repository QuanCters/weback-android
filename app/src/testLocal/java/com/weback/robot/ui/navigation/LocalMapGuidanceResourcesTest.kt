package com.weback.robot.ui.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en")
class LocalMapGuidanceResourcesTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun mapPresentationKeepsGuidanceProseInResources() {
        val sourcePath = "src/main/java/com/weback/robot/ui/map/MapScreen.kt"
        val source = listOf(File(sourcePath), File("app", sourcePath)).single { it.isFile }.readText()
        assertFalse(source.contains("Cloud features are unavailable in the local viewer."))
        assertFalse(source.contains("Enter a canonical RFC1918 literal ending in .1-.254."))
    }

    @Test fun localViewerResolvesGuidanceForAnUnavailableCloudAndInvalidTarget() {
        val unavailable = "Cloud features are unavailable in the local viewer."
        val error = "Invalid LAN IPv4 target (NON_CANONICAL_IPV4). Enter a canonical RFC1918 literal ending in .1-.254."
        ui.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
        ui.onNodeWithText(unavailable).performScrollTo().assertIsDisplayed()
        ui.onNodeWithTag("input_live_target_ip").performScrollTo().performTextReplacement("localhost")
        ui.onNodeWithTag("local_live_target_error").performScrollTo().assertTextEquals(error)
        ui.onNodeWithTag("btn_live_connect").assertIsNotEnabled()

        val activity = ui.activity
        fun resource(name: String): Int {
            val id = activity.resources.getIdentifier(name, "string", activity.packageName)
            assertNotEquals("Missing string resource: $name", 0, id)
            return id
        }
        assertEquals(unavailable, activity.getString(resource("local_viewer_cloud_unavailable")))
        assertEquals(error, activity.getString(resource("local_viewer_invalid_target"), "NON_CANONICAL_IPV4"))
    }
}
