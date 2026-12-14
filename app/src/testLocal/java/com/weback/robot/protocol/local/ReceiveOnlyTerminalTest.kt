package com.weback.robot.protocol.local

import com.weback.robot.app.local.LocalCodecErrorCode
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong

class ReceiveOnlyTerminalTest {
    @Test
    fun invalidChecksumClosesStreamWithoutSendingApplicationBytes() = verifySilentClose(
        LocalMapTerminalReason.CODEC_ERROR,
        LocalCodecErrorCode.INVALID_CHECKSUM
    ) { peer, _, _ ->
        peer.getOutputStream().write(HoslamTestFixtures.loadResourceBytes("bad_checksum.bin"))
    }

    @Test
    fun firstMapTimeoutClosesStreamWithoutSendingApplicationBytes() = verifySilentClose(
        LocalMapTerminalReason.FIRST_MAP_TIMEOUT,
        LocalCodecErrorCode.NONE
    ) { _, clock, repo ->
        clock.set(29_999L)
        repo.refreshClock()
        assertEquals(LocalMapConnectionState.WAITING_FOR_MAP, repo.state.value.connectionState)
        clock.set(30_000L)
        repo.refreshClock()
    }

    private fun verifySilentClose(
        reason: LocalMapTerminalReason,
        codec: LocalCodecErrorCode,
        trigger: (Socket, AtomicLong, LocalMapRepository) -> Unit
    ) = runBlocking {
        val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        val clock = AtomicLong()
        ServerSocket(0, 1, loopback).use { server ->
            server.soTimeout = 5_000
            val source = ReceiveOnlyTcpSource(
                targetHost = "10.0.0.42",
                socketOpener = { endpoint, timeout ->
                    val socket = Socket(Proxy.NO_PROXY)
                    try {
                        socket.connect(InetSocketAddress(loopback, server.localPort), timeout)
                    } catch (error: Throwable) {
                        socket.close()
                        throw error
                    }
                    LoopbackTestSocket(socket, endpoint.toSocketAddress())
                }
            )
            LocalMapRepository(source, clock = MonotonicClock { clock.get() }).use { repo ->
                repo.startLiveSession()
                server.accept().use { peer ->
                    peer.soTimeout = 2_000
                    withTimeout(5_000L) {
                        repo.state.first { it.connectionState == LocalMapConnectionState.WAITING_FOR_MAP }
                    }
                    trigger(peer, clock, repo)
                    val ended = withTimeout(5_000L) {
                        repo.state.first { it.connectionState == LocalMapConnectionState.ERROR }
                    }
                    assertEquals(reason, ended.terminalReason)
                    assertEquals(codec, ended.codecErrorCode)
                    assertEquals("Expected EOF before any application byte", -1, peer.getInputStream().read())
                }
            }
        }
    }
}
