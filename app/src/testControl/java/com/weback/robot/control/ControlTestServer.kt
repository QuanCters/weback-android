package com.weback.robot.control

import com.weback.robot.domain.pilot.PilotEndpointConfig
import com.weback.robot.security.AuthorizedPilotEndpointTrustPolicy
import com.weback.robot.security.PilotClientFactory
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownHostException
import java.security.KeyStore
import java.util.concurrent.TimeUnit.SECONDS
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.CompletableDeferred
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString
import org.junit.rules.TemporaryFolder

private const val KEY_PASSWORD = "test-only"

private fun TemporaryFolder.loopbackKeys(): KeyStore {
    val store = root.resolve("loopback.p12")
    val process = ProcessBuilder(
        "keytool", "-genkeypair", "-alias", "loopback", "-keyalg", "RSA", "-keysize", "2048",
        "-validity", "1", "-keystore", store.absolutePath, "-storetype", "PKCS12",
        "-storepass", KEY_PASSWORD, "-keypass", KEY_PASSWORD, "-dname", "CN=127.0.0.1", "-ext", "SAN=IP:127.0.0.1"
    ).redirectErrorStream(true).start()
    try {
        check(process.waitFor(15, SECONDS)) { "Loopback certificate generation timed out" }
        val output = process.inputStream.bufferedReader().use { it.readText() }
        check(process.exitValue() == 0) { output }
    } finally {
        if (process.isAlive) process.destroyForcibly().waitFor(2, SECONDS)
    }
    return KeyStore.getInstance("PKCS12").apply {
        store.inputStream().use { load(it, KEY_PASSWORD.toCharArray()) }
    }
}

internal fun TemporaryFolder.startSecureServer(
    server: MockWebServer,
    authUrl: String = "https://user.grit-cloud.com/prod/oauth",
    apiUrl: String = "https://example.invalid/api",
    socketUrl: String = "https://example.invalid/ws"
): OkHttpClient {
    val keys = loopbackKeys()
    val km = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    km.init(keys, KEY_PASSWORD.toCharArray())
    val serverTls = SSLContext.getInstance("TLS").apply { init(km.keyManagers, null, null) }
    server.useHttps(serverTls.socketFactory, false)
    server.protocols = listOf(Protocol.HTTP_1_1)
    val loopback = InetAddress.getByName("127.0.0.1")
    server.start(loopback, 0)

    val trust = KeyStore.getInstance("PKCS12").apply {
        load(null, null)
        setCertificateEntry("loopback", keys.getCertificate("loopback"))
    }
    val tm = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(trust) }
    val clientTls = SSLContext.getInstance("TLS").apply { init(null, tm.trustManagers, null) }
    val origin = "https://127.0.0.1:${server.port}"
    val policy = AuthorizedPilotEndpointTrustPolicy(
        PilotEndpointConfig(approvedAuthOrigin = origin), allowedAuthOrigins = setOf(origin),
        allowLoopbackForHermeticTests = true
    )
    val dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (hostname != "127.0.0.1") throw UnknownHostException("Unexpected host")
            return listOf(loopback)
        }
    }
    return PilotClientFactory.buildPilotOkHttpClient(policy, dns).newBuilder()
        .sslSocketFactory(clientTls.socketFactory, tm.trustManagers.single() as X509TrustManager)
        .addInterceptor { chain ->
            val request = chain.request()
            when (request.url.toString()) {
                authUrl, apiUrl, socketUrl ->
                    chain.proceed(request.newBuilder().url(origin + request.url.encodedPath).build())
                else -> throw IOException("Unexpected Control destination")
            }
        }.build()
}

internal class FrameCapture(private val mode: String) : WebSocketListener() {
    val received = CompletableDeferred<List<String>>()
    private val frames = mutableListOf<String>()

    override fun onOpen(webSocket: WebSocket, response: Response) {
        webSocket.send("""{"notify_info":"thing_status_update","thing_name":"rapido-r8s-unit001","thing_status":{
            "connected":true,"working_status":"$mode","battery_level":85,
            "vendor_firmware_version":"1.2.3","error_info":"NoError"}}""")
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        frames += text
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        received.completeExceptionally(AssertionError("Unexpected binary command"))
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        received.complete(frames.toList())
        webSocket.close(code, reason)
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        received.completeExceptionally(t)
    }
}
