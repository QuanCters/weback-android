package com.weback.robot.security

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test

class OBS001AllowedPathsAuditTest {
    private fun paths(vararg args: String) =
        ObsSlice.git(*args).decodeToString().split('\u0000').filter(String::isNotEmpty)

    private fun JsonObject.value(key: String) = getValue(key).jsonPrimitive.content

    private fun permitted(entry: JsonObject, path: String): Boolean {
        val prefix = entry.value("path")
        if (entry.value("kind") == "file") return path == prefix
        if (!path.startsWith(prefix)) return false
        val leaf = path.removePrefix(prefix)
        val names = entry["files"]?.jsonArray ?: return leaf == "traceability.json" ||
            leaf == "OBS001_IMPLEMENTATION_REPORT.md"
        return names.any { it.jsonPrimitive.content == leaf }
    }

    @Test fun everyChangeIsAllocatedToTheInspectorSlice() {
        val rules = Json.parseToJsonElement(ObsSlice.blob(ObsSlice.start,
            "specs/changes/OBS-001/OBS001_ALLOWED_PATHS.json").decodeToString()).jsonObject
        val allowed = rules.getValue("allowed_write_paths").jsonArray.map { it.jsonObject }
        val forbidden = rules.getValue("forbidden_paths").jsonArray.map { it.jsonObject.value("path") }
        val original = paths("ls-tree", "-rz", "--name-only", ObsSlice.start).toSet()
        val end = ObsSlice.reviewedHead
        val changed = if (end == null) {
            paths("diff", "--no-renames", "--name-only", "-z", ObsSlice.start) +
                paths("ls-files", "--others", "--exclude-standard", "-z").filterNot {
                    // The Kotlin daemon creates transient session markers during this very task.
                    it.matches(Regex("""\.kotlin/sessions/kotlin-compiler-[0-9]+\.salive"""))
                }
        } else {
            paths("diff", "--no-renames", "--name-only", "-z", ObsSlice.start, end)
        }
        for (path in changed.toSortedSet()) {
            val entry = allowed.singleOrNull { permitted(it, path) }
            assertTrue("Unallocated OBS path: $path", entry != null)
            val mode = checkNotNull(entry).value("mode")
            val newTest = path !in original && mode == "create_only" &&
                (path.startsWith("app/src/test/") || path.startsWith("app/src/testLocal/"))
            assertTrue("Protected OBS path: $path", newTest || forbidden.none { path.startsWith(it) })
            assertTrue("Edited pre-existing file: $path", mode != "create_only" || path !in original)
            assertTrue("Unselected design alternative: $path",
                !mode.startsWith("conditional_"))
            if (path.endsWith("/LocalMapRepository.kt")) {
                val originalSource = ObsSlice.blob(ObsSlice.start, path).decodeToString()
                val anchor = "    fun validateTargetHost(host: String)"
                val member = listOf(
                    "    /** Serializes a prepared diagnostic clipboard write with session transitions. */",
                    "    internal fun withDiagnosticGeneration(generation: Long, deliver: () -> Unit): Boolean =",
                    "        synchronized(stateLock) {",
                    "            if (closed || _state.value.sessionGeneration != generation) return@synchronized false",
                    "            deliver()",
                    "            true",
                    "        }",
                    "",
                    ""
                ).joinToString("\n")
                org.junit.Assert.assertEquals(originalSource.replace(anchor, member + anchor),
                    ObsSlice.candidate(path).decodeToString())
            }
            // Reading the resulting object also rejects deletion of any allocated path.
            ObsSlice.candidate(path)
        }
    }
}
