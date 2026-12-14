package com.weback.robot.control

import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ControlProfileTest {
    private val record = """
        {
          "account":"owner@example.invalid", "callingCode":"+84",
          "apiUrl":"https://api.example.invalid/prod", "wssUrl":"wss://ws.example.invalid/prod",
          "thing":"rapido-r8s-unit001", "subType":"rapido-r8s-", "firmware":"1.2.3",
          "minStartBattery":27, "allowed":["START","STANDBY"], "validUntilUtcMs":10000000,
          "sessionLimitMs":180000, "reportMaxAgeMs":10000, "outcomeTimeoutMs":15000,
          "identityEvidence":"observed-unit-01", "approval":"reviewed-contract-01"
        }
    """.trimIndent()

    private fun digest(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    @Test fun matchingPrivateProfileKeepsOnlyExplicitActions() {
        val profile = requireNotNull(ControlProfile.parse(record.toByteArray(), digest(record)))
        assertEquals(setOf(R8sAction.START, R8sAction.STANDBY), profile.allowed)
        assertEquals(27, profile.minStartBattery)
        assertFalse(profile.toString().contains("owner@"))
        assertFalse(profile.toString().contains("unit001"))
    }

    @Test fun missingOrMismatchedPinNeverEnablesControl() {
        assertNull(ControlProfile.parse(record.toByteArray(), ""))
        assertNull(ControlProfile.parse((record + " ").toByteArray(), digest(record)))
        assertNull(ControlProfile.parse(ByteArray(8193), "0".repeat(64)))
    }

    @Test fun profileFirmwareMustBeRepresentableInAStatusReport() {
        fun parseFirmware(value: String): ControlProfile? {
            val raw = record.replace("1.2.3", value)
            return ControlProfile.parse(raw.toByteArray(), digest(raw))
        }
        val longest = "v".repeat(128)
        assertEquals(longest, parseFirmware(longest)?.firmware)
        for (invalid in listOf("1 2", longest + "1", "vệ")) {
            assertNull(parseFirmware(invalid))
        }
    }

    @Test fun matchingDigestCannotAuthorizeAnInvalidRecord() {
        for (invalid in listOf(
            record.replace("https://", "http://"),
            record.replace("wss://", "https://"),
            record.replace("api.example.invalid", "127.0.0.1"),
            record.replace("ws.example.invalid", "ws.example.invalid:80"),
            record.replace("ws.example.invalid/prod", "ws.example.invalid/prod?key=1"),
            record.replace("1.2.3", ""),
            record.replace("observed-unit-01", ""),
            record.replace("reviewed-contract-01", ""),
            record.replace("unit001", "unit/001"),
            record.replace("27,", "0,"),
            record.replace("180000,", "-2,"),
            record.replace("10000,", "0,"),
            record.replace("\"START\"", "\"PAUSE\""),
            record.replace("\"START\"", "\"STANDBY\""),
            record.replace("\"account\":", "\"account\":\"second\", \"account\":"),
            record.replace("\"account\":", "\"password\":\"ignored\", \"account\":")
        )) {
            assertNull(ControlProfile.parse(invalid.toByteArray(), digest(invalid)))
        }
    }
}
