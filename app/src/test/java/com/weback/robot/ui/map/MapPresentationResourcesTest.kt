package com.weback.robot.ui.map

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.domain.map.RasterSnapshot
import java.io.File
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w360dp-h780dp-port-mdpi")
class MapPresentationResourcesTest {
    @get:Rule val ui = createComposeRule()

    private val warning = "Warning: HOSLAM TCP port 9999 is unauthenticated and unencrypted on your local LAN. " +
        "This client is strictly receive-only (0 outbound command bytes). Confirming the IP address allows map observation only. " +
        "The robot's identity is unverified. Physical commands are blocked."
    private val isolation = "Trust Notice: Android INTERNET permission and canonical RFC1918 IPv4 checks (.1-.254, zero DNS) " +
        "are application-level controls, not kernel network isolation."

    @Test fun liveDisclosuresPreserveExactTextWithoutStartingObservation() {
        var starts = 0
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState()).copy(supportsLiveLan = true)
        ui.setContent { MapScreen(state, {}, {}, {}, {}, onStartLiveSession = { starts++ }) }
        ui.onNodeWithText("Local LAN Read-Only HOSLAM Stream (Fixed Port 9999)").performScrollTo()
        ui.onNodeWithTag("local_live_security_warning").performScrollTo().assertTextEquals(warning)
        ui.onNodeWithTag("local_live_isolation_disclosure").performScrollTo().assertTextEquals(isolation)
        ui.onNodeWithText("Canonical RFC1918 IPv4 (Port 9999)").performScrollTo()
        ui.onNodeWithTag("checkbox_live_confirm").performScrollTo()
            .assertTextEquals("Confirm manual RFC1918 read-only observation on port 9999")
        ui.onNodeWithTag("btn_live_connect").assertIsNotEnabled()
        assertEquals(0, starts)
    }

    @Test fun rasterDescriptionsAndViewportRetainTheSignedEnglishContract() {
        var snapshot by mutableStateOf<RasterSnapshot?>(null)
        ui.setContent { MapCanvas(snapshot) }
        ui.onNodeWithTag("map_empty_placeholder").assertContentDescriptionEquals("No valid map raster received")
        ui.runOnIdle { snapshot = RasterSnapshot(2, 3, byteArrayOf(0, 1, 2, 3, 4, 5), frameGeneration = 17) }
        ui.onNodeWithTag("map_canvas").assertContentDescriptionEquals("Local HOSLAM map raster 2 by 3, generation 17")
        ui.onNodeWithTag("map_viewport_label").assertTextEquals("Zoom: 1.0x | Pan: (0, 0)")
        ui.onNodeWithTag("btn_map_zoom_in").performClick()
        ui.onNodeWithTag("btn_map_pan_right").performClick()
        ui.onNodeWithTag("map_viewport_label").assertTextEquals("Zoom: 1.5x | Pan: (24, 0)")
        ui.onNodeWithTag("btn_map_reset_view").performClick()
        ui.onNodeWithTag("map_viewport_label").assertTextEquals("Zoom: 1.0x | Pan: (0, 0)")
    }

    @Test fun allEightMessagesExistInThePackagedResourceTable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun message(name: String, vararg args: Any): String {
            val id = context.resources.getIdentifier(name, "string", context.packageName)
            assertNotEquals("Missing resource: $name", 0, id)
            return if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
        }
        assertEquals("Local LAN Read-Only HOSLAM Stream (Fixed Port 9999)", message("map_live_heading", 9999))
        assertEquals(warning, message("map_live_security_warning", 9999))
        assertEquals(isolation, message("map_live_isolation_disclosure"))
        assertEquals("Canonical RFC1918 IPv4 (Port 9999)", message("map_live_endpoint_label", 9999))
        assertEquals("Confirm manual RFC1918 read-only observation on port 9999", message("map_live_consent_label", 9999))
        assertEquals("No valid map raster received", message("map_empty_description"))
        assertEquals("Local HOSLAM map raster 2 by 3, generation 17", message("map_raster_description", 2, 3, 17))
        assertEquals("Zoom: 1.5x | Pan: (24, 0)", String.format(Locale.US,
            message("map_viewport_format"), 1.5f, 24f, 0f))
    }

    @Test fun mapPresentationDoesNotEmbedTheEightEnglishMessages() {
        val relative = "src/main/java/com/weback/robot/ui/map"
        val directory = listOf(File(relative), File("app", relative)).single { it.isDirectory }
        val screen = File(directory, "MapScreen.kt").readText()
        val canvas = File(directory, "MapCanvas.kt").readText()
        for (text in listOf("Local LAN Read-Only HOSLAM Stream", "Warning: HOSLAM TCP port", "Trust Notice: Android INTERNET",
            "Canonical RFC1918 IPv4 (Port", "Confirm manual RFC1918 read-only observation")) {
            assertFalse("Inline map disclosure: $text", screen.contains(text))
        }
        for (text in listOf("No valid map raster received", "Local HOSLAM map raster", "Zoom: %.1fx")) {
            assertFalse("Inline canvas presentation: $text", canvas.contains(text))
        }
    }
}
