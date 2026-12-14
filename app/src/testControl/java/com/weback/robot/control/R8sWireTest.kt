package com.weback.robot.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class R8sWireTest {
    private val thing = "rapido-r8s-unit001"
    private val subType = "rapido-r8s-"
    private val update = """{"notify_info":"thing_status_update","thing_name":"rapido-r8s-unit001","thing_status":{"connected":true,"working_status":"Standby","battery_level":88,"vendor_firmware_version":"1.2.3","error_info":"NoError"}}"""

    @Test fun encodesOnlyFlatR8sCommands() {
        assertEquals(
            """{"opt":"send_to_device","sub_type":"Rapido-R8S","thing_name":"rapido-r8s-unit001","topic_name":"${'$'}aws/things/rapido-r8s-unit001/shadow/update","topic_payload":{"state":{"working_status":"AutoClean"}}}""",
            R8sWire.command(thing, "Rapido-R8S", R8sAction.START)
        )
        assertEquals(
            """{"opt":"send_to_device","sub_type":"rapido-r8s-","thing_name":"rapido-r8s-unit001","topic_name":"${'$'}aws/things/rapido-r8s-unit001/shadow/update","topic_payload":{"state":{"working_status":"Standby"}}}""",
            R8sWire.command(thing, subType, R8sAction.STANDBY)
        )
        assertEquals(
            """{"opt":"send_to_device","sub_type":"rapido-r8s-","thing_name":"rapido-r8s-unit001","topic_name":"${'$'}aws/things/rapido-r8s-unit001/shadow/update","topic_payload":{"state":{"working_status":"BackCharging"}}}""",
            R8sWire.command(thing, subType, R8sAction.DOCK)
        )
    }

    @Test fun rejectsUnsafeOrUnsupportedTargets() {
        val names = listOf(
            "", "rapido-r8s-", "rapido-r8splus-unit001", "rapido-r7s-unit001", "xs-x8-unit001",
            "$thing/other", "$thing#", "$thing+", "$thing%2Fother", "$thing ", "$thing\n", "$thing\u0000",
            "$thing\"", "$thing\\", thing + "é", thing + "a".repeat(128)
        )
        for (name in names) {
            assertFalse(R8sWire.matchesModel(name, subType))
            assertThrows(IllegalArgumentException::class.java) { R8sWire.command(name, subType, R8sAction.START) }
            assertNull(R8sWire.report(update.replace(thing, name), name, subType))
        }
        for (model in listOf("", "rapido-r7s-", "rapido-r8s-eu", "rapido-r8s--", " $subType", "$subType\n")) {
            assertFalse(R8sWire.matchesModel(thing, model))
            assertThrows(IllegalArgumentException::class.java) { R8sWire.command(thing, model, R8sAction.DOCK) }
            assertNull(R8sWire.report(update, thing, model))
        }
    }

    @Test fun distinguishesReturningFromCharging() {
        val modes = mapOf(
            "Standby" to R8sMode.STANDBY, "AutoClean" to R8sMode.CLEANING, "Cleaning" to R8sMode.CLEANING,
            "Backcharging" to R8sMode.RETURNING, "Charging" to R8sMode.CHARGING,
            "Pilecharging" to R8sMode.CHARGING, "DirCharging" to R8sMode.CHARGING
        )
        for ((token, mode) in modes) {
            val report = requireNotNull(decode(update.replace("Standby", token)))
            assertEquals(token, mode, report.mode)
            assertEquals(88, report.battery)
            assertEquals("1.2.3", report.firmware)
            assertTrue(report.healthy)
        }
        for (token in listOf("Clean", "GoHome", "Pause", "BackCharging", "standby", "", "Unknown")) {
            assertNull(token, decode(update.replace("Standby", token)))
        }
        for (fault in listOf("ChargingError", "Unknown", "noerror", "NoError ")) {
            assertFalse(requireNotNull(decode(update.replace("NoError", fault))).healthy)
        }
    }

    @Test fun requiresOneCompleteConnectedReport() {
        assertTrue(requireNotNull(decode(update)).healthy)
        for (missing in listOf(
            "\"connected\":true,", "\"working_status\":\"Standby\",", "\"battery_level\":88,",
            "\"vendor_firmware_version\":\"1.2.3\",", ",\"error_info\":\"NoError\""
        )) {
            assertNull(missing, decode(update.replace(missing, "")))
        }
        for (value in listOf("false", "null", "1", "\"true\"", "{}")) {
            assertNull(value, decode(update.replace("true", value)))
        }
        for (value in listOf("null", "\"\"", "\"  \"", "1", "true", "[]", "{}")) {
            assertNull(value, decode(update.replace("\"1.2.3\"", value)))
            assertNull(value, decode(update.replace("\"NoError\"", value)))
            assertNull(value, decode(update.replace("\"Standby\"", value)))
        }
        for (value in listOf("0", "100")) {
            assertEquals(value.toInt(), requireNotNull(decode(update.replace("88", value))).battery)
        }
        for (value in listOf("-1", "101", "88.5", "1e2", "\"88\"", "true", "null", "[]", "999999999999")) {
            assertNull(value, decode(update.replace("88", value)))
        }
        assertNull(decode(update.replace("1.2.3", "1.2.3\\n")))
        assertNull(decode(update.replace("1.2.3", "a".repeat(129))))
    }

    @Test fun rejectsWrongIdentityAndConflictingFields() {
        assertNull(decode(update.replace(thing, "rapido-r8s-unit002")))
        assertNull(decode(update.replace(thing, thing.uppercase())))
        assertNull(decode(update.replace("thing_status_update", "sync_thing_status")))
        val typed = update.replaceFirst("{", """{"sub_type":"rapido-r8s-",""")
        assertTrue(requireNotNull(decode(typed)).healthy)
        for (model in listOf("null", "1", "\"rapido-r7s-\"", "\"rapido-r8s-eu\"")) {
            assertNull(decode(update.replaceFirst("{", """{"sub_type":$model,""")))
            assertNull(decode(typed.replaceFirst("\"connected\"", """"sub_type":$model,"connected"""")))
        }
        assertNull(decode(update.replaceFirst("\"connected\"", """"thing_name":"rapido-r8s-unit002","connected"""")))
        for (conflict in listOf(
            """"connected":false""", """"working_status":"Cleaning"""", """"error_info":"ChargingError"""",
            """"battery_level":1""", """"vendor_firmware_version":"9.9.9""""
        )) {
            assertNull(conflict, decode(update.replaceFirst("{", "{$conflict,")))
        }
    }

    @Test fun neverUsesShadowOrFlatFieldsAsReports() {
        val status = update.substringAfter("\"thing_status\":").dropLast(1)
        assertNull(decode(update.replace("\"thing_status\":$status", status.drop(1).dropLast(1))))
        assertNull(decode(update.replace(status, """{"state":{"desired":$status}}""")))
        assertNull(decode(update.replace(status, """{"desired":$status}""")))
        assertNull(decode(update.replace(status, """{"reported":$status}""")))
        assertNull(decode(update.replace("\"battery_level\":88,", """"desired":{"battery_level":88},""")))
        assertNull(decode(update.replaceFirst("{", """{"state":{"desired":$status},""")))
        assertNull(decode(update.replaceFirst("\"connected\"", """"desired":{"connected":false},"connected"""")))
    }

    @Test fun rejectsAmbiguousMalformedAndOversizedJson() {
        val deep = "[".repeat(32) + "]".repeat(32)
        fun padded(value: String) = update.replaceFirst("{", """{"extra":"$value",""")
        val padding = 65_536 - padded("").length
        assertTrue(requireNotNull(decode(padded("a".repeat(padding)))).healthy)
        for (frame in listOf(
            "", "null", "[]", update.dropLast(1), update + update,
            update.replace("88", "088"), update.replace("88", "NaN"),
            update.replaceFirst("{", """{"thing_name":"other","""),
            update.replaceFirst("{", """{"extra":{"a":0,"\u0061":1},"""),
            update.replace("\"battery_level\"", """"battery\u005flevel":1,"battery_level""""),
            update.replaceFirst("{", """{"extra":$deep,"""),
            padded("a".repeat(padding + 1)), padded("界".repeat(24_000))
        )) {
            assertNull(decode(frame))
        }
    }

    private fun decode(frame: String) = R8sWire.report(frame, thing, subType)
}
