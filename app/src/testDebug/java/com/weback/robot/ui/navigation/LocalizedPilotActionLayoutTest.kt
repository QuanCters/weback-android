package com.weback.robot.ui.navigation

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Original 18 identities and all 22 predicates; shared correct state-bound transaction equipment. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalizedPilotActionLayoutTest(private val scale: Float) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "scale={0}")
        fun scales() = listOf(arrayOf(1f), arrayOf(1.5f), arrayOf(2f))
    }
    @get:Rule val ui = createEmptyComposeRule()

    @Test @Config(qualifiers = "en-w320dp-h640dp-port-mdpi") fun portrait320() = exercise("portrait320")
    @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun portrait360() = exercise("portrait360")
    @Test @Config(qualifiers = "en-w412dp-h915dp-port-mdpi") fun portrait412() = exercise("portrait412")
    @Test @Config(qualifiers = "en-w640dp-h320dp-land-mdpi") fun landscape320() = exercise("landscape320")
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun landscape360() = exercise("landscape360")
    @Test @Config(qualifiers = "en-w915dp-h412dp-land-mdpi") fun landscape412() = exercise("landscape412")

    private fun exercise(method: String) = DeterministicLayoutFixture(
        ui, scale, CleanupOrder.A_BEFORE_TARGET,
        "com.weback.robot.ui.navigation.LocalizedPilotActionLayoutTest#$method[scale=${scaleLabel(scale)}]"
    ).execute()
}
