package com.weback.robot.protocol.fixture

import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.protocol.ws.OfflineFixtureRealtimeTransport
import org.junit.Assert.*
import org.junit.Test

class ShadowContractFixtureTest {
    private val model = "shadow-training-v1"
    private val session = SessionCredentials("fixture", "", "", "", 60L, 0L)

    @Test fun flatRealtimeStateAndNestedTimerDesiredStateMatchIndependentLiterals() {
        val fixture = ShadowContractFixture()
        assertEquals("""{"topic_payload":{"state":{"fixture_colour":"amber"}}}""",
            fixture.preview(model, "fixture_colour", "amber", ShadowFixtureForm.REALTIME))
        assertEquals("""{"thing_shadow":{"state":{"desired":{"fixture_colour":"amber"}}}}""",
            fixture.preview(model, "fixture_colour", "amber", ShadowFixtureForm.TIMER))
        for (form in ShadowFixtureForm.entries) {
            assertNull(fixture.preview("unconfirmed", "fixture_colour", "amber", form))
            assertNull(fixture.preview(model, "working_status", "Clean", form))
            assertNull(fixture.preview(model, "fixture_colour", "other", form))
        }
    }

    @Test fun localQueueAcceptanceCanBeRejectedAndDoesNotCommitReportedState() {
        OfflineFixtureRealtimeTransport().use { peer ->
            val fixture = ShadowContractFixture()
            peer.connect(session, 7)
            val before = peer.robotState.value
            assertEquals(ShadowFixtureResult.Unsupported, fixture.queue(peer, 7, model, "unknown", "amber"))
            assertEquals(ShadowFixtureResult.TransportRejected, fixture.queue(peer, 6, model, "fixture_colour", "amber"))
            val queued = fixture.queue(peer, 7, model, "fixture_colour", "amber") as ShadowFixtureResult.Queued
            assertEquals(before, peer.robotState.value)
            assertNull(peer.pilotObservation.value)
            assertFalse(fixture.reject(queued.id + 1))
            assertEquals(queued, fixture.result)
            assertTrue(fixture.reject(queued.id))
            assertEquals(ShadowFixtureResult.UpdateRejected(queued.id), fixture.result)
            assertEquals(before, peer.robotState.value)
            assertNull(peer.pilotObservation.value)
            assertFalse(fixture.reject(queued.id))
        }
    }
}
