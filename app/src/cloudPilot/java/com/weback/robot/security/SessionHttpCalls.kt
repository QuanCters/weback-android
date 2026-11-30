package com.weback.robot.security

import java.io.IOException
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import okhttp3.Call
import okhttp3.Response

/** Binds calls to an account epoch independently of any pilot authorization ticket. */
internal class SessionHttpCalls(
    val registry: PilotActiveCallRegistry,
    private val epoch: Long,
    private val admitLogin: (suspend (() -> Boolean) -> Boolean)? = null
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<SessionHttpCalls>

    suspend fun register(call: Call): Boolean {
        val register = { registry.registerForGeneration(call, epoch) }
        return admitLogin?.invoke(register) ?: register()
    }
}

internal suspend inline fun <T> Call.useSessionResponse(read: (Response) -> T): T {
    val owner = currentCoroutineContext()[SessionHttpCalls] ?: return execute().use(read)
    if (!owner.register(this)) {
        throw IOException("Session ended before request")
    }
    try {
        return execute().use(read)
    } finally {
        owner.registry.unregister(this)
    }
}
