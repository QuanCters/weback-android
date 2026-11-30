package com.weback.robot.app.local

import com.weback.robot.core.MonotonicClock
import org.junit.Assert.assertEquals
import org.junit.Test

class ReplayPlaybackClockTest {
    @Test fun rep001_playbackAdvancesOnlyInRunningSegments() = ReplayClockFixture().use {
        it.connected()
        assertEquals(SessionClockDomain.SYNTHETIC_PLAYBACK, it.state.clockDomain)
        assertEquals(0L, it.state.sessionClockElapsedMs)
        it.refresh(5000)
        assertEquals(5000L, it.state.sessionClockElapsedMs)
        it.repo.pauseReplay()
        it.refresh(60000)
        assertEquals(5000L, it.state.sessionClockElapsedMs)
        it.repo.playOrResumeReplay()
        it.refresh(1000)
        assertEquals(6000L, it.state.sessionClockElapsedMs)
    }

    @Test fun rep044_backwardsSamplesCannotRewindOrDoubleCount() = ReplayClockFixture().use {
        it.mapped()
        it.refresh(5000)
        it.refresh(-3000)
        assertEquals(5000L, it.state.sessionClockElapsedMs)
        assertEquals(5000L, it.state.mapAgeMs)
        it.refresh(3001)
        assertEquals(5001L, it.state.sessionClockElapsedMs)
        assertEquals(5001L, it.state.mapAgeMs)
    }

    @Test fun subtractionAndAccumulationSaturate() {
        var sample = Long.MIN_VALUE
        val clock = ReplayPlaybackClock(MonotonicClock { sample })
        sample = Long.MAX_VALUE
        assertEquals(Long.MAX_VALUE, clock.elapsedMs())
        clock.freeze()
        sample = 0
        clock.resume()
        sample = 1
        assertEquals(Long.MAX_VALUE, clock.elapsedMs())
    }
}
