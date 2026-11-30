package com.weback.robot.app.local

import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import org.junit.Assert.*
import org.junit.Test

class ReplayClockBoundaryTest {
    private fun live() = ReplayClockFixture(LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY)

    @Test fun rep027e_liveMapRemainsFreshAtExactEquality() = live().use {
        it.mapped()
        it.repo.pauseReplay()
        assertEquals(SessionClockDomain.LIVE_MONOTONIC, it.state.clockDomain)
        assertEquals(SyntheticReplayPlaybackState.IDLE, it.state.replayState)
        it.refresh(9999)
        assertTrue(it.state.isLive)
        it.refresh(1)
        assertTrue(it.state.isLive)
        it.refresh(1)
        assertEquals(LocalMapConnectionState.STALE, it.state.connectionState)
    }

    @Test fun rep033_liveRejectsPauseWithEveryDeadlineArmed() {
        fun boundary(duration: Long, reason: LocalMapTerminalReason, arrange: ReplayClockFixture.() -> Unit) {
            live().use {
                it.arrange()
                it.repo.pauseReplay()
                assertEquals(SyntheticReplayPlaybackState.IDLE, it.state.replayState)
                it.refresh(duration - 1)
                assertEquals(LocalMapTerminalReason.NONE, it.state.terminalReason)
                it.refresh(1)
                assertEquals(reason, it.state.terminalReason)
            }
        }
        boundary(5000, LocalMapTerminalReason.CONNECT_TIMEOUT) {}
        boundary(30000, LocalMapTerminalReason.FIRST_MAP_TIMEOUT) { connected() }
        boundary(15000, LocalMapTerminalReason.IN_FRAME_TIMEOUT) { mapped(); bytes(frame.copyOf(1)) }
        boundary(180000, LocalMapTerminalReason.SESSION_LIMIT_REACHED) { mapped() }
    }

    @Test fun rep041_firstMapWinsTieWithPartialFrame() = live().use {
        it.connected()
        it.advance(15000)
        it.bytes(it.frame.copyOf(1))
        it.refresh(15000)
        assertEquals(LocalMapTerminalReason.FIRST_MAP_TIMEOUT, it.state.terminalReason)
    }
}
