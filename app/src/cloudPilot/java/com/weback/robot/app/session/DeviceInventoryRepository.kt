package com.weback.robot.app.session

import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.model.SessionState
import com.weback.robot.protocol.inventory.DeviceInventoryGateway
import com.weback.robot.protocol.inventory.InventoryFetchResult
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Owns session-scoped inventory cache and selected device identity (`SEC-304`, `IC-302`).
 * Automatically wipes cached inventory and device selection on any `sessionEpoch` change.
 */
class DeviceInventoryRepository(
    private val sessionCoordinator: SessionCoordinator,
    private val inventoryGateway: DeviceInventoryGateway
) {
    private val lock = Any()

    private val _inventoryState = MutableStateFlow<InventoryState>(InventoryState.Idle)
    val inventoryState: StateFlow<InventoryState> = _inventoryState.asStateFlow()

    private val _selectedDevice = MutableStateFlow<DeviceInventoryItem?>(null)
    val selectedDevice: StateFlow<DeviceInventoryItem?> = _selectedDevice.asStateFlow()

    private var refreshGeneration = 0L
    private var boundEpoch: Long = sessionCoordinator.currentEpoch()
    private var acceptedLocalSelectionReceipt: AcceptedLocalSelectionReceipt? = null

    /** Opaque identity only: constructing or retaining a key grants no selection authority. */
    internal class LocalSelectionReceiptKey internal constructor()

    private class AcceptedLocalSelectionReceipt(
        val key: LocalSelectionReceiptKey,
        val repository: DeviceInventoryRepository,
        val epoch: Long,
        val generation: Long,
        val state: InventoryState.Loaded,
        val items: List<DeviceInventoryItem>
    )

    init {
        sessionCoordinator.registerOnEpochAdvanced { newEpoch ->
            synchronized(lock) {
                if (newEpoch > boundEpoch) {
                    boundEpoch = newEpoch
                    acceptedLocalSelectionReceipt = null
                    _inventoryState.value = InventoryState.Idle
                    _selectedDevice.value = null
                }
            }
        }
    }

    internal class RefreshResult(
        val state: InventoryState,
        val accepted: InventoryFetchResult.Success? = null,
        val localSelectionReceipt: LocalSelectionReceiptKey? = null
    )

    suspend fun refreshInventory(): InventoryState = refreshWithReceipt().state

    internal suspend fun refreshWithReceipt(): RefreshResult {
        // A new attempt supersedes selection trust even if authorization or the fetch fails.
        val generation = synchronized(lock) {
            acceptedLocalSelectionReceipt = null
            ++refreshGeneration
        }
        val authorized = sessionCoordinator.authorizeActiveSessionForSend()
            ?: run {
                val active = sessionCoordinator.sessionState.value
                val epoch = sessionCoordinator.currentEpoch()
                val errState = InventoryState.Error(ConnectivityError.Unauthenticated, epoch)
                if (active is SessionState.Authenticated) {
                    sessionCoordinator.invalidateForEpoch(active.epoch, com.weback.robot.domain.model.AuthFailureReason.TokenExpiredOrRevoked)
                }
                return RefreshResult(errState)
            }

        val capturedEpoch = authorized.epoch
        synchronized(lock) {
            if (sessionCoordinator.currentEpoch() != capturedEpoch) {
                // Epoch notification may not have cleared the revoked cache yet.
                return RefreshResult(InventoryState.Idle)
            }
            if (generation != refreshGeneration) {
                return RefreshResult(_inventoryState.value)
            }
            boundEpoch = capturedEpoch
            if (_inventoryState.value !is InventoryState.Loaded) {
                _inventoryState.value = InventoryState.Loading
            }
        }

        val fetchResult = withContext(sessionCoordinator.callsForEpoch(capturedEpoch)) {
            inventoryGateway.fetchThings(authorized.session)
        }
        return when (fetchResult) {
            is InventoryFetchResult.Success -> synchronized(lock) {
                if (sessionCoordinator.currentEpoch() != capturedEpoch) {
                    return@synchronized RefreshResult(InventoryState.Idle)
                }
                if (generation != refreshGeneration) {
                    return@synchronized RefreshResult(_inventoryState.value)
                }
                val newState = if (fetchResult.items.isEmpty()) {
                    InventoryState.Empty
                } else {
                    InventoryState.Loaded(fetchResult.items, capturedEpoch)
                }
                _selectedDevice.value = _selectedDevice.value?.let { selected ->
                    fetchResult.items.singleOrNull { it.thingName == selected.thingName }
                }
                _inventoryState.value = newState
                // StateFlow may retain the previous object when the new rows compare equal.
                // Receipt identity still advances; cache equality must not reject the new key.
                val publishedState = _inventoryState.value
                val receipt = if (newState is InventoryState.Loaded && publishedState is InventoryState.Loaded &&
                    publishedState.epoch == capturedEpoch && generation == refreshGeneration
                ) {
                    val candidate = AcceptedLocalSelectionReceipt(
                        key = LocalSelectionReceiptKey(),
                        repository = this,
                        epoch = capturedEpoch,
                        generation = generation,
                        state = publishedState,
                        // Keep the accepted rows private from gateway/result/cache list aliases.
                        items = fetchResult.items.toList()
                    )
                    sessionCoordinator.withCurrentSelectionSession(capturedEpoch) {
                        acceptedLocalSelectionReceipt = candidate
                        candidate.key
                    }
                } else {
                    null
                }
                RefreshResult(newState, fetchResult, receipt)
            }
            is InventoryFetchResult.Failure -> {
                if (fetchResult.error == ConnectivityError.TokenExpired ||
                    fetchResult.error == ConnectivityError.AuthorizationDenied
                ) {
                    sessionCoordinator.invalidateForEpoch(
                        capturedEpoch,
                        com.weback.robot.domain.model.AuthFailureReason.TokenExpiredOrRevoked
                    )
                }
                synchronized(lock) {
                    if (sessionCoordinator.currentEpoch() != capturedEpoch) {
                        return@synchronized RefreshResult(InventoryState.Idle)
                    }
                    if (generation != refreshGeneration) {
                        return@synchronized RefreshResult(_inventoryState.value)
                    }
                    val errState = InventoryState.Error(fetchResult.error, capturedEpoch)
                    val existingLoaded = _inventoryState.value as? InventoryState.Loaded
                    if (existingLoaded == null || existingLoaded.epoch != capturedEpoch) {
                        _inventoryState.value = errState
                    }
                    RefreshResult(errState)
                }
            }
        }
    }

    /**
     * Validates a current accepted refresh for the fixed internal local-selection continuation.
     * The selector comes from the current gate-guarded context and is not itself authority.
     * Lock order is controller -> gate -> repository -> session; the session remains pinned
     * through the continuation, whose innermost body checks both lifetimes before committing.
     * No I/O, Settings access, suspension, storage, transport, waits, arbitrary callbacks or
     * observable publication is permitted in the continuation. Generic selection is not used.
     */
    internal fun <R : Any> withCurrentLocalSelectionReceipt(
        key: LocalSelectionReceiptKey,
        expectedTargetThingName: String,
        use: (DeviceInventoryItem) -> R?
    ): R? = synchronized(lock) {
        val receipt = acceptedLocalSelectionReceipt ?: return@synchronized null
        if (receipt.repository !== this || receipt.key !== key ||
            receipt.epoch != boundEpoch || receipt.generation != refreshGeneration ||
            _inventoryState.value !== receipt.state || expectedTargetThingName.isBlank()
        ) return@synchronized null
        val target = receipt.items.singleOrNull { it.thingName == expectedTargetThingName }
            ?: return@synchronized null
        sessionCoordinator.withCurrentSelectionSession(receipt.epoch) {
            use(target)
        }
    }

    fun selectDevice(thingName: String, expectedEpoch: Long): DeviceInventoryItem? {
        synchronized(lock) {
            if (sessionCoordinator.currentEpoch() != expectedEpoch) return null
            val loaded = _inventoryState.value as? InventoryState.Loaded ?: return null
            if (loaded.epoch != expectedEpoch) return null
            val found = loaded.items.singleOrNull { it.thingName == thingName } ?: return null
            _selectedDevice.value = found
            return found
        }
    }
}
