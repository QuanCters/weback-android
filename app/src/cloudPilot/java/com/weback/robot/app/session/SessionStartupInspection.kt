package com.weback.robot.app.session

import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.PersistedSessionRecord
import com.weback.robot.security.TokenClearResult
import com.weback.robot.security.TokenLoadResult
import com.weback.robot.security.TokenSaveResult
import com.weback.robot.security.TokenStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The two cloud coordinators in a process share storage but own separate sessions. */
internal class SessionStartupInspection(
    private val store: TokenStore,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher
) : TokenStore {
    private val writes = Mutex()
    private var needsCleanup = false
    private val inspected = scope.async(io) {
        try {
            when (store.load()) {
                TokenLoadResult.Empty -> null
                is TokenLoadResult.CorruptedOrInvalidated -> {
                    needsCleanup = true
                    AuthFailureReason.StorageFailure
                }
                is TokenLoadResult.Loaded -> {
                    val cleared = withContext(NonCancellable) { clearStore() }
                    if (cleared is TokenClearResult.Success) AuthFailureReason.TokenExpiredOrRevoked
                    else AuthFailureReason.StorageFailure
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            needsCleanup = true
            AuthFailureReason.StorageFailure
        }
    }

    fun observe(onInspection: (AuthFailureReason) -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { inspected.await()?.let(onInspection) }
    }

    suspend fun readyForSignIn(): Boolean {
        inspected.await()
        return writes.withLock { !needsCleanup || withContext(io) { clearStore() } is TokenClearResult.Success }
    }

    override suspend fun load(): TokenLoadResult {
        inspected.await()
        return writes.withLock { store.load() }
    }

    override suspend fun save(record: PersistedSessionRecord): TokenSaveResult {
        inspected.await()
        return writes.withLock {
            if (needsCleanup) TokenSaveResult.Failure("STARTUP_STORAGE_UNRESOLVED") else store.save(record)
        }
    }

    override suspend fun clear(): TokenClearResult {
        inspected.await()
        return writes.withLock { clearStore() }
    }

    private suspend fun clearStore(): TokenClearResult {
        val result = try {
            store.clear()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            TokenClearResult.Failure("SESSION_STORAGE_CLEAR_FAILED")
        }
        needsCleanup = result is TokenClearResult.Failure
        return result
    }
}
