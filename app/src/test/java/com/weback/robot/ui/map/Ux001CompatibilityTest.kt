package com.weback.robot.ui.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepositoryState
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class Ux001CompatibilityTest {
    @get:Rule val compose = createComposeRule()

    private val permanent = setOf(
        "local_map_state_label", "local_map_source_badge", "local_map_a11y_summary", "local_map_age_label",
        "local_map_counters_label", "local_map_acceptance_status", "map_viewport_label", "btn_map_zoom_in",
        "btn_map_pan_right", "btn_map_reset_view", "btn_replay_play", "btn_replay_pause", "btn_replay_restart",
        "unsupported_telemetry_row", "unsupported_overlay_row", "unsupported_rooms_row", "unsupported_firmware_row",
        "btn_local_unsupported_clean", "btn_local_unsupported_pause", "btn_local_unsupported_resume",
        "btn_local_unsupported_dock", "btn_local_unsupported_locate", "btn_back_to_simulator"
    )
    private val liveOnly = setOf(
        "btn_live_connect", "btn_live_reconnect", "btn_live_stop", "input_live_target_ip", "checkbox_live_confirm",
        "local_live_security_warning", "local_live_isolation_disclosure"
    )

    @Test fun frozenTagsRemainUniqueAcrossConnectionAndRasterStates() {
        val raster = RasterSnapshot(2, 2, byteArrayOf(0, 1, 2, 3))
        var state by mutableStateOf(MapViewModel.mapToUiState(LocalMapRepositoryState()))
        compose.setContent { MapScreen(state, {}, {}, {}, {}) }
        assertEquals(32, (permanent + liveOnly + setOf("map_canvas", "map_empty_placeholder")).size)
        for (live in listOf(false, true)) {
            for (connection in LocalMapConnectionState.entries) {
                val rasterOptions = when (connection) {
                    LocalMapConnectionState.STREAMING, LocalMapConnectionState.STALE -> listOf(raster)
                    LocalMapConnectionState.DISCONNECTED, LocalMapConnectionState.ERROR -> listOf(null, raster)
                    else -> listOf(null)
                }
                for (snapshot in rasterOptions) {
                    compose.runOnIdle {
                        val source = if (live) LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY else LocalTelemetrySourceKind.SYNTHETIC_REPLAY
                        state = MapViewModel.mapToUiState(LocalMapRepositoryState(sourceKind = source,
                            connectionState = connection, currentSnapshot = snapshot)).copy(supportsLiveLan = live)
                    }
                    for (tag in permanent) compose.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(1)
                    for (tag in liveOnly) compose.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(if (live) 1 else 0)
                    compose.onAllNodesWithTag("map_canvas").assertCountEquals(if (snapshot == null) 0 else 1)
                    compose.onAllNodesWithTag("map_empty_placeholder").assertCountEquals(if (snapshot == null) 1 else 0)
                }
            }
        }
    }

    @Test fun canonicalScrollSitesAndUnassertedTagsMatchTheReviewedInventory() {
        val canonical = "68d2aea811b554a3a9dff4f9b02fe88394fd4c80"
        fun source(path: String): String {
            val process = ProcessBuilder("git", "show", "$canonical:$path").redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().use { it.readText() }
            check(process.waitFor() == 0) { "Missing canonical path $path" }
            return output
        }
        val declaredTag = Regex("""testTag\("([^"]+)"\)""")
        val declared = listOf("MapScreen", "MapCanvas").flatMap { file ->
            declaredTag.findAll(source("app/src/main/java/com/weback/robot/ui/map/$file.kt"))
                .map { it.groupValues[1] }.toList()
        }.toSet()
        val frozen = permanent + liveOnly + setOf("map_canvas", "map_empty_placeholder")
        assertEquals(setOf("local_map_status_card", "local_replay_controls", "local_live_controls_card",
            "local_unsupported_capabilities_card", "local_live_target_error", "btn_map_zoom_out"), declared - frozen)
        assertEquals(frozen, declared.intersect(frozen))

        val sites = listOf("testLocal/java/com/weback/robot/app/local/LocalLifecycleTeardownTest.kt",
            "test/java/com/weback/robot/ui/map/LocalReplayViewerTest.kt",
            "testCloudPilot/java/com/weback/robot/ui/map/LocalMapActivityNavigationTest.kt",
            "test/java/com/weback/robot/ui/map/OfflineLocalMapActivityNavigationTest.kt",
            "test/java/com/weback/robot/ui/map/LocalMapTruthfulnessUiTest.kt")
        val sameLine = Regex("""onNodeWithTag\("([^"]+)"[^\n)]*\)\.performScrollTo\(\)""")
        val counts = sites.flatMap { file ->
            sameLine.findAll(source("app/src/$file")).map { it.groupValues[1] }.filter { it in frozen }.toList()
        }.groupingBy { it }.eachCount()
        assertEquals(mapOf("btn_replay_play" to 15, "btn_live_connect" to 9, "checkbox_live_confirm" to 9,
            "map_canvas" to 6, "btn_live_reconnect" to 6, "input_live_target_ip" to 3,
            "map_empty_placeholder" to 2, "btn_replay_pause" to 1, "btn_map_zoom_in" to 1,
            "btn_map_pan_right" to 1, "btn_map_reset_view" to 1, "btn_replay_restart" to 1,
            "local_live_security_warning" to 1, "local_live_isolation_disclosure" to 1, "btn_live_stop" to 1), counts)
    }

    private fun git(vararg args: String): String {
        val process = ProcessBuilder(listOf("git") + args).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        check(process.waitFor() == 0) { output }
        return output.trimEnd()
    }

    private fun assertionDelta(diff: String): Int {
        val assertion = Regex("""\bassert[A-Z]\w*\s*\(""")
        return diff.lineSequence().sumOf { line ->
            val count = assertion.findAll(line).count()
            when (line.firstOrNull()) {
                '+' -> count
                '-' -> -count
                else -> 0
            }
        }
    }

    @Test fun deletedAssertionProducesNegativeDelta() {
        assertEquals(-1, assertionDelta("-    button.assertIsDisplayed().assertIsEnabled()\n+    button.assertIsDisplayed()"))
    }

    @Test fun viewerDeltaContainsOnlyApprovedPathsAndStrongerStopInteractions() {
        val base = "4ce01135b365fc10005f5070609a823eb4a6f172"
        // On integration the introducing merge's incoming parent is the reviewed feature.
        // An isolated feature checkout reaches the original single-parent addition instead.
        val auditPath = "app/src/test/java/com/weback/robot/ui/map/Ux001CompatibilityTest.kt"
        val parents = git("log", "-1", "--first-parent", "--diff-filter=A", "--format=%P", "HEAD",
            "--", ":(top,literal)$auditPath").split(' ')
        val candidate = when (parents.size) {
            1 -> git("rev-parse", "HEAD")
            2 -> parents.last()
            else -> error("Ambiguous viewer introduction: $parents")
        }
        System.getenv("WB005_AUDIT_HEAD")?.let {
            assertEquals("The supplied revision must match the checkout's incoming feature",
                candidate, git("rev-parse", "--verify", "$it^{commit}"))
        }
        val range = "$base..$candidate"
        val approved = org.json.JSONObject(git("show", "$base:docs/engineering/UX-001/UX001_ALLOWED_PATHS.json"))
            .getJSONArray("modify")
        val local = "app/src/testLocal/java/com/weback/robot/"
        val existing = setOf(local + "app/local/LocalLifecycleTeardownTest.kt",
            local + "core/MapSnapshotRetentionTest.kt", local + "core/UnsupportedCleaningStopTest.kt")
        val allowed = (0 until approved.length()).map { approved.getJSONObject(it).getString("path") }.toSet() + existing
        assertEquals(allowed, git("diff", "--name-only", range).lines().toSet())
        val oldClick = """.onNodeWithTag("btn_live_stop").performScrollTo().performClick()"""
        val newClick = """.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled().performClick()"""
        for (path in existing) {
            val diff = git("diff", "--unified=0", range, "--", ":(top,literal)$path")
            assertEquals(path, 2, assertionDelta(diff))
            val removed = diff.lines().filter { it.startsWith("-") && !it.startsWith("---") }
            val added = diff.lines().filter { it.startsWith("+") && !it.startsWith("+++") }
            val old = removed.single().drop(1)
            check(old.endsWith(oldClick)) { path }
            val expected = mutableListOf("+" + old.replace(oldClick, newClick))
            if (path.endsWith("/MapSnapshotRetentionTest.kt")) {
                expected += "+import androidx.compose.ui.test.assertIsDisplayed"
                expected += "+import androidx.compose.ui.test.assertIsEnabled"
            }
            assertEquals(path, expected.sorted(), added.sorted())
        }
    }

    @Test fun ellipsisIsConfinedToApprovedMapLabels() {
        val sourcePaths = git("ls-tree", "-r", "--name-only", "--full-tree", "HEAD").lines()
            .filter { it.startsWith("app/src/") && !it.substringAfter("app/src/").startsWith("test") &&
                "/ui/map/" in it && it.endsWith(".kt") }
        check(sourcePaths.any { it.endsWith("/MapScreen.kt") })
        val ellipsis = Regex("""\bEllipsis\b""")
        for (path in sourcePaths) {
            val source = git("show", "HEAD:$path")
            // Match a single Text call, including its simple resource and testTag arguments.
            // Anything outside those identified calls remains in the scan.
            val textCall = Regex("""\bText\s*\((?:[^()]|\([^()]*\))*\)""")
            val checked = if (path.endsWith("/MapScreen.kt")) {
                textCall.replace(source) { match ->
                    val call = match.value
                    val container = source.substring(0, match.range.first)
                    val title = "R.string.local_map_viewer_title" in call &&
                        container.trimEnd().endsWith("title = {")
                    val counters = "uiState.countersLabel" in call &&
                        """testTag("local_map_counters_label")""" in call
                    val reserved = "R.string.map_inspector_planned" in call &&
                        container.substringAfterLast("private fun ").startsWith("ObsReservedSlot()")
                    if (title || counters || reserved) call.replace("TextOverflow.Ellipsis", "") else call
                }
            } else source
            assertEquals("Unexpected ellipsis in $path", emptyList<String>(),
                checked.lines().filter { ellipsis.containsMatchIn(it) })
        }
    }

    @Test fun signedSafetyRowsRetainTheirRegressionDetectors() {
        val root = File(git("rev-parse", "--show-toplevel"))
        val local = "app/src/testLocal/java/com/weback/robot/"
        val common = "app/src/test/java/com/weback/robot/ui/map/"
        val lifecycle = local + "app/local/LocalLifecycleTeardownTest.kt"
        val truth = common + "LocalMapTruthfulnessUiTest.kt"
        val detectors = mapOf(
            "SAFE-01" to (local + "security/LocalLanTrustPolicyTest.kt" to "acceptsCanonicalRfc1918LiteralIpv4WithLastOctet1To254OnPort9999"),
            "SAFE-02" to (lifecycle to "connectingTeardownWithin1000msConsentResetsOnIdleOrDisconnectedTransitionsAndReplayPlayDisabledWhilePlaying"),
            "SAFE-03" to (lifecycle to """onNodeWithTag("local_live_security_warning").performScrollTo().assertIsDisplayed()"""),
            "SAFE-04" to (lifecycle to """onNodeWithTag("local_live_isolation_disclosure").performScrollTo().assertIsDisplayed()"""),
            "SAFE-05" to (local + "protocol/local/ReceiveOnlyTcpBoundaryTest.kt" to "loopbackServerReceivesZeroApplicationBytesAcrossValidStreamEofAndCodecErrors"),
            "SAFE-06" to (lifecycle to "blockedLoopbackReadTearsDownWithin1000msAcrossStopTargetExitBackgroundRotationAndPreventsStaleCodecTags"),
            "SAFE-07" to (truth to "errorAfterValidMapDisplaysErrorStaleWithoutLiveClaim"),
            "SAFE-08" to (common + "LocalReplayViewerTest.kt" to "syntheticAssetReplaySupportsPlayPauseRestartAndVisualPanZoomReset"),
            "SAFE-09" to (truth to "unsupportedCapabilitiesDisabledAndVisiblyLabeledUnsupported"),
            "SAFE-10" to (common + "OfflineLocalMapActivityNavigationTest.kt" to "offlineReplaySurvivesRecreateAndExplicitNavigationHasZeroFallbackOnEmptyAndErrorStreams")
        )
        val audit = File(root, "docs/engineering/UX-001/UX001_CURRENT_UI_AUDIT.md").readText()
        for ((id, detector) in detectors) {
            val (path, symbol) = detector
            assertTrue("Missing signed guarantee $id", "| `$id` |" in audit)
            val before = if (id == "SAFE-08") {
                // The approved clock repair at ddb2f50 preserves the packaged replay scenario.
                val reviewedReplayBlob = "ad89d9e7cffd4873479320a1ae54a31592a6856b"
                assertEquals("$id detector changed", reviewedReplayBlob,
                    git("-C", root.path, "hash-object", "--no-filters", "--", path))
                git("cat-file", "blob", reviewedReplayBlob)
            } else {
                git("show", "4ce0113:$path")
            }
            val stopBefore = """onNodeWithTag("btn_live_stop").performScrollTo().performClick()"""
            val stopAfter = """onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled().performClick()"""
            val approved = if (path == lifecycle) before.replace(stopBefore, stopAfter) else before
            assertEquals("$id detector changed", approved, File(root, path).readText().trimEnd())
            assertTrue("$id missing detector $symbol", symbol in approved)
        }
    }

    @Test fun privateLanAddressPatternsStayWithTheTrustPolicy() {
        val root = File(git("rev-parse", "--show-toplevel"))
        val patternApi = Regex("""\b(?:Regex|toRegex|Pattern\.compile)\s*\(""")
        val dottedAddress = Regex("""(?:192(?:\\+\.|\[\.\])168|(?:10|172)(?:\\+\.|\[\.\])|(?:\\+d|\[0-9\]).{0,55}(?:\\+\.|\[\.\]).{0,55}(?:\\+d|\[0-9\]|\{3\}))""")
        fun hasAddressPattern(source: String) = patternApi.containsMatchIn(source) && dottedAddress.containsMatchIn(source)
        assertTrue(hasAddressPattern("""val duplicate = Regex("192\\.168\\.[0-9]+")"""))
        assertTrue(hasAddressPattern("""val copy = "10[.][0-9]+".toRegex()"""))
        val policy = "app/src/local/java/com/weback/robot/security/LocalLanTrustPolicy.kt"
        assertTrue("Missing positive control", hasAddressPattern(File(root, policy).readText()))
        val formatter = "app/src/main/java/com/weback/robot/app/local/diagnostics/DiagnosticSummaryFormatter.kt"
        // The approved diagnostic privacy filter removes address literals from exported text.
        val redactor = """val address = Regex(""" + "\"\"\"(?:[0-9]{1,3}\\.){3}[0-9]{1,3}\"\"\")"
        val files = File(root, "app/src").walkTopDown().filter {
            it.isFile && it.extension in setOf("kt", "java") && !it.relativeTo(File(root, "app/src")).path.startsWith("test") &&
                !it.relativeTo(File(root, "app/src")).path.startsWith("androidTest")
        }
        val unexpected = files.filter { file ->
            val path = file.relativeTo(root).path
            val source = file.readText()
            path != policy && hasAddressPattern(if (path == formatter) source.replace(redactor, "") else source)
        }.map { it.relativeTo(root).path }.toList()
        assertEquals("Parallel address pattern outside trust policy", emptyList<String>(), unexpected)
    }

    @Test fun mapWithoutAnInspectorHasOneDisabledReservation() {
        val state = MapViewModel.mapToUiState(LocalMapRepositoryState())
        compose.setContent { MapScreen(state, {}, {}, {}, {}) }
        compose.onAllNodesWithTag("obs_diag_reserved_slot").assertCountEquals(1)
        compose.onNodeWithTag("obs_diag_reserved_slot").assertIsNotEnabled()
    }
}
