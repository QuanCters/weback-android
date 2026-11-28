package com.weback.robot.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress

class LocalLanTrustPolicyTest {

    private val policy = LocalLanTrustPolicy()

    @Test
    fun acceptsCanonicalRfc1918LiteralIpv4WithLastOctet1To254OnPort9999() {
        data class ValidCase(val host: String, val expectedBytes: ByteArray)

        val validCases = listOf(
            ValidCase("10.0.0.1", byteArrayOf(10, 0, 0, 1)),
            ValidCase("10.255.255.254", byteArrayOf(10, 255.toByte(), 255.toByte(), 254.toByte())),
            ValidCase("172.16.0.1", byteArrayOf(172.toByte(), 16, 0, 1)),
            ValidCase("172.31.255.254", byteArrayOf(172.toByte(), 31, 255.toByte(), 254.toByte())),
            ValidCase("192.168.0.1", byteArrayOf(192.toByte(), 168.toByte(), 0, 1)),
            ValidCase("192.168.10.20", byteArrayOf(192.toByte(), 168.toByte(), 10, 20)),
            ValidCase("192.168.255.254", byteArrayOf(192.toByte(), 168.toByte(), 255.toByte(), 254.toByte()))
        )

        validCases.forEach { tc ->
            val result = policy.validate(tc.host, 9999)
            assertTrue("Expected Accepted for ${tc.host}:9999, got $result", result is LocalLanTrustPolicy.ValidationResult.Accepted)
            val endpoint = (result as LocalLanTrustPolicy.ValidationResult.Accepted).endpoint
            assertEquals(tc.host, endpoint.literalIp)
            assertEquals(9999, endpoint.port)
            assertArrayEquals(tc.expectedBytes, endpoint.copyAddressBytes())

            val inetAddr = endpoint.toInetAddress()
            assertTrue(inetAddr is Inet4Address)
            assertArrayEquals(tc.expectedBytes, inetAddr.address)
            assertEquals(tc.host, inetAddr.hostAddress)
            assertFalse(
                "ValidatedEndpoint.toString() must redact raw literal IP",
                endpoint.toString().contains(tc.host)
            )
        }
    }

    @Test
    fun rejectsHostnamesIpv6PublicLoopbackLinkLocalCgnatMulticastBroadcastLastOctetZeroOr255AlternateEncodingsWhitespaceUrlsAndWrongPorts() {
        data class RejectCase(
            val host: String,
            val port: Int,
            val expectedReason: LocalLanTrustPolicy.RejectionReason
        )

        val cases = listOf(
            // Empty & whitespace
            RejectCase("", 9999, LocalLanTrustPolicy.RejectionReason.EMPTY_INPUT),
            RejectCase("   ", 9999, LocalLanTrustPolicy.RejectionReason.WHITESPACE_NOT_ALLOWED),
            RejectCase(" 192.168.10.20", 9999, LocalLanTrustPolicy.RejectionReason.WHITESPACE_NOT_ALLOWED),
            RejectCase("192.168.10.20 ", 9999, LocalLanTrustPolicy.RejectionReason.WHITESPACE_NOT_ALLOWED),
            RejectCase("192.168. 10.20", 9999, LocalLanTrustPolicy.RejectionReason.WHITESPACE_NOT_ALLOWED),
            // Wrong ports
            RejectCase("192.168.10.20", 0, LocalLanTrustPolicy.RejectionReason.INVALID_PORT),
            RejectCase("192.168.10.20", 80, LocalLanTrustPolicy.RejectionReason.INVALID_PORT),
            RejectCase("192.168.10.20", 443, LocalLanTrustPolicy.RejectionReason.INVALID_PORT),
            RejectCase("192.168.10.20", 8000, LocalLanTrustPolicy.RejectionReason.INVALID_PORT),
            RejectCase("192.168.10.20", 9998, LocalLanTrustPolicy.RejectionReason.INVALID_PORT),
            RejectCase("192.168.10.20", 10000, LocalLanTrustPolicy.RejectionReason.INVALID_PORT),
            RejectCase("192.168.10.20", -1, LocalLanTrustPolicy.RejectionReason.INVALID_PORT),
            // URLs, userinfo, port-in-host
            RejectCase("http://192.168.10.20", 9999, LocalLanTrustPolicy.RejectionReason.URI_OR_USERINFO_FORBIDDEN),
            RejectCase("tcp://192.168.10.20", 9999, LocalLanTrustPolicy.RejectionReason.URI_OR_USERINFO_FORBIDDEN),
            RejectCase("user@192.168.10.20", 9999, LocalLanTrustPolicy.RejectionReason.URI_OR_USERINFO_FORBIDDEN),
            RejectCase("192.168.10.20/map", 9999, LocalLanTrustPolicy.RejectionReason.URI_OR_USERINFO_FORBIDDEN),
            RejectCase("192.168.10.20?x=1", 9999, LocalLanTrustPolicy.RejectionReason.URI_OR_USERINFO_FORBIDDEN),
            RejectCase("192.168.10.20#frag", 9999, LocalLanTrustPolicy.RejectionReason.URI_OR_USERINFO_FORBIDDEN),
            RejectCase("192.168.10.20:9999", 9999, LocalLanTrustPolicy.RejectionReason.URI_OR_USERINFO_FORBIDDEN),
            // IPv6 & IPv4-mapped IPv6
            RejectCase("::1", 9999, LocalLanTrustPolicy.RejectionReason.IPV6_OR_MAPPED_FORBIDDEN),
            RejectCase("[::1]", 9999, LocalLanTrustPolicy.RejectionReason.IPV6_OR_MAPPED_FORBIDDEN),
            RejectCase("fe80::1", 9999, LocalLanTrustPolicy.RejectionReason.IPV6_OR_MAPPED_FORBIDDEN),
            RejectCase("::ffff:192.168.10.20", 9999, LocalLanTrustPolicy.RejectionReason.IPV6_OR_MAPPED_FORBIDDEN),
            RejectCase("::ffff:10.0.0.5", 9999, LocalLanTrustPolicy.RejectionReason.IPV6_OR_MAPPED_FORBIDDEN),
            // Hostnames / DNS & alternate encodings
            RejectCase("localhost", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("robot.local", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("example.com", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("192.168.010.20", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("192.168.10.020", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("012.0.0.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("0xC0.0xA8.0x01.0x01", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("3232235796", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("192.168.10", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("192.168.10.20.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            RejectCase("192.168.256.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_CANONICAL_IPV4),
            // Non-RFC1918 / restricted ranges
            RejectCase("127.0.0.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("127.1.2.3", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("169.254.1.5", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("100.64.0.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("100.127.255.254", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("224.0.0.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("255.255.255.255", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("0.0.0.0", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("8.8.8.8", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("11.0.0.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("172.15.255.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("172.32.0.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("192.167.1.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            RejectCase("192.169.1.1", 9999, LocalLanTrustPolicy.RejectionReason.NON_RFC1918_OR_RESTRICTED),
            // Last octet .0 and .255 inside RFC1918
            RejectCase("10.0.0.0", 9999, LocalLanTrustPolicy.RejectionReason.BROADCAST_OR_NETWORK_LAST_OCTET),
            RejectCase("10.0.0.255", 9999, LocalLanTrustPolicy.RejectionReason.BROADCAST_OR_NETWORK_LAST_OCTET),
            RejectCase("172.16.0.0", 9999, LocalLanTrustPolicy.RejectionReason.BROADCAST_OR_NETWORK_LAST_OCTET),
            RejectCase("172.31.255.255", 9999, LocalLanTrustPolicy.RejectionReason.BROADCAST_OR_NETWORK_LAST_OCTET),
            RejectCase("192.168.10.0", 9999, LocalLanTrustPolicy.RejectionReason.BROADCAST_OR_NETWORK_LAST_OCTET),
            RejectCase("192.168.10.255", 9999, LocalLanTrustPolicy.RejectionReason.BROADCAST_OR_NETWORK_LAST_OCTET)
        )

        cases.forEach { tc ->
            val res = policy.validate(tc.host, tc.port)
            assertTrue("Expected Rejected for '${tc.host}':${tc.port}, got $res", res is LocalLanTrustPolicy.ValidationResult.Rejected)
            assertEquals(
                "Wrong rejection reason for '${tc.host}':${tc.port}",
                tc.expectedReason,
                (res as LocalLanTrustPolicy.ValidationResult.Rejected).reason
            )
        }
    }

    @Test
    fun verifyConnectedPeerRequiresExactIpv4BytesAndPort9999() {
        val accepted = policy.validate("192.168.10.20", 9999) as LocalLanTrustPolicy.ValidationResult.Accepted
        val endpoint = accepted.endpoint

        assertTrue(
            policy.verifyConnectedPeer(
                endpoint,
                InetSocketAddress(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 10, 20)), 9999)
            )
        )
        assertFalse(policy.verifyConnectedPeer(endpoint, null))
        assertFalse(
            policy.verifyConnectedPeer(
                endpoint,
                InetSocketAddress(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 10, 21)), 9999)
            )
        )
        assertFalse(
            policy.verifyConnectedPeer(
                endpoint,
                InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), 9999)
            )
        )
        assertFalse(
            policy.verifyConnectedPeer(
                endpoint,
                InetSocketAddress(InetAddress.getByAddress(byteArrayOf(192.toByte(), 168.toByte(), 10, 20)), 9998)
            )
        )
        assertFalse(
            policy.verifyConnectedPeer(
                endpoint,
                InetSocketAddress.createUnresolved("192.168.10.20", 9999)
            )
        )
        val ipv6Bytes = ByteArray(16).apply { this[15] = 1 }
        val ipv6Addr = InetAddress.getByAddress(ipv6Bytes)
        assertTrue(ipv6Addr is Inet6Address)
        assertFalse(policy.verifyConnectedPeer(endpoint, InetSocketAddress(ipv6Addr, 9999)))
    }
}
