package com.weback.robot.security

import org.junit.Assert.assertEquals
import org.junit.Test

/** Independent regression: the approved OBS feature identity survives its squash landing. */
class HistoricalSliceWitnessTest {
    @Test fun squashHistoricalObsLookupUsesTheApprovedFeatureTip() {
        assertEquals("a02bd9ecbc91200d602a2754d0ec4a416aa1e5a0",
            ObsSlice.landingParent("8cbb918fb574cdd4d776bacde550892a97abb4c0",
                "d36d21f9d703a421746ae43707e79d5675667d35"))
    }
}
