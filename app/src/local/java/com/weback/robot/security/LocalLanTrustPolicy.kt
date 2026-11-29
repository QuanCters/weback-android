package com.weback.robot.security

import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketAddress

/**
 * Fail-closed local LAN endpoint trust policy (`LOC-001` `design.md` §4, `AC-506.2`, `AC-507.2`).
 *
 * Accepts strictly canonical dotted-decimal literal RFC1918 IPv4 addresses with last octet in
 * `1..254` on fixed TCP port `9999`, performs zero DNS resolution, and verifies the post-connect
 * remote TCP peer address byte-for-byte against the validated target.
 */
class LocalLanTrustPolicy(
    private val requiredPort: Int = DEFAULT_PORT
) {

    class ValidatedEndpoint internal constructor(
        val literalIp: String,
        val port: Int,
        private val ipv4Bytes: ByteArray
    ) {
        fun copyAddressBytes(): ByteArray = ipv4Bytes.copyOf()

        fun toInetAddress(): InetAddress = InetAddress.getByAddress(ipv4Bytes)

        fun toSocketAddress(): InetSocketAddress = InetSocketAddress(toInetAddress(), port)

        override fun equals(other: Any?): Boolean =
            this === other ||
                (other is ValidatedEndpoint &&
                    literalIp == other.literalIp &&
                    port == other.port &&
                    ipv4Bytes.contentEquals(other.ipv4Bytes))

        override fun hashCode(): Int {
            var result = literalIp.hashCode()
            result = 31 * result + port
            result = 31 * result + ipv4Bytes.contentHashCode()
            return result
        }

        override fun toString(): String = "ValidatedEndpoint(redactedIpv4, port=$port)"
    }

    enum class RejectionReason {
        EMPTY_INPUT,
        WHITESPACE_NOT_ALLOWED,
        INVALID_PORT,
        URI_OR_USERINFO_FORBIDDEN,
        IPV6_OR_MAPPED_FORBIDDEN,
        NON_CANONICAL_IPV4,
        NON_RFC1918_OR_RESTRICTED,
        BROADCAST_OR_NETWORK_LAST_OCTET
    }

    sealed interface ValidationResult {
        data class Accepted(val endpoint: ValidatedEndpoint) : ValidationResult
        data class Rejected(val reason: RejectionReason) : ValidationResult
    }

    fun validate(hostInput: String, port: Int = requiredPort): ValidationResult {
        if (hostInput.isEmpty()) {
            return ValidationResult.Rejected(RejectionReason.EMPTY_INPUT)
        }
        if (hostInput.any { it.isWhitespace() }) {
            return ValidationResult.Rejected(RejectionReason.WHITESPACE_NOT_ALLOWED)
        }
        if (port != requiredPort || requiredPort <= 0) {
            return ValidationResult.Rejected(RejectionReason.INVALID_PORT)
        }
        if (hostInput.contains("://") ||
            hostInput.contains('@') ||
            hostInput.contains('/') ||
            hostInput.contains('?') ||
            hostInput.contains('#')
        ) {
            return ValidationResult.Rejected(RejectionReason.URI_OR_USERINFO_FORBIDDEN)
        }
        val colonCount = hostInput.count { it == ':' }
        if (hostInput.startsWith('[') || hostInput.endsWith(']') || colonCount >= 2) {
            return ValidationResult.Rejected(RejectionReason.IPV6_OR_MAPPED_FORBIDDEN)
        }
        if (colonCount == 1) {
            return ValidationResult.Rejected(RejectionReason.URI_OR_USERINFO_FORBIDDEN)
        }
        if (!CANONICAL_IPV4_REGEX.matches(hostInput)) {
            return ValidationResult.Rejected(RejectionReason.NON_CANONICAL_IPV4)
        }

        val parts = hostInput.split('.')
        if (parts.size != 4) {
            return ValidationResult.Rejected(RejectionReason.NON_CANONICAL_IPV4)
        }
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val parsed = parts[i].toIntOrNull()
            if (parsed == null || parsed !in 0..255) {
                return ValidationResult.Rejected(RejectionReason.NON_CANONICAL_IPV4)
            }
            octets[i] = parsed
        }

        val a = octets[0]
        val b = octets[1]
        val c = octets[2]
        val d = octets[3]

        val isRfc1918 = (a == 10) ||
            (a == 172 && b in 16..31) ||
            (a == 192 && b == 168)
        if (!isRfc1918) {
            return ValidationResult.Rejected(RejectionReason.NON_RFC1918_OR_RESTRICTED)
        }
        if (d !in 1..254) {
            return ValidationResult.Rejected(RejectionReason.BROADCAST_OR_NETWORK_LAST_OCTET)
        }

        val endpoint = ValidatedEndpoint(
            literalIp = hostInput,
            port = port,
            ipv4Bytes = byteArrayOf(a.toByte(), b.toByte(), c.toByte(), d.toByte())
        )
        return ValidationResult.Accepted(endpoint)
    }

    fun verifyConnectedPeer(expected: ValidatedEndpoint, remoteAddress: SocketAddress?): Boolean {
        val inetSocket = remoteAddress as? InetSocketAddress ?: return false
        if (inetSocket.isUnresolved) return false
        if (inetSocket.port != expected.port || inetSocket.port != requiredPort) return false
        val inet4 = inetSocket.address as? Inet4Address ?: return false
        return inet4.address.contentEquals(expected.copyAddressBytes())
    }

    companion object {
        const val DEFAULT_PORT: Int = 9999
        const val CONNECT_TIMEOUT_MS: Int = 5_000
        private val CANONICAL_IPV4_REGEX = Regex("""^(0|[1-9][0-9]{0,2})(\.(0|[1-9][0-9]{0,2})){3}$""")
    }
}
