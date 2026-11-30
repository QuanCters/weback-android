package com.weback.robot.protocol.ws

import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.pilot.CleaningMetrics
import com.weback.robot.domain.pilot.PilotFieldObservation
import com.weback.robot.domain.pilot.ReceivedPilotField
import com.weback.robot.domain.pilot.PilotTelemetrySource
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SessionCredentials
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class OfflineTelemetryFields(
    val battery: Int? = null,
    val mode: RobotMode? = null,
    val error: Int? = null
)

/**
 * Deterministic in-process fixture WebSocket transport used by offline mode (`DefaultAppContainer`)
 * without live sockets or network permissions.
 */
class OfflineFixtureRealtimeTransport(
    private val clock: AuthMonotonicClock = AuthMonotonicClock { System.nanoTime() / 1_000_000L },
    private val emitPackagedPilotReport: Boolean = false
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
    private data class CleaningRun(
        val number: Long,
        val metrics: CleaningMetrics = CleaningMetrics(null, null, null),
        val receiptMs: Long? = null
    )

    // A selection change withdraws the visible readings. The run belongs to the device
    // until its credential epoch ends, even if the operator observes another device.
    private val cleaningRuns = mutableMapOf<Pair<String, String>, CleaningRun>()

    private fun publishRun(thingName: String, epoch: Long, run: CleaningRun) {
        val last = _pilotObservation.value ?: PilotFieldObservation(thingName, epoch, PilotTelemetrySource.OFFLINE_FIXTURE)
        _pilotObservation.value = last.copy(cleaning = run.metrics, cleaningReceiptMs = run.receiptMs)
    }

    private fun restoreCleaning(item: DeviceInventoryItem?, epoch: Long) {
        _pilotObservation.value = item?.takeIf { it.canObservePilotTelemetry && selectedEpoch == epoch }?.let { target ->
            cleaningRuns[target.thingName to target.subType]?.let { run ->
                PilotFieldObservation(target.thingName, epoch, PilotTelemetrySource.OFFLINE_FIXTURE,
                    cleaning = run.metrics, cleaningReceiptMs = run.receiptMs)
            }
        }
    }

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
            if (epoch != activeEpoch) cleaningRuns.clear()
            restoreCleaning(selectedDevice, epoch)
            if (epoch != selectedEpoch) selectedEpoch = null
            activeEpoch = epoch
            generation++
            // A connection-only delivery can identify its initial selection unambiguously.
            initialSelectionGeneration = selectionGeneration
            _connectionState.value = ConnectionState.Connected(epoch, generation)
            refreshFixtureMap()
            val item = selectedDevice
            if (emitPackagedPilotReport && item?.thingName == "offline_laser_01" && item.subType == "xs-x8-eu") {
                deliverFields(item.thingName, OfflineTelemetryFields(100, RobotMode.DOCK, 0),
                    epoch, generation, initialSelectionGeneration)
                val sample = FixtureCleaningReport.SAMPLE
                if ((item.thingName to item.subType) !in cleaningRuns && bindCleaningStart(item.thingName, epoch)(sample.run)) {
                    bindCleaningReport(item.thingName, epoch)(sample)
                }
            }
        }
    }

    override fun sendOutbound(payload: String, epoch: Long): Boolean = synchronized(lock) {
        !closed && epoch == activeEpoch && _connectionState.value is ConnectionState.Connected
    }

    override fun selectDevice(item: DeviceInventoryItem?, epoch: Long) {
        synchronized(lock) {
            if (closed) return
            if (activeEpoch != 0L && epoch < activeEpoch) return
            if (activeEpoch != epoch) {
                cleaningRuns.clear()
                activeEpoch = epoch
            }
            if (item?.thingName == selectedDevice?.thingName && item?.subType == selectedDevice?.subType) {
                restoreCleaning(item, epoch)
            } else {
                _pilotObservation.value = null
            }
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

    internal fun bindPilotTelemetry(thingName: String, epoch: Long): (OfflineTelemetryFields) -> Boolean =
        synchronized(lock) {
            val connection = generation
            val selection = selectionGeneration
            { fields -> synchronized(lock) { deliverFields(thingName, fields, epoch, connection, selection) } }
        }

    private fun <T> bindCleaningEvent(thingName: String, epoch: Long, apply: (T) -> Boolean): (T) -> Boolean =
        synchronized(lock) {
            val connection = generation
            val selection = selectionGeneration
            { event -> synchronized(lock) { ownsDelivery(thingName, epoch, connection, selection) && apply(event) } }
        }

    internal fun bindCleaningStart(thingName: String, epoch: Long): (Long) -> Boolean =
        bindCleaningEvent(thingName, epoch) { run ->
            val key = thingName to requireNotNull(selectedDevice).subType
            val previous = cleaningRuns[key]
            if (run <= 0 || previous != null && run < previous.number) return@bindCleaningEvent false
            val current = previous?.takeIf { it.number == run } ?: CleaningRun(run)
            cleaningRuns[key] = current
            publishRun(thingName, epoch, current)
            true
        }

    internal fun bindCleaningReport(thingName: String, epoch: Long): (FixtureCleaningReport) -> Boolean =
        bindCleaningEvent(thingName, epoch) { report ->
            val key = thingName to requireNotNull(selectedDevice).subType
            val run = cleaningRuns[key] ?: return@bindCleaningEvent false
            if (report.run != run.number) return@bindCleaningEvent false
            val metrics = report.metrics()
            val receipt = if (metrics.durationSeconds != null || metrics.squareMetres != null || metrics.progressPercent != null) {
                clock.elapsedRealtimeMs()
            } else null
            val current = run.copy(metrics = metrics, receiptMs = receipt)
            cleaningRuns[key] = current
            publishRun(thingName, epoch, current)
            true
        }

    private fun ownsDelivery(thingName: String, epoch: Long, gen: Long, selection: Long): Boolean {
        val connection = _connectionState.value as? ConnectionState.Connected ?: return false
        val item = selectedDevice ?: return false
        return connection.epoch == epoch && connection.generation == gen && selectedEpoch == epoch &&
            selectionGeneration == selection && item.thingName == thingName && item.canObservePilotTelemetry
    }

    private fun deliverTelemetry(
        thingName: String, reading: RobotState, epoch: Long, gen: Long, selection: Long
    ): Boolean {
        if (!ownsDelivery(thingName, epoch, gen, selection)) return false
        // RobotState is a full simulator snapshot. Its constructor defaults carry no receipt evidence.
        _robotState.value = reading
        return true
    }

    private fun deliverFields(
        thingName: String, fields: OfflineTelemetryFields, epoch: Long, gen: Long, selection: Long
    ): Boolean {
        if (!ownsDelivery(thingName, epoch, gen, selection)) return false
        val battery = fields.battery?.takeIf { it in 0..100 }
        if (battery == null && fields.mode == null && fields.error == null) return false
        val now = clock.elapsedRealtimeMs()
        val last = _pilotObservation.value ?: PilotFieldObservation(thingName, epoch, PilotTelemetrySource.OFFLINE_FIXTURE)
        _pilotObservation.value = last.copy(
            battery = battery?.let { ReceivedPilotField(it, now) } ?: last.battery,
            mode = fields.mode?.let { ReceivedPilotField(it, now) } ?: last.mode,
            error = fields.error?.let { ReceivedPilotField(it, now) } ?: last.error
        )
        val robot = _robotState.value
        _robotState.value = robot.copy(batteryPercentage = battery ?: robot.batteryPercentage,
            mode = fields.mode ?: robot.mode, errorCode = fields.error ?: robot.errorCode)
        return true
    }

    override fun invalidateForEpoch(expectedEpoch: Long, reason: ConnectivityError) {
        synchronized(lock) {
            if (closed || expectedEpoch != activeEpoch) return
            activeEpoch++
            generation++
            cleaningRuns.clear()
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
            cleaningRuns.clear()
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
            cleaningRuns.clear()
            _pilotObservation.value = null
            selectedDevice = null
            _fixtureMap.value = null
            _connectionState.value = ConnectionState.Closed
        }
    }
}
