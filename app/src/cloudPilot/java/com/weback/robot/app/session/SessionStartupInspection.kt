package com.weback.robot.app.session

import com.weback.robot.domain.model.AuthFailureReason
import com.weback.robot.domain.model.PersistedSessionRecord
import com.weback.robot.security.LoginCallAdmission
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
    private val submissionLock = Any()
    private var latestSubmission = 0L
    private var recordOwner: Any? = null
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

    fun observe(onInspection: (AuthFailureReason) -> Unit) =
        scope.async(start = CoroutineStart.UNDISPATCHED) { inspected.await()?.also(onInspection) }

    suspend fun retryCleanup(): Boolean = writes.withLock {
        !needsCleanup || withContext(io) { clearStore() } is TokenClearResult.Success
    }

    suspend fun admitLoginCall(register: () -> Boolean): LoginCallAdmission = writes.withLock {
        when {
            needsCleanup -> LoginCallAdmission.CLEANUP_REQUIRED
            register() -> LoginCallAdmission.REGISTERED
            else -> LoginCallAdmission.EPOCH_REVOKED
        }
    }

    fun nextSubmission() = synchronized(submissionLock) { ++latestSubmission }

    fun <T> withCurrentSubmission(submission: Long, action: () -> T): T? =
        synchronized(submissionLock) {
            if (submission == latestSubmission) action() else null
        }

    // The TokenStore interface uses its own identity. Each coordinator supplies a private identity.
    override suspend fun load() = loadFor(this)
    override suspend fun save(record: PersistedSessionRecord) =
        saveFor(this, nextSubmission(), record) ?: TokenSaveResult.Failure("SESSION_SUPERSEDED")
    override suspend fun clear() = clearFor(this)

    suspend fun loadFor(owner: Any): TokenLoadResult {
        inspected.await()
        return writes.withLock {
            if (recordOwner != null && recordOwner !== owner) TokenLoadResult.Empty else store.load()
        }
    }

    // A superseded submission never reaches the store and has no storage result.
    suspend fun saveFor(owner: Any, submission: Long, record: PersistedSessionRecord): TokenSaveResult? {
        inspected.await()
        return writes.withLock {
            if (needsCleanup) return@withLock TokenSaveResult.Failure("SESSION_STORAGE_UNRESOLVED")
            if (withCurrentSubmission(submission) { true } != true) return@withLock null
            val result = store.save(record)
            if (result is TokenSaveResult.Success) {
                recordOwner = owner
            }
            result
        }
    }

    suspend fun clearFor(owner: Any): TokenClearResult {
        inspected.await()
        return writes.withLock {
            if (recordOwner != null && recordOwner !== owner) TokenClearResult.Success else clearStore()
        }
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
        if (result is TokenClearResult.Success) recordOwner = null
        return result
    }
}
