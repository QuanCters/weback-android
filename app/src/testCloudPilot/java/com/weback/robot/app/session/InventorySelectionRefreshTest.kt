package com.weback.robot.app.session

import com.weback.robot.core.BootSessionTimeProvider
import com.weback.robot.core.BootTimeSnapshot
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.*
import com.weback.robot.protocol.auth.AuthGateway
import com.weback.robot.protocol.inventory.DeviceInventoryGateway
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.security.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** WB-001-DEF-01: a completed inventory refresh is authoritative for the current selection. */
class InventorySelectionRefreshTest {
    private val first = item("first", "rapido-r8s")
    private val second = item("second", "xs-x8")

    private fun item(id: String, model: String) = DeviceInventoryItem(
        id, model, "Fixture", false, capability = DeviceCapabilityClassifier.classify(model)
    )

    private suspend fun repository(fetch: suspend () -> List<DeviceInventoryItem>): Pair<DeviceInventoryRepository, Long> {
        val auth = object : AuthGateway {
            override suspend fun signIn(credentials: AuthCredentials) = AuthResult.Success(
                SessionCredentials("fixture", "https://api.invalid", "wss://read.invalid", "us", 3600, 1000)
            )
        }
        val store = object : TokenStore {
            override suspend fun load() = TokenLoadResult.Empty
            override suspend fun save(record: PersistedSessionRecord) = TokenSaveResult.Success
            override suspend fun clear() = TokenClearResult.Success
        }
        val coordinator = SessionCoordinator(auth, store, BootSessionTimeProvider { BootTimeSnapshot("fixture", 1000, 10000) })
        val gateway = object : DeviceInventoryGateway {
            override suspend fun fetchThings(session: SessionCredentials) = InventoryFetchResult.Success(fetch())
        }
        coordinator.signIn(AuthCredentials("+1", "fixture", charArrayOf('x')))
        return DeviceInventoryRepository(coordinator, gateway) to coordinator.currentEpoch()
    }

    @Test fun replacedModelAndRemovedSelectionCannotKeepOldCapabilities() = runTest {
        var items = listOf(first, second)
        val (repo, epoch) = repository { items }
        repo.refreshInventory()
        assertEquals(first, repo.selectDevice("first", epoch))
        assertEquals(second, repo.selectDevice("second", epoch))
        items = listOf(item("second", "plug01-br"))
        repo.refreshInventory()
        assertEquals(DeviceCapabilityCategory.PERIPHERAL, repo.selectedDevice.value?.capability?.category)
        items = emptyList()
        repo.refreshInventory()
        assertNull(repo.selectedDevice.value)
    }

    @Test fun ambiguousInventoryCannotRetainOrReselectEitherRow() = runTest {
        var items = listOf(first)
        val (repo, epoch) = repository { items }
        repo.refreshInventory()
        assertEquals(first, repo.selectDevice("first", epoch))
        items = listOf(first, item("first", "plug01-br"))
        repo.refreshInventory()
        assertNull(repo.selectedDevice.value)
        assertNull(repo.selectDevice("first", epoch))
    }

    @Test fun supersededFetchCannotReturnAnotherCallsAcceptedRows() = runTest {
        val olderRows = CompletableDeferred<List<DeviceInventoryItem>>()
        var calls = 0
        val (repo, _) = repository {
            if (++calls == 1) olderRows.await() else listOf(second)
        }
        val older = async(start = CoroutineStart.UNDISPATCHED) { repo.refreshWithReceipt() }

        assertEquals(listOf(second), repo.refreshWithReceipt().accepted?.items)
        olderRows.complete(listOf(first))
        assertNull(older.await().accepted)
        assertEquals(listOf(second), (repo.inventoryState.value as InventoryState.Loaded).items)
    }

    @Test fun olderRefreshCannotRestoreRemovedModel() = runTest {
        val pending = CompletableDeferred<List<DeviceInventoryItem>>()
        var call = 0
        val (repo, epoch) = repository {
            when (++call) {
                1 -> listOf(first)
                2 -> pending.await()
                else -> emptyList()
            }
        }
        repo.refreshInventory()
        assertEquals(first, repo.selectDevice("first", epoch))
        val old = async(start = CoroutineStart.UNDISPATCHED) { repo.refreshInventory() }
        repo.refreshInventory()
        pending.complete(listOf(first))
        old.await()
        assertEquals(InventoryState.Empty, repo.inventoryState.value)
        assertNull(repo.selectDevice("first", epoch))
        assertNull(repo.selectedDevice.value)
    }
}
