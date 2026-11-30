package com.weback.robot.protocol.ws

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.pilot.PilotFieldObservation
import com.weback.robot.domain.pilot.ReceivedPilotField
import com.weback.robot.domain.pilot.PilotTelemetrySource
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SessionCredentials
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Deterministic in-process fixture WebSocket transport used by offline mode (`DefaultAppContainer`)
 * without live sockets or network permissions.
 */
class OfflineFixtureRealtimeTransport(
    private val clock: AuthMonotonicClock = AuthMonotonicClock { System.nanoTime() / 1_000_000L }
) : RealtimeSessionTransport {

    private val lock = Any()
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected())
    override val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _robotState = MutableStateFlow(RobotState())
    override val robotState: StateFlow<RobotState> = _robotState.asStateFlow()

    private val _pilotObservation = MutableStateFlow<PilotFieldObservation?>(null)
    internal val pilotObservation = _pilotObservation.asStateFlow()

    private val _fixtureMap = MutableStateFlow<OfflineCloudMapFixture?>(null)
    internal val fixtureMap = _fixtureMap.asStateFlow()
    private var selectedEpoch: Long? = null

    private fun refreshFixtureMap() {
        val connection = _connectionState.value as? ConnectionState.Connected
        val item = selectedDevice
        _fixtureMap.value = if (connection != null && connection.epoch == selectedEpoch &&
            item?.subType == "xs-x8-eu" && item.canObservePilotTelemetry
        ) {
            OfflineCloudMapFixture.decode(OfflineCloudMapFixture.SAMPLE, item.thingName, connection.epoch, connection.generation)
        } else null
    }

    private var activeEpoch: Long = 0L
    private var generation: Long = 0L
    private var selectionGeneration: Long = 0L
    private var initialSelectionGeneration: Long = 0L
    private var closed: Boolean = false
    private var selectedDevice: DeviceInventoryItem? = null

    override fun connect(session: SessionCredentials, epoch: Long) {
        synchronized(lock) {
            if (closed || epoch < activeEpoch) return
            if (epoch != selectedEpoch) selectedEpoch = null
            activeEpoch = epoch
            _pilotObservation.value = null
            generation++
            // A connection-only delivery can identify its initial selection unambiguously.
            initialSelectionGeneration = selectionGeneration
            _connectionState.value = ConnectionState.Connected(epoch, generation)
            refreshFixtureMap()
        }
    }

    override fun sendOutbound(payload: String, epoch: Long): Boolean = synchronized(lock) {
        !closed && epoch == activeEpoch && _connectionState.value is ConnectionState.Connected
    }

    override fun selectDevice(item: DeviceInventoryItem?, epoch: Long) {
        synchronized(lock) {
            if (closed) return
            if (activeEpoch != 0L && epoch < activeEpoch) return
            if (activeEpoch == 0L || epoch > activeEpoch) {
                activeEpoch = epoch
            }
            _pilotObservation.value = null
            selectionGeneration++
            selectedDevice = item
            selectedEpoch = epoch
            refreshFixtureMap()
            _robotState.value = item?.initialState ?: RobotState()
        }
    }

    fun emitTelemetry(thingName: String, updatedState: RobotState, epoch: Long, gen: Long): Boolean =
        synchronized(lock) {
            deliverTelemetry(thingName, updatedState, epoch, gen, initialSelectionGeneration)
        }

    /** Capture the connection and selection together before queuing a synthetic reading. */
    internal fun bindTelemetry(thingName: String, epoch: Long): (RobotState) -> Boolean =
        synchronized(lock) {
            val connection = generation
            val selection = selectionGeneration
            { reading -> synchronized(lock) { deliverTelemetry(thingName, reading, epoch, connection, selection) } }
        }

    private fun deliverTelemetry(
        thingName: String, reading: RobotState, epoch: Long, gen: Long, selection: Long
    ): Boolean {
        val connection = _connectionState.value as? ConnectionState.Connected ?: return false
        if (connection.epoch != epoch || connection.generation != gen || selectedEpoch != epoch ||
            selectionGeneration != selection) return false
        val current = selectedDevice ?: return false
        if (!current.canObservePilotTelemetry || current.thingName != thingName) return false
        val now = clock.elapsedRealtimeMs()
        _pilotObservation.value = PilotFieldObservation(thingName, epoch, PilotTelemetrySource.OFFLINE_FIXTURE,
            reading.batteryPercentage.takeIf { it in 0..100 }?.let { ReceivedPilotField(it, now) } ?: _pilotObservation.value?.battery,
            ReceivedPilotField(reading.mode, now), ReceivedPilotField(reading.errorCode, now))
        _robotState.value = reading
        return true
    }

    override fun invalidateForEpoch(expectedEpoch: Long, reason: ConnectivityError) {
        synchronized(lock) {
            if (closed || expectedEpoch != activeEpoch) return
            activeEpoch++
            generation++
            _pilotObservation.value = null
            selectedDevice = null
            _fixtureMap.value = null
            _robotState.value = RobotState()
            _connectionState.value = ConnectionState.Disconnected(reason)
        }
    }

    fun forceInvalidate(reason: ConnectivityError, expectedEpoch: Long? = null) {
        synchronized(lock) {
            if (closed) return
            if (expectedEpoch != null && expectedEpoch != activeEpoch) return
            activeEpoch++
            generation++
            _pilotObservation.value = null
            selectedDevice = null
            _fixtureMap.value = null
            _robotState.value = RobotState()
            _connectionState.value = ConnectionState.Disconnected(reason)
        }
    }

    override fun currentGeneration(): Long = synchronized(lock) { generation }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            activeEpoch++
            generation++
            _pilotObservation.value = null
            selectedDevice = null
            _fixtureMap.value = null
            _connectionState.value = ConnectionState.Closed
        }
    }
}
