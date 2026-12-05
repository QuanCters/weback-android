package com.weback.robot.ui.navigation

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import com.weback.robot.WeBackApplication
import com.weback.robot.core.PilotAppContainer
import com.weback.robot.app.pilot.PilotSessionController
import java.io.File
import org.json.JSONObject
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import com.weback.robot.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalizedPilotActionLayoutTest(private val scale: Float) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "scale={0}")
        fun scales() = listOf(arrayOf(1f), arrayOf(1.5f), arrayOf(2f))
    }

    @get:Rule val ui = createEmptyComposeRule()

    @Test @Config(qualifiers = "en-w320dp-h640dp-port-mdpi") fun portrait320() = exercise()
    @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun portrait360() = exercise()
    @Test @Config(qualifiers = "en-w412dp-h915dp-port-mdpi") fun portrait412() = exercise()
    @Test @Config(qualifiers = "en-w640dp-h320dp-land-mdpi") fun landscape320() = exercise()
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun landscape360() = exercise()
    @Test @Config(qualifiers = "en-w915dp-h412dp-land-mdpi") fun landscape412() = exercise()

    private var observation: LocalizedLayoutObservation? = null

    private fun exercise() {
        val original = RuntimeEnvironment.getFontScale()
        RuntimeEnvironment.setFontScale(scale)
        val observer = LocalizedLayoutObservation(scale)
        observation = observer
        try {
            observer.start()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { assertEquals(scale, it.resources.configuration.fontScale, 0f) }
                observer.stage("BEFORE_LANGUAGE_CLICK")
                ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
                observer.stage("AFTER_LANGUAGE_CLICK")
                ui.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
                observer.bindExistingMockController()
                observer.stage("AFTER_PILOT_OPEN")
                val start = "btn_start_mock_pilot"
                measure(start, "Bắt đầu thí điểm mô phỏng ngoại tuyến (dữ liệu giả lập)")
                ui.onNodeWithTag(start).performClick()

                val submit = "btn_pilot_submit_login"
                val cancel = "btn_pilot_cancel_login"
                measure(submit, "Đăng nhập bằng dữ liệu giả lập")
                measure(cancel, "Hủy")
                // Read both input rectangles in the same scroll position.
                val submitTarget = ui.onNodeWithTag(submit).fetchSemanticsNode().touchBoundsInRoot
                val cancelTarget = ui.onNodeWithTag(cancel).fetchSemanticsNode().touchBoundsInRoot
                assertFalse("Submit and Cancel overlap: $submitTarget / $cancelTarget", submitTarget.overlaps(cancelTarget))
                observer.stage("BEFORE_CANCEL")
                ui.onNodeWithTag(cancel).performClick()
                observer.stage("AFTER_CANCEL")
                measure("btn_pilot_emergency_disconnect", "Ngắt kết nối khẩn cấp và xóa dữ liệu")
                measure("btn_pilot_close_sheet", "Đóng")
                ui.onNodeWithTag("btn_pilot_close_sheet").performClick()
                ui.onNodeWithTag("pilot_mode_badge").assertDoesNotExist()
            }
        } catch (failure: Throwable) {
            observer.failure("EXERCISE", failure)
            throw failure
        } finally {
            observer.finish()
            observation = null
            RuntimeEnvironment.setFontScale(original)
        }
    }

    private fun measure(tag: String, label: String) {
        val observer = observation!!
        observer.stage("MEASURE_BEGIN", mapOf("tag" to tag, "label" to label))
        try {
            val button = ui.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().assertHasClickAction()
            observer.stage("BUTTON_SCROLL_DISPLAY_CLICK_ASSERTIONS_RETURNED")
            val buttonNode = button.fetchSemanticsNode()
            val target = buttonNode.touchBoundsInRoot
            observer.operands("BUTTON_TARGET_CAPTURED", mapOf("target" to target.toString(), "buttonNodeId" to buttonNode.id))
            observer.node("BUTTON_TARGET_CONTEXT", buttonNode)
            assertTrue("$tag has a clipped input target: $target", target.width >= 48f && target.height >= 48f)
            observer.stage("TEXT_VISIBILITY_BEGIN")
            val text = ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
            observer.stage("TEXT_VISIBILITY_RETURNED")
            val results = mutableListOf<TextLayoutResult>()
            text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
            val layout = results.single()
            observer.operands("TEXT_LAYOUT_CAPTURED", mapOf("lineCount" to layout.lineCount, "size" to layout.size.toString(),
                "constraints" to layout.layoutInput.constraints.toString(), "text" to layout.layoutInput.text.text))
            assertEquals(label, layout.layoutInput.text.text)
            val node = text.fetchSemanticsNode()
            val visible = node.boundsInRoot.intersect(target)
            val origin = node.positionInRoot
            observer.operands("TEXT_GEOMETRY_CAPTURED", mapOf("textNodeId" to node.id, "visible" to visible.toString(),
                "origin" to origin.toString(), "target" to target.toString()))
            observer.node("TEXT_GEOMETRY_CONTEXT", node)
            for (line in 0 until layout.lineCount) {
                assertFalse(label, layout.isLineEllipsized(line))
                val rect = Rect(layout.getLineLeft(line), layout.getLineTop(line),
                    layout.getLineRight(line), layout.getLineBottom(line)).translate(origin)
                observer.operands("ORIGINAL_LINE_ASSERTION_OPERANDS", mapOf("tag" to tag, "label" to label,
                    "line" to line, "rect" to rect.toString(), "visible" to visible.toString(), "target" to target.toString(),
                    "left" to rect.left, "top" to rect.top, "right" to rect.right, "bottom" to rect.bottom,
                    "visibleLeft" to visible.left, "visibleTop" to visible.top, "visibleRight" to visible.right,
                    "visibleBottom" to visible.bottom, "tolerancePx" to 0.5f,
                    "lineEnd" to layout.getLineEnd(line, visibleEnd = true), "ellipsized" to layout.isLineEllipsized(line)))
                assertTrue("$tag line $line at $rect leaves $visible",
                    rect.left >= visible.left - 0.5f && rect.right <= visible.right + 0.5f &&
                        rect.top >= visible.top - 0.5f && rect.bottom <= visible.bottom + 0.5f)
            }
            assertEquals(label, label.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
            observer.stage("MEASURE_PASSED")
        } catch (failure: Throwable) {
            // Original operands and exception are retained before any new synchronized lookup.
            observer.failure(tag, failure)
            observer.postFailure {
                observer.operands("POST_FAILURE_BUTTON_MATCHES", mapOf("count" to ui.onAllNodesWithTag(tag).fetchSemanticsNodes().also { nodes ->
                    nodes.forEach { observer.node("POST_FAILURE_BUTTON", it) }
                }.size))
                observer.operands("POST_FAILURE_TEXT_MATCHES", mapOf("count" to ui.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().also { nodes ->
                    nodes.forEach { observer.node("POST_FAILURE_TEXT", it) }
                }.size))
            }
            throw failure
        }
    }
}

/** Observation-only, bounded recorder. No application writes, clocks, waits or flow subscriptions. */
private class LocalizedLayoutObservation(private val scale: Float) {
    private val application = RuntimeEnvironment.getApplication() as WeBackApplication
    private val lock = Any()
    private val events = ArrayDeque<Map<String, Any?>>()
    private val errors = mutableListOf<String>()
    private val watched = mutableListOf<Triple<View, ViewTreeObserver.OnGlobalLayoutListener, View.OnAttachStateChangeListener>>()
    private var sequence = 0L
    private var traversal = 0L
    private var dropped = 0L
    private var activity: Activity? = null
    private var controller: PilotSessionController? = null
    private var registered = false
    private var finished = false
    private var originalFailure: String? = null
    private val methods = setOf("portrait320", "portrait360", "portrait412", "landscape320", "landscape360", "landscape412")
    private val method = Throwable().stackTrace.firstOrNull {
        it.className == LocalizedPilotActionLayoutTest::class.java.name && it.methodName in methods
    }?.methodName ?: "UNRESOLVED"
    private val identity = "com.weback.robot.ui.navigation.LocalizedPilotActionLayoutTest#$method[scale=${scale.toString().removeSuffix(".0")}]"
    private val workerId = System.getProperty("org.gradle.test.worker")
    private val executionPhase = System.getenv("LOCALIZED_UI_OBS_PHASE")
    private val output = System.getenv("LOCALIZED_UI_OBS_DIR")?.let { File(it) }
    private val callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(a: Activity, b: Bundle?) { activity = a; watch(a); stage("ACTIVITY_CREATED") }
        override fun onActivityStarted(a: Activity) { activity = a; stage("ACTIVITY_STARTED") }
        override fun onActivityResumed(a: Activity) { activity = a; watch(a); stage("ACTIVITY_RESUMED") }
        override fun onActivityPaused(a: Activity) { stage("ACTIVITY_PAUSED", mapOf("eventActivityId" to System.identityHashCode(a))) }
        override fun onActivityStopped(a: Activity) { stage("ACTIVITY_STOPPED", mapOf("eventActivityId" to System.identityHashCode(a))) }
        override fun onActivitySaveInstanceState(a: Activity, b: Bundle) { stage("ACTIVITY_SAVE_STATE", mapOf("eventActivityId" to System.identityHashCode(a))) }
        override fun onActivityDestroyed(a: Activity) { stage("ACTIVITY_DESTROYED", mapOf("eventActivityId" to System.identityHashCode(a))) }
    }

    private fun safe(name: String, block: () -> Unit) {
        try { block() } catch (error: Throwable) {
            synchronized(lock) { errors.add("$name:${error.javaClass.name}") }
        }
    }

    fun start() = safe("START") {
        if (method == "UNRESOLVED" || output == null) errors.add("MISSING_IDENTITY_OR_OUTPUT")
        if (workerId.isNullOrBlank()) errors.add("MISSING_GRADLE_TEST_WORKER")
        if ((executionPhase != "phase-a" && executionPhase != "phase-b") ||
            output?.parentFile?.name != executionPhase || output?.name != "observations") {
            errors.add("MISSING_OR_CONTRADICTORY_EXECUTION_PHASE")
        }
        application.registerActivityLifecycleCallbacks(callbacks)
        registered = true
        operands("JVM_AND_CASE", mapOf("identity" to identity, "executionPhase" to executionPhase,
            "workerId" to workerId, "workerIdentityBasis" to "Gradle test-worker identifier within execution phase; not OS PID",
            "testClassLoaderId" to System.identityHashCode(LocalizedPilotActionLayoutTest::class.java.classLoader),
            "javaVersion" to System.getProperty("java.version"), "vmVersion" to System.getProperty("java.vm.version"),
            "language" to System.getProperty("user.language"), "country" to System.getProperty("user.country"),
            "defaultLocale" to java.util.Locale.getDefault().toLanguageTag(), "runtimeFontScale" to RuntimeEnvironment.getFontScale(),
            "runtimeQualifiers" to RuntimeEnvironment.getQualifiers(), "scaleParameter" to scale))
    }

    fun bindExistingMockController() = safe("BIND_EXISTING_CONTROLLER") {
        // Only called after the existing pilot UI action; Content already obtained this controller.
        controller = (application.container as PilotAppContainer).offlineMockPilotController
    }

    fun operands(name: String, values: Map<String, Any?> = emptyMap()) = safe("OPERANDS:$name") {
        synchronized(lock) {
            if (events.size == 4096) { events.removeFirst(); dropped++ }
            events.addLast(linkedMapOf("seq" to ++sequence, "nanoTime" to System.nanoTime(),
                "threadId" to Thread.currentThread().id, "stage" to name, "traversalProxy" to traversal) + values)
        }
    }

    fun stage(name: String, values: Map<String, Any?> = emptyMap()) = safe("STAGE:$name") {
        val begin = System.nanoTime()
        val a = activity
        val config = a?.resources?.configuration
        val metrics = a?.resources?.displayMetrics
        val root = a?.window?.peekDecorView()
        val global = android.graphics.Rect()
        val rootVisible = root?.getGlobalVisibleRect(global)
        val c = controller
        val recomposers = Recomposer.runningRecomposers.value.map {
            mapOf("id" to System.identityHashCode(it), "changeCount" to it.changeCount, "hasPendingWork" to it.hasPendingWork)
        }
        operands(name, values + mapOf("sampleBeginNanos" to begin, "sampleEndNanos" to System.nanoTime(),
            "activityId" to a?.let { System.identityHashCode(it) }, "activityDestroyed" to a?.isDestroyed,
            "changingConfigurations" to a?.isChangingConfigurations,
            "localeTags" to config?.locales?.toLanguageTags(), "orientation" to config?.orientation,
            "screenWidthDp" to config?.screenWidthDp, "screenHeightDp" to config?.screenHeightDp,
            "fontScale" to config?.fontScale, "densityDpi" to config?.densityDpi,
            "density" to metrics?.density, "scaledDensity" to metrics?.scaledDensity,
            "rootId" to root?.let { System.identityHashCode(it) }, "rootAttached" to root?.isAttachedToWindow,
            "rootShown" to root?.isShown, "rootVisibility" to root?.visibility,
            "windowVisibility" to root?.windowVisibility, "layoutRequested" to root?.isLayoutRequested,
            "rootWidthPx" to root?.width, "rootHeightPx" to root?.height,
            "rootGlobalVisible" to rootVisible, "rootVisibleRect" to global.toShortString(),
            "modeSample" to c?.pilotModeState?.value?.javaClass?.simpleName,
            "abortSample" to c?.lastAbortReason?.value?.safeCode,
            "lastDisconnectSample" to c?.lastDisconnectResult?.value?.let { mapOf(
                "identity" to System.identityHashCode(it), "networkRevokedImmediately" to it.networkRevokedImmediately,
                "storageCleared" to it.storageCleared, "restoredOfflineSimulator" to it.restoredOfflineSimulator) },
            "stateSampleIsPublicationHook" to false, "recomposersNotMappedToRoots" to recomposers))
    }

    private fun watch(a: Activity) = safe("WATCH") {
        val root = a.window.peekDecorView() ?: return@safe
        if (watched.any { it.first === root }) return@safe
        val layout = ViewTreeObserver.OnGlobalLayoutListener {
            synchronized(lock) { traversal++ }
            stage("VIEW_GLOBAL_LAYOUT_PROXY")
        }
        val attachment = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { stage("ROOT_ATTACHED") }
            override fun onViewDetachedFromWindow(v: View) { stage("ROOT_DETACHED") }
        }
        root.viewTreeObserver.addOnGlobalLayoutListener(layout)
        root.addOnAttachStateChangeListener(attachment)
        watched.add(Triple(root, layout, attachment))
    }

    fun node(name: String, first: SemanticsNode) = safe("NODE:$name") {
        var node: SemanticsNode? = first
        val chain = mutableListOf<Map<String, Any?>>()
        repeat(32) {
            val current = node ?: return@repeat
            val config = current.config
            val axis = if (config.contains(SemanticsProperties.VerticalScrollAxisRange)) config[SemanticsProperties.VerticalScrollAxisRange] else null
            chain.add(mapOf("id" to current.id, "parentId" to current.parent?.id,
                "placed" to current.layoutInfo.isPlaced, "attached" to current.layoutInfo.coordinates.isAttached,
                "boundsInRoot" to current.boundsInRoot.toString(), "boundsInWindow" to current.boundsInWindow.toString(),
                "positionInRoot" to current.positionInRoot.toString(), "size" to current.size.toString(),
                "touchBoundsInRoot" to current.touchBoundsInRoot.toString(),
                "verticalScrollValue" to axis?.value?.invoke(), "verticalScrollMax" to axis?.maxValue?.invoke(),
                "verticalScrollReversed" to axis?.reverseScrolling))
            node = current.parent
        }
        operands(name, mapOf("nodeAndAncestorChain" to chain, "chainLimitReached" to (node != null)))
        stage("${name}_READ_ONLY_CONTEXT")
    }

    fun failure(tag: String, failure: Throwable) {
        if (originalFailure != null) return
        originalFailure = failure.javaClass.name + ": " + failure.message
        operands("ORIGINAL_FAILURE_BEFORE_POST_FAILURE_QUERIES", mapOf("tag" to tag,
            "exceptionType" to failure.javaClass.name, "message" to failure.message, "stack" to failure.stackTraceToString()))
        flush(false)
    }

    fun postFailure(block: () -> Unit) = safe("POST_FAILURE_SNAPSHOT") {
        stage("POST_FAILURE_SNAPSHOT_BEGIN")
        block()
        stage("POST_FAILURE_SNAPSHOT_END")
    }

    fun finish() {
        safe("UNREGISTER") {
            if (registered) application.unregisterActivityLifecycleCallbacks(callbacks)
            watched.forEach { (view, layout, attachment) ->
                if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnGlobalLayoutListener(layout)
                view.removeOnAttachStateChangeListener(attachment)
            }
            watched.clear()
            registered = false
        }
        operands("OBSERVER_FINISHED_BEFORE_FONT_RESTORE")
        finished = true
        flush(true)
    }

    private fun flush(final: Boolean) = safe("FLUSH") {
        val directory = output ?: return@safe
        directory.mkdirs()
        val snapshot = synchronized(lock) { Triple(events.toList(), errors.toList(), dropped) }
        val data = JSONObject(mapOf("schemaVersion" to 1, "identity" to identity,
            "executionPhase" to executionPhase, "workerId" to workerId,
            "workerIdentityBasis" to "Gradle test-worker identifier within execution phase; not OS PID",
            "complete" to (final && finished && !registered && method != "UNRESOLVED" && snapshot.second.isEmpty() && snapshot.third == 0L),
            "errors" to snapshot.second, "droppedEvents" to snapshot.third, "originalFailure" to originalFailure,
            "observationTiming" to "Per-event intervals and proxies; no atomic layout or exact publication-order claim",
            "events" to snapshot.first))
        File(directory, "${method}-scale-${scale.toString().removeSuffix(".0")}.json").writeText(data.toString(2))
    }
}
