package com.weback.robot.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.core.MonotonicClock
import com.weback.robot.testutils.TestDispatcherProvider
import com.weback.robot.ui.AcceptanceFixture
import com.weback.robot.ui.DashboardViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class DashboardCommandOutcomeScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cleanClickShowsAcceptanceThenUncertaintyAtDeadline() {
        val scheduler = TestCoroutineScheduler()
        val dispatcher = StandardTestDispatcher(scheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            val vm = DashboardViewModel(AcceptanceFixture(), TestDispatcherProvider(dispatcher),
                scope, MonotonicClock { scheduler.currentTime }, commandTimeoutMs = 100)
            compose.setContent { DashboardScreen(viewModel = vm) }
            compose.onNodeWithTag("btn_clean").performScrollTo().performClick()
            scheduler.runCurrent()
            val banner = compose.onNodeWithTag("command_status_banner")
            banner.performScrollTo().assertIsDisplayed()
                .assertTextContains("Transport accepted CLEAN (#1). Awaiting confirmation.")
            compose.onNodeWithTag("btn_clean").assertIsNotEnabled()
            scheduler.advanceTimeBy(100)
            scheduler.runCurrent()
            banner.performScrollTo().assertIsDisplayed()
                .assertTextContains("Outcome unknown for CLEAN (#1). Confirmation unavailable.")
        } finally {
            scope.cancel()
            scheduler.runCurrent()
        }
    }
}
