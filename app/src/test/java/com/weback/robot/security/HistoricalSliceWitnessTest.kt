package com.weback.robot.security

import java.security.MessageDigest
import java.util.Base64
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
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

    private fun assertNulListing(bytes: ByteArray, count: Int, size: Int, expectedSha: String) {
        fun sha(value: ByteArray) = MessageDigest.getInstance("SHA-256").digest(value)
            .joinToString("") { "%02x".format(it) }
        assertEquals(size, bytes.size)
        assertTrue(bytes.isNotEmpty() && bytes.last() == 0.toByte())
        assertEquals(count, bytes.decodeToString().split('\u0000').count(String::isNotEmpty))
        assertEquals(expectedSha, sha(bytes))
        assertFalse(expectedSha == sha(bytes.dropLast(1).toByteArray()))
        assertFalse(expectedSha == sha(bytes.decodeToString().replace('\u0000', '\n').toByteArray()))
    }

    @Test fun historicalObsInventoryQueryPreservesNulDelimitedGitOutput() {
        // Native Git output independently retained before implementation, bound to OBS_START.
        assertNulListing(ObsSlice.git("ls-tree", "-rz", "--name-only", ObsSlice.start),
            619, 33113, "0d54b9d3914c4a50e758eea3687b2360e6fe8b2f48e600ad40c36c142d5a2dc8")
    }

    @Test fun historicalObsTwoRevisionDiffPreservesNulDelimitedGitOutput() {
        val start = "8cbb918fb574cdd4d776bacde550892a97abb4c0"
        val tip = "a02bd9ecbc91200d602a2754d0ec4a416aa1e5a0"
        val expected = listOf(
            "app/src/main/java/com/weback/robot/MainActivity.kt",
            "app/src/main/java/com/weback/robot/app/local/LocalMapModels.kt",
            "app/src/main/java/com/weback/robot/app/local/LocalMapRepository.kt",
            "app/src/main/java/com/weback/robot/app/local/diagnostics/DiagnosticSummary.kt",
            "app/src/main/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryFormatter.kt",
            "app/src/main/java/com/weback/robot/ui/map/DiagnosticInspectorScreen.kt",
            "app/src/main/java/com/weback/robot/ui/map/DiagnosticInspectorViewModel.kt",
            "app/src/main/java/com/weback/robot/ui/map/MapScreen.kt",
            "app/src/main/res/values/strings.xml",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticExportContractTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticExportFormatTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorNoIdentifiersTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorNoInventedMetricsTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorNoRasterAccessTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorReadOnlyScanTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticInspectorSensitiveDataExclusionTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticMemoryBoundsTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticNoNetworkInitiationTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticNoPersistenceScanTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryContractTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryPrivacyReflectionTest.kt",
            "app/src/test/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryTerminalCoverageTest.kt",
            "app/src/test/java/com/weback/robot/security/OBS001BaselineImmutabilityTest.kt",
            "app/src/test/java/com/weback/robot/ui/map/DiagnosticGenerationIsolationTest.kt",
            "app/src/test/java/com/weback/robot/ui/map/DiagnosticInspectorScreenTest.kt",
            "app/src/testLocal/java/com/weback/robot/security/OBS001AllowedPathsAuditTest.kt",
            "specs/changes/OBS-001/OBS001_IMPLEMENTATION_REPORT.md",
            "specs/changes/OBS-001/traceability.json")
        val bytes = ObsSlice.git("diff", "--no-renames", "--name-only", "-z", start, tip)
        assertNulListing(bytes, 28, 2222,
            "09dd43fae1ccecc886ab9a9be0508b4b9b0c781e6d381b543a266e947596ccf6")
        assertEquals(expected, bytes.decodeToString().split('\u0000').filter(String::isNotEmpty))
        assertTrue(ObsSlice.git("diff", "--no-renames", "--name-only", "-z", start, start).isEmpty())
        assertEquals(expected.joinToString("\n"),
            witness.text(listOf("diff", "--name-only", "$start..$tip")))
    }

    @Test fun historicalNulQueriesFailClosedForInvalidReferencesAndArguments() {
        val start = "8cbb918fb574cdd4d776bacde550892a97abb4c0"
        val tip = "a02bd9ecbc91200d602a2754d0ec4a416aa1e5a0"
        for (revision in listOf("HEAD", "main", "ffffffffffffffffffffffffffffffffffffffff", "not-an-object")) {
            rejected { requireNotNull(witness.text(listOf("ls-tree", "-rz", "--name-only", revision))) }
            rejected { requireNotNull(witness.text(listOf("diff", "--no-renames", "--name-only", "-z", revision, tip))) }
            rejected { requireNotNull(witness.text(listOf("diff", "--no-renames", "--name-only", "-z", start, revision))) }
        }
        for (args in listOf(
            listOf("ls-tree", "-rz", "--name-only"),
            listOf("ls-tree", "-r", "--name-only", start),
            listOf("ls-tree", "-rz", "--name-only", start, "unexpected"),
            listOf("diff", "--no-renames", "--name-only", "-z", start),
            listOf("diff", "--name-only", "-z", start, tip),
            listOf("diff", "--no-renames", "--name-only", "-z", start, tip, "unexpected"))) {
            rejected { requireNotNull(witness.text(args)) }
        }
    }

    /** Fixture construction is independent of the reader; every altered object is readdressed. */
    private data class ProofObject(val kind: String, val payload: ByteArray)
    private fun proofObjects(): Map<String, ProofObject> = resource().decodeToString().lineSequence()
        .drop(1).filter { it.isNotEmpty() }.associate { line ->
            val fields = line.split('\t')
            fields[0] to ProofObject(fields[1], Base64.getDecoder().decode(fields[2]))
        }
    private fun objectAddress(obj: ProofObject): String {
        val raw = "${obj.kind} ${obj.payload.size}\u0000".toByteArray(Charsets.US_ASCII) + obj.payload
        return MessageDigest.getInstance("SHA-1").digest(raw).joinToString("") { "%02x".format(it) }
    }
    private fun proofEnvelope(objects: Map<String, ProofObject>): ByteArray {
        assertEquals(2085, objects.size)
        val rows = objects.toSortedMap().map { (oid, obj) ->
            assertTrue(obj.kind in setOf("commit", "tree", "blob"))
            assertEquals("Fixture must pass Git preimage validation", oid, objectAddress(obj))
            val encoded = Base64.getEncoder().encodeToString(obj.payload)
            assertTrue(encoded.length <= 350000 && obj.payload.size <= 262144)
            "$oid\t${obj.kind}\t$encoded"
        }
        return ("weback-t4-history-v1\n" + rows.joinToString("\n") + "\n").toByteArray(Charsets.US_ASCII)
    }
    private fun assertInnerRejection(objects: Map<String, ProofObject>, missingSource: Boolean) {
        val bytes = proofEnvelope(objects)
        assertEquals(2087, bytes.decodeToString().split('\n').size)
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        try {
            HistoricalSliceWitness.fromBytes(bytes, sha)
            fail("A canonical, readdressed but unauthenticated proof was accepted")
        } catch (failure: RuntimeException) {
            if (missingSource) {
                assertTrue(failure is IllegalArgumentException)
                assertEquals("Missing or extra historical source payload", failure.message)
            } else {
                assertTrue("Missing fixed authority must fail in revision resolution", failure is NoSuchElementException)
                assertTrue(failure.stackTrace.any { it.className.endsWith("HistoricalSliceWitness") && it.methodName == "resolve" })
            }
            assertTrue(failure.stackTrace.any { it.className.endsWith("HistoricalSliceWitness\$Companion") && it.methodName == "fromBytes" })
        }
    }
    @Test fun missingMandatorySourceWithValidEnvelopeAndPreimagesIsRejected() {
        val objects = proofObjects().toMutableMap()
        val approved = "fcdbe8ca93a938848cbb7d0985e3caea5d6a20e9"
        assertEquals("blob", objects.getValue(approved).kind)
        val replacement = ProofObject("blob", "unapproved replacement source\n".toByteArray())
        objects.remove(approved); assertFalse(objects.containsKey(objectAddress(replacement)))
        objects[objectAddress(replacement)] = replacement
        assertFalse(objects.containsKey(approved))
        assertInnerRejection(objects, missingSource = true)
    }
    @Test fun missingMandatoryRootWithValidEnvelopeAndPreimagesIsRejected() {
        val objects = proofObjects().toMutableMap()
        val approved = "68d2aea811b554a3a9dff4f9b02fe88394fd4c80"
        val old = objects.remove(approved)!!; assertEquals("commit", old.kind)
        val replacement = ProofObject("commit", old.payload + "\nunapproved root message\n".toByteArray())
        assertFalse(objects.containsKey(objectAddress(replacement))); objects[objectAddress(replacement)] = replacement
        assertFalse(objects.containsKey(approved))
        assertInnerRejection(objects, missingSource = false)
    }
    @Test fun validlyReaddressedWrongSourceTypeReachesInnerAuthentication() {
        val objects = proofObjects().toMutableMap()
        val approved = "fcdbe8ca93a938848cbb7d0985e3caea5d6a20e9"
        assertEquals("blob", objects.remove(approved)!!.kind)
        val target = "0863d47af7f82cc6a8f1e42499b3e2e5b8366889"
        assertEquals("blob", objects.getValue(target).kind)
        val targetBytes = target.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val wrongType = ProofObject("tree", "100644 control\u0000".toByteArray() + targetBytes)
        assertFalse(objects.containsKey(objectAddress(wrongType))); objects[objectAddress(wrongType)] = wrongType
        assertInnerRejection(objects, missingSource = true)
    }
    @Test fun independentlySerializedUnchangedProofRetainsItsApprovedDigest() {
        assertTrue(resource().contentEquals(proofEnvelope(proofObjects())))
    }
    @Test fun coherentlyRehashedSourceTreeAndCommitGraphCannotReplaceApprovedRoots() {
        val original = proofObjects()
        // Canonical MapCanvas blob, independently retained in approved Git history.
        val target = "65995941c6b5e7d40761910a7af87ff34f565e65"
        val rewritten = linkedMapOf<String, ProofObject>()
        val addresses = mutableMapOf<String, String>()
        fun rewrite(oid: String): String {
            addresses[oid]?.let { return it }
            val old = original[oid] ?: return oid
            val payload = when (old.kind) {
                "blob" -> if (oid == target) old.payload + "\n// altered historical source\n".toByteArray() else old.payload
                "tree" -> {
                    val bytes = old.payload.copyOf(); var at = 0
                    while (at < bytes.size) {
                        val zero = (at until bytes.size).first { bytes[it] == 0.toByte() }
                        val child = bytes.copyOfRange(zero + 1, zero + 21).joinToString("") { "%02x".format(it) }
                        val replacement = rewrite(child).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                        replacement.copyInto(bytes, zero + 1); at = zero + 21
                    }
                    bytes
                }
                "commit" -> {
                    val text = old.payload.decodeToString(); val boundary = text.indexOf("\n\n")
                    assertTrue(boundary >= 0)
                    val headers = text.substring(0, boundary).lines().map { line ->
                        when {
                            line.startsWith("tree ") -> "tree " + rewrite(line.removePrefix("tree "))
                            line.startsWith("parent ") -> "parent " + rewrite(line.removePrefix("parent "))
                            else -> line
                        }
                    }.joinToString("\n")
                    (headers + text.substring(boundary)).toByteArray()
                }
                else -> error("Fixture object kind")
            }
            val obj = ProofObject(old.kind, payload); val newAddress = objectAddress(obj)
            addresses[oid] = newAddress; rewritten[newAddress] = obj; return newAddress
        }
        original.keys.forEach { rewrite(it) }
        val canonical = "68d2aea811b554a3a9dff4f9b02fe88394fd4c80"
        val canonicalTree = "cb7dbf916d2cb759f5f39b977852264ae6489d9b"
        assertTrue(addresses.getValue(target) != target)
        assertTrue(addresses.getValue(canonicalTree) != canonicalTree)
        assertTrue(addresses.getValue(canonical) != canonical)
        assertFalse(rewritten.containsKey(canonical))
        assertInnerRejection(rewritten, missingSource = false)
    }

}
