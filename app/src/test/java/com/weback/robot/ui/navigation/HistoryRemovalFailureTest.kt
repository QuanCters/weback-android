package com.weback.robot.ui.navigation

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.history.CleaningHistory
import com.weback.robot.domain.history.HistoryEntry
import com.weback.robot.domain.history.HistoryFixture
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Observe only construction so two readers can operate on the same genuine in-memory sample. */
@Implements(HistoryFixture::class, isInAndroidSdk = false)
class SampleFixtureObserver {
    @RealObject private lateinit var actual: HistoryFixture

    @Implementation protected fun __constructor__(pages: List<List<HistoryEntry>>) {
        Shadow.invokeConstructor(HistoryFixture::class.java, actual, ClassParameter.from(List::class.java, pages))
        created = actual
    }

    companion object {
        var created: HistoryFixture? = null
    }
}

@RunWith(AndroidJUnit4::class)
@Config(shadows = [SampleFixtureObserver::class])
class HistoryRemovalFailureTest {
    @get:Rule val ui = createEmptyComposeRule()

    @Test fun competingSampleRemovalLeavesTheDisplayedDetailAndMakesNoRobotRequest() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val sends = CopyOnWriteArrayList<RobotCommand>()
        val robot = object : RobotTransport {
            override val robotState = MutableStateFlow(RobotState())
            override suspend fun sendCommand(command: RobotCommand): CommandResult {
                sends += command
                error("Unexpected command")
            }
        }
        SampleFixtureObserver.created = null
        app.replaceContainerForTesting(OfflineAppContainer(context = app, robotTransportOverride = robot))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                fun show(label: String) = ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
                val row = "Run A · 2026-01-01T10:00:00Z"
                show("View sample history").performClick()
                show(row).performClick()
                show("Remove sample run").performClick()
                ui.onNodeWithText("Remove").assertIsDisplayed()
                activity.onActivity {
                    val fixture = requireNotNull(SampleFixtureObserver.created)
                    val competitor = CleaningHistory("sample", fixture)
                    competitor.select("A")
                    competitor.requestRemoval()
                    assertTrue(competitor.confirmRemoval())
                    assertTrue(CleaningHistory("sample", fixture).rows.none { it.id == "A" })
                }
                ui.onNodeWithText("Remove").performClick()
                show("Removal failed. The run is still displayed.")
                show("Run A")
                show("Duration: 720 s")
                activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                show(row)
                assertEquals(emptyList<RobotCommand>(), sends.toList())
            }
        } finally {
            SampleFixtureObserver.created = null
            app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        }
    }
}
