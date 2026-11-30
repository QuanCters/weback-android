package com.weback.robot.protocol.inventory

import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.SessionCredentials

sealed interface InventoryFetchResult {
    data class Success(
        val items: List<DeviceInventoryItem>,
        val receivedAtElapsedMs: Long? = null
    ) : InventoryFetchResult {
        override fun toString(): String = "Success(itemCount=${items.size})"
    }
    data class Failure(val error: ConnectivityError) : InventoryFetchResult
}

interface DeviceInventoryGateway {
    suspend fun fetchThings(session: SessionCredentials): InventoryFetchResult
}
