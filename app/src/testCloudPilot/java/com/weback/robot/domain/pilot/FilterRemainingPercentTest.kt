package com.weback.robot.domain.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilterRemainingPercentTest {
    @Test fun preservesBothEndpoints() {
        assertEquals(0, FilterRemainingPercent.fromFixture(0, "percent")?.value)
        assertEquals(100, FilterRemainingPercent.fromFixture(100, "percent")?.value)
    }

    @Test fun rejectsInvalidOrUnspecifiedReadings() {
        assertNull(FilterRemainingPercent.fromFixture(null, "percent"))
        assertNull(FilterRemainingPercent.fromFixture(-1, "percent"))
        assertNull(FilterRemainingPercent.fromFixture(101, "percent"))
        assertNull(FilterRemainingPercent.fromFixture(75, null))
        assertNull(FilterRemainingPercent.fromFixture(75, "hours"))
    }
}
