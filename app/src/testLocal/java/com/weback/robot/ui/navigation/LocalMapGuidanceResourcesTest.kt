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
