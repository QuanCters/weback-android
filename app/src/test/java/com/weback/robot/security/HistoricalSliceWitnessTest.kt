package com.weback.robot.security

import java.security.MessageDigest
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Test

/** Independent regression: the approved OBS feature identity survives its squash landing. */
class HistoricalSliceWitnessTest {
    @Test fun squashHistoricalObsLookupUsesTheApprovedFeatureTip() {
        assertEquals("a02bd9ecbc91200d602a2754d0ec4a416aa1e5a0",
            ObsSlice.landingParent("8cbb918fb574cdd4d776bacde550892a97abb4c0",
                "d36d21f9d703a421746ae43707e79d5675667d35"))
    }

    private val witness get() = HistoricalSliceWitness.load()
    private fun resource() = requireNotNull(javaClass.getResourceAsStream("/historical/t4-approved-git-objects.txt")).use { it.readBytes() }
    private fun rejected(block: () -> Unit) {
        try { block() } catch (_: RuntimeException) { return }
        throw AssertionError("Invalid evidence or current invariant was accepted")
    }
    private fun rehashed(text: String) {
        val bytes = text.toByteArray(Charsets.US_ASCII)
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        rejected { HistoricalSliceWitness.fromBytes(bytes, sha) }
    }
    @Test fun historicalFeatureIdentityIsIndependentOfIntegrationTopology() {
        for (tip in listOf("HEAD", "0c79320528fb5b3cc5496655573d7529a027b41e",
            "d36d21f9d703a421746ae43707e79d5675667d35", "12af93c62e6ab3539597fb0e3236a7bc483adf9c")) {
            assertEquals("a02bd9ecbc91200d602a2754d0ec4a416aa1e5a0",
                ObsSlice.landingParent("8cbb918fb574cdd4d776bacde550892a97abb4c0", tip))
        }
    }
    @Test fun canonicalAndFeatureTreeAnchorsMatchApprovedHistory() {
        assertEquals("cb7dbf916d2cb759f5f39b977852264ae6489d9b", witness.tree("68d2aea"))
        assertEquals("18f6a55d81960ceef39f14995627cdbe28bb7225", witness.tree("a02bd9e"))
        assertEquals("3063876a1f066d3bb9e731e0a616010d481f83c1", witness.tree("eae8274"))
    }
    @Test fun currentGitQueriesAreNotMistakenForHistoricalRevisions() {
        assertNull(witness.text(listOf("rev-parse", "--show-toplevel")))
        assertNull(witness.text(listOf("rev-parse", "HEAD")))
        assertEquals("a02bd9ecbc91200d602a2754d0ec4a416aa1e5a0",
            witness.text(listOf("rev-parse", "--verify", "a02bd9e^{commit}")))
    }
    @Test fun missingResourceIsRejected() = rejected { HistoricalSliceWitness.fromResource(null) }
    @Test fun emptyResourceIsRejected() = rejected { HistoricalSliceWitness.fromBytes(byteArrayOf()) }
    @Test fun tamperedEnvelopeIsRejected() {
        val bytes = resource(); bytes[0] = 'x'.code.toByte()
        rejected { HistoricalSliceWitness.fromBytes(bytes) }
    }
    @Test fun rehashedWrongHeaderIsRejected() = rehashed(resource().decodeToString().replaceFirst("weback-t4-history-v1", "untrusted-v1"))
    @Test fun rehashedMissingRecordIsRejected() {
        val lines = resource().decodeToString().lines().toMutableList(); lines.removeAt(1); rehashed(lines.joinToString("\n"))
    }
    @Test fun rehashedDuplicateRecordIsRejected() {
        val lines = resource().decodeToString().lines().toMutableList(); lines[2] = lines[1]; rehashed(lines.joinToString("\n"))
    }
    @Test fun rehashedAlteredObjectPreimageIsRejected() {
        val lines = resource().decodeToString().lines().toMutableList()
        val fields = lines[1].split('\t').toMutableList()
        fields[2] = if (fields[2].startsWith("A")) "B" + fields[2].drop(1) else "A" + fields[2].drop(1)
        lines[1] = fields.joinToString("\t"); rehashed(lines.joinToString("\n"))
    }
    @Test fun rehashedWrongObjectKindIsRejected() {
        val text = resource().decodeToString(); rehashed(text.replaceFirst("\tblob\t", "\tcommit\t"))
    }
    @Test fun unresolvedRevisionIsRejected() = rejected { witness.resolve("ffffffffffffffffffffffffffffffffffffffff") }
    @Test fun mutableHistoricalReferenceIsRejected() = rejected { witness.resolve("main") }
    @Test fun missingHistoricalBlobIsRejected() = rejected { witness.blob("a02bd9e", "not/an/approved/path") }
    @Test fun historicalPathTraversalIsRejected() = rejected { witness.blob("a02bd9e", "../AndroidManifest.xml") }
    private val allowedUx = setOf(
        "app/src/main/java/com/weback/robot/ui/map/MapScreen.kt",
        "app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt",
        "app/src/main/res/values/strings.xml",
        "app/src/test/java/com/weback/robot/ui/map/Ux001LayoutTest.kt",
        "app/src/test/java/com/weback/robot/ui/map/Ux001AccessibilityTest.kt",
        "app/src/test/java/com/weback/robot/ui/map/Ux001TruthfulnessTest.kt",
        "app/src/test/java/com/weback/robot/ui/map/Ux001GestureTest.kt",
        "app/src/test/java/com/weback/robot/ui/map/Ux001CompatibilityTest.kt",
        "app/src/testLocal/java/com/weback/robot/app/local/LocalLifecycleTeardownTest.kt",
        "app/src/testLocal/java/com/weback/robot/core/MapSnapshotRetentionTest.kt",
        "app/src/testLocal/java/com/weback/robot/core/UnsupportedCleaningStopTest.kt")
    @Test fun reviewedUxSliceHasExactlyElevenLiteralApprovedPaths() {
        assertEquals(11, allowedUx.size)
        assertEquals(allowedUx, witness.changedPaths("4ce0113", "eae8274"))
    }
    @Test fun unauthorizedHistoricalPathIsRejected() = rejected {
        witness.validateHistoricalPaths(allowedUx + "policies/checks.json", allowedUx)
    }
    @Test fun missingHistoricalPathIsRejected() = rejected {
        witness.validateHistoricalPaths(allowedUx - "app/src/main/res/values/strings.xml", allowedUx)
    }
    @Test fun historicalPinsDoNotMaskCurrentTreeModifications() {
        val path = "app/src/main/java/com/weback/robot/ui/map/MapCanvas.kt"
        val actual = ObsSlice.root.resolve(path).readBytes()
        witness.validateCurrentFile(path, actual)
        rejected { witness.validateCurrentFile(path, actual + "\n// unauthorized raster access".toByteArray()) }
    }
    @Test fun currentPermissionRegressionIsRejected() {
        val path = "app/src/local/AndroidManifest.xml"
        val actual = ObsSlice.root.resolve(path).readBytes()
        witness.validateCurrentFile(path, actual)
        rejected { witness.validateCurrentFile(path, actual + "<uses-permission android:name=\"android.permission.CAMERA\"/>".toByteArray()) }
    }
    @Test fun unauthorizedCurrentGetterIsRejected() {
        val path = "app/src/main/java/com/weback/robot/app/local/LocalMapModels.kt"
        val actual = ObsSlice.root.resolve(path).readBytes()
        witness.validateCurrentFile(path, actual)
        rejected { witness.validateCurrentFile(path, actual + "\nval unapproved get() = currentSnapshot".toByteArray()) }
    }
    @Test fun changedDimensionGetterIsRejected() {
        val source = ObsSlice.root.resolve("app/src/main/java/com/weback/robot/app/local/LocalMapModels.kt").readText()
        witness.validateCurrentModels(source)
        rejected { witness.validateCurrentModels(source.replace("currentSnapshot?.width", "42")) }
        rejected { witness.validateCurrentModels(source + "\nval lastFrameWidth: Int? get() = 42") }
    }
    @Test fun eachStopAssertionAndClickMustRemain() {
        val valid = ".onNodeWithTag(\"btn_live_stop\").assertIsDisplayed().assertIsEnabled().performClick()"
        witness.validateCurrentStop(valid)
        for (part in listOf(".assertIsDisplayed()", ".assertIsEnabled()", ".performClick()")) {
            rejected { witness.validateCurrentStop(valid.replace(part, "")) }
        }
        rejected { witness.validateCurrentStop(valid + valid) }
    }
}
