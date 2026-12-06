package com.weback.robot.ui.navigation

import android.view.View
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.core.DefaultDispatcherProvider
import com.weback.robot.core.DefaultPilotContainer
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.core.VariantAppContainerFactory
import com.weback.robot.domain.pilot.PilotAbortReason
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.protocol.SimulatorLocateWriter
import com.weback.robot.protocol.SimulatorRobotTransport
import com.weback.robot.security.DiagnosticEvent
import com.weback.robot.security.DiagnosticLogger
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.json.JSONArray
import org.json.JSONObject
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

/** TU-01: correct state-bound oracle is frozen before production RED. No production scheduling changes. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalizedPilotActionInterleavingTest(private val scale: Float, private val schedule: CleanupOrder) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "scale={0},schedule={1}")
        fun parameters(): List<Array<Any>> = listOf(1f, 1.5f, 2f).flatMap { scale ->
            CleanupOrder.values().map { order -> arrayOf<Any>(scale, order) }
        }
    }
    @get:Rule val ui = createEmptyComposeRule()
    private fun exercise(method: String) = DeterministicLayoutFixture(
        ui, scale, schedule,
        "com.weback.robot.ui.navigation.LocalizedPilotActionInterleavingTest#$method[scale=${scaleLabel(scale)},schedule=$schedule]"
    ).execute()
    @Test @Config(qualifiers = "en-w320dp-h640dp-port-mdpi") fun portrait320() = exercise("portrait320")
    @Test @Config(qualifiers = "en-w360dp-h780dp-port-mdpi") fun portrait360() = exercise("portrait360")
    @Test @Config(qualifiers = "en-w412dp-h915dp-port-mdpi") fun portrait412() = exercise("portrait412")
    @Test @Config(qualifiers = "en-w640dp-h320dp-land-mdpi") fun landscape320() = exercise("landscape320")
    @Test @Config(qualifiers = "en-w780dp-h360dp-land-mdpi") fun landscape360() = exercise("landscape360")
    @Test @Config(qualifiers = "en-w915dp-h412dp-land-mdpi") fun landscape412() = exercise("landscape412")
}

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "en-w640dp-h320dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalizedPilotActionInterleavingControlTest {
    @get:Rule val ui = createEmptyComposeRule()
    private fun control(method: String, order: CleanupOrder, injection: InjectedFault = InjectedFault.NONE) =
        DeterministicLayoutFixture(ui, 1f, order,
            "com.weback.robot.ui.navigation.LocalizedPilotActionInterleavingControlTest#$method", injection, true).execute()
    @Test fun completionBeforeOriginalScroll() = control("completionBeforeOriginalScroll", CleanupOrder.A_BEFORE_TARGET)
    @Test fun pendingThroughEmergencyMeasurement() = control("pendingThroughEmergencyMeasurement", CleanupOrder.C_AFTER_MEASUREMENT)
    @Test fun rejectPrematureRelease() = control("rejectPrematureRelease", CleanupOrder.C_AFTER_MEASUREMENT, InjectedFault.EARLY_RELEASE)
    @Test fun rejectOmittedRelease() = control("rejectOmittedRelease", CleanupOrder.A_BEFORE_TARGET, InjectedFault.OMIT_RELEASE)
    @Test fun rejectForeignCompletionReceipt() = control("rejectForeignCompletionReceipt", CleanupOrder.A_BEFORE_TARGET, InjectedFault.FOREIGN_RECEIPT)
    @Test fun rejectUnexpectedCompanionState() = control("rejectUnexpectedCompanionState", CleanupOrder.A_BEFORE_TARGET, InjectedFault.COMPANION_DELTA)
    @Test fun rejectStalePreLanguageRoot() = control("rejectStalePreLanguageRoot", CleanupOrder.A_BEFORE_TARGET, InjectedFault.STALE_ROOT)
    @Test fun rejectMutatedContainmentOperand() = control("rejectMutatedContainmentOperand", CleanupOrder.A_BEFORE_TARGET, InjectedFault.OPERAND_FAULT)
    @Test fun preserveInjectedFailureAndCleanup() = control("preserveInjectedFailureAndCleanup", CleanupOrder.C_AFTER_MEASUREMENT, InjectedFault.EARLY_REJECTION)
    @Test fun rejectMixedStateReceiptAtVisibilityBoundary() = control("rejectMixedStateReceiptAtVisibilityBoundary", CleanupOrder.C_AFTER_MEASUREMENT, InjectedFault.MIXED_VISIBILITY)
    @Test fun rejectMixedStateReceiptAtGeometryBoundary() = control("rejectMixedStateReceiptAtGeometryBoundary", CleanupOrder.C_AFTER_MEASUREMENT, InjectedFault.MIXED_GEOMETRY)
    @Test fun rejectCoincidentGeometryFromDifferentState() = control("rejectCoincidentGeometryFromDifferentState", CleanupOrder.C_AFTER_MEASUREMENT, InjectedFault.COINCIDENT_GEOMETRY)
    @Test fun rejectReverseStateReceiptAtGeometryBoundary() = control("rejectReverseStateReceiptAtGeometryBoundary", CleanupOrder.C_AFTER_MEASUREMENT, InjectedFault.REVERSE_STATE)
    @Test fun rejectUnrenderedCompletionReceipt() = control("rejectUnrenderedCompletionReceipt", CleanupOrder.C_AFTER_MEASUREMENT, InjectedFault.UNRENDERED_COMPLETION)
    @Test fun rejectReleaseInsideWholeMeasurement() = control("rejectReleaseInsideWholeMeasurement", CleanupOrder.C_AFTER_MEASUREMENT, InjectedFault.RELEASE_INSIDE_TRANSACTION)
}

enum class CleanupOrder { A_BEFORE_TARGET, B1_TRANSITION_VISIBILITY, B2_TRANSITION_CONTAINMENT, C_AFTER_MEASUREMENT }
internal enum class InjectedFault(val expectedCode: String?) {
    NONE(null), EARLY_RELEASE("WRONG_COMPLETION_ORDER"), OMIT_RELEASE("MISSING_PRODUCTION_COMPLETION"),
    FOREIGN_RECEIPT("FOREIGN_CASE_RECEIPT"), COMPANION_DELTA("UNEXPECTED_COMPANION_STATE"),
    STALE_ROOT("STALE_ACTIVITY_ROOT"), OPERAND_FAULT("INJECTED_CONTAINMENT_REJECTED"),
    EARLY_REJECTION("INJECTED_EARLY_REJECTION"),
    MIXED_VISIBILITY("MIXED_STATE_RECEIPT"), MIXED_GEOMETRY("MIXED_STATE_RECEIPT"),
    COINCIDENT_GEOMETRY("MIXED_STATE_RECEIPT"), REVERSE_STATE("MIXED_STATE_RECEIPT"),
    UNRENDERED_COMPLETION("RENDERED_STATE_MISMATCH"),
    RELEASE_INSIDE_TRANSACTION("STATE_CHANGED_DURING_TRANSACTION")
}
private class ControlFailure(val code: String, detail: String) : AssertionError("$code: $detail")
private data class RootReceipt(val activity: MainActivity, val root: View, val configuration: String)
private data class CompletionReceipt(val owner: Any, val controller: Any, val boundary: String)
private data class PublicState(
    val mode: String, val abort: String?, val generation: Long, val authorized: Boolean,
    val cleanup: Boolean, val incomplete: Boolean, val operation: Boolean, val remaining: Long,
    val session: String, val inventory: String, val selected: String?, val connection: String,
    val result: Boolean, val completionEvents: Int
) {
    fun companion(): List<Any?> = listOf(mode, abort, generation, authorized, operation, remaining, session, inventory, selected, connection)
}
private enum class DeclaredState { READY, PENDING, COMPLETED }
private data class UiBinding(val owner: Any, val controller: Any, val phase: DeclaredState,
    val producer: PublicState, val root: RootReceipt, val rendered: List<String>, val transaction: Any)
private data class BoundGeometry(val binding: UiBinding, val geometry: Geometry)
private data class LineOperands(val left: Float, val top: Float, val right: Float, val bottom: Float,
    val ellipsized: Boolean, val end: Int)
private data class Geometry(val target: Rect, val visible: Rect, val text: String,
    val lines: List<LineOperands>, val placed: Boolean, val attached: Boolean)
internal fun scaleLabel(value: Float): String = if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString()

@OptIn(ExperimentalCoroutinesApi::class)
internal class DeterministicLayoutFixture(
    private val ui: ComposeTestRule, private val scale: Float, private val order: CleanupOrder,
    private val identity: String, private val fault: InjectedFault = InjectedFault.NONE,
    private val isControl: Boolean = false
) {
    private val token = Any()
    private val scheduler = TestCoroutineScheduler()
    private val standard = StandardTestDispatcher(scheduler)
    private val normal = DefaultDispatcherProvider()
    private val dispatchers = object : DispatcherProvider {
        override val main: CoroutineDispatcher = normal.main
        override val io: CoroutineDispatcher = normal.io
        override val default: CoroutineDispatcher = standard
    }
    private val logLock = Any()
    private val log = mutableListOf<DiagnosticEvent>()
    private val logger = object : DiagnosticLogger {
        override fun log(event: DiagnosticEvent) { synchronized(logLock) {
            if (log.size >= 128) throw ControlFailure("DIAGNOSTIC_OVERFLOW", identity)
            log.add(event)
        } }
    }
    private val evidence = JSONObject().put("identity", identity).put("schedule", order.name)
        .put("controlstatus", if (isControl) "FAIL" else "NOT_APPLICABLE")
    private val milestones = JSONArray()
    private val measurements = JSONArray()
    private val errors = JSONArray()
    private val stages = mutableListOf<String>()
    private val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
    private lateinit var container: DefaultPilotContainer
    private lateinit var currentRoot: RootReceipt
    private var scenario: ActivityScenario<MainActivity>? = null
    private var expectedThrowable: Throwable? = null
    private var released = false
    private var cleanupSuccess = false
    private var cancelReached = false
    private var expectedRejected = false

    fun execute() {
        val originalFont = RuntimeEnvironment.getFontScale()
        val originalLocale = app.sessionUiLocale
        var failure: Throwable? = null
        try {
            assertTrue("Main dispatcher changed", dispatchers.main === normal.main)
            assertTrue("IO dispatcher changed", dispatchers.io === normal.io)
            RuntimeEnvironment.setFontScale(scale)
            // These are the exact unchanged Debug factory arguments. The simulator retains its own normal dispatchers.
            container = DefaultPilotContainer(dispatcherProvider = dispatchers, context = app,
                diagnosticLogger = logger, robotTransportProvider = {
                    SimulatorRobotTransport(settingsProfile = SimulatorSettingsProfile(
                        supportsWater = true, tankPresent = true, initialSoundEnabled = false),
                        locateWriter = SimulatorLocateWriter { _, reply -> reply(true) })
                })
            app.replaceContainerForTesting(container)
            scenario = ActivityScenario.launch(MainActivity::class.java)
            val preLanguage = rootReceipt()
            scenario!!.onActivity { assertEquals(scale, it.resources.configuration.fontScale, 0f) }
            bootstrapDrain("ACTIVITY_BOOTSTRAP")
            ui.onNodeWithText("Tiếng Việt").performScrollTo().performClick()
            ui.waitForIdle()
            currentRoot = rootReceipt()
            evidence.put("configuration", currentRoot.configuration).put("rootBinding", JSONObject()
                .put("preLanguageActivityProxy", System.identityHashCode(preLanguage.activity))
                .put("preLanguageRootProxy", System.identityHashCode(preLanguage.root))
                .put("currentActivityProxy", System.identityHashCode(currentRoot.activity))
                .put("currentRootProxy", System.identityHashCode(currentRoot.root))
                .put("actualActivityReferenceChanged", currentRoot.activity !== preLanguage.activity)
                .put("note", "Proxy numbers are labels only; eligibility compares actual references/configuration."))
            requireControl(currentRoot.activity !== preLanguage.activity, "LANGUAGE_RECREATION_NOT_REACHED")
            requireControl(currentRoot.configuration.startsWith("vi|"), "LANGUAGE_NOT_VIETNAMESE")
            bootstrapDrain("LANGUAGE_BOOTSTRAP")
            ui.onNodeWithTag("btn_open_pilot_readiness").performScrollTo().performClick()
            measure("btn_start_mock_pilot", "Bắt đầu thí điểm mô phỏng ngoại tuyến (dữ liệu giả lập)")
            ui.onNodeWithTag("btn_start_mock_pilot").performClick()
            bootstrapDrain("AUTHORIZED_BOOTSTRAP")
            requireControl(container.offlineMockAuthorizationGate.isAuthorized, "MOCK_NOT_AUTHORIZED")
            requireControl(!container.offlineMockAuthorizationGate.hasInFlightOrIncompleteCleanup(), "PRIOR_CLEANUP")
            requireControl(container.offlineMockPilotController.lastDisconnectResult.value == null, "PRIOR_RESULT")
            requireControl(state().completionEvents == 0, "PRIOR_COMPLETION_EVENT")
            requireControl(container.offlineMockPilotController.pilotModeState.value is PilotModeState.AuthorizedReady, "WRONG_READY_MODE")
            measure("btn_pilot_submit_login", "Đăng nhập bằng dữ liệu giả lập")
            measure("btn_pilot_cancel_login", "Hủy")
            val submit = ui.onNodeWithTag("btn_pilot_submit_login").fetchSemanticsNode().touchBoundsInRoot
            val cancel = ui.onNodeWithTag("btn_pilot_cancel_login").fetchSemanticsNode().touchBoundsInRoot
            assertFalse("Submit and Cancel overlap: $submit / $cancel", submit.overlaps(cancel))
            ui.onNodeWithTag("btn_pilot_cancel_login").performClick()
            cancelReached = true
            checkRoot(currentRoot)
            requirePending()
            mark("C")
            if (fault == InjectedFault.STALE_ROOT) injected("STALE_ACTIVITY_ROOT") { checkRoot(preLanguage) }
            if (fault == InjectedFault.EARLY_REJECTION) injected("INJECTED_EARLY_REJECTION") {
                throw ControlFailure("INJECTED_EARLY_REJECTION", "distinguished original early rejection")
            }
            if (fault == InjectedFault.EARLY_RELEASE) {
                release("PREMATURE")
                injected("WRONG_COMPLETION_ORDER") { requirePending("WRONG_COMPLETION_ORDER") }
            }
            // All six new controls traverse genuine pending -> production completion -> rendered completed
            // captures. Only explicitly labelled copied receipt operands are corrupted, never production state.
            if (fault in BINDING_FAULTS) exerciseBindingControl()
            if (order == CleanupOrder.A_BEFORE_TARGET) release("BEFORE_TARGET")
            measure(EMERGENCY, EMERGENCY_LABEL, true)
            if (order == CleanupOrder.C_AFTER_MEASUREMENT) release("AFTER_EMERGENCY")
            verifyOrder()
            // TU-01 adds a genuine product obligation after completion, with no second scroll.
            // The retained C positive control proves the old pending-measurement obligation only;
            // matrix C independently enforces the new no-rescroll product contract.
            if (!isControl && order == CleanupOrder.C_AFTER_MEASUREMENT) {
                measure(EMERGENCY, EMERGENCY_LABEL, scroll = false)
                evidence.put("tu01NoRescrollVerified", true)
            }
            measure("btn_pilot_close_sheet", "Đóng")
            ui.onNodeWithTag("btn_pilot_close_sheet").performClick()
            ui.onNodeWithTag("pilot_mode_badge").assertDoesNotExist()
            evidence.put("classification", if (isControl) "CONTROL_POSITIVE_PASS" else "DETERMINISTIC_CASE_PASS")
        } catch (t: Throwable) {
            failure = t
            // Original operands are already appended before their assertions. Preserve original Throwable before later queries.
            evidence.put("originalFailure", throwable(t)).put("failureBoundary", stages.lastOrNull())
            if (fault != InjectedFault.NONE && t === expectedThrowable) {
                expectedRejected = true
                val cf = t as ControlFailure
                evidence.put("expectedRejection", JSONObject().put("code", cf.code)
                    .put("type", t.javaClass.name).put("message", t.message))
                evidence.put("classification", "EXPECTED_CONTROL_REJECTION")
            } else {
                errors.put(throwable(t))
                evidence.put("classification", when {
                    t is ControlFailure && t.code in setOf("STALE_ACTIVITY_ROOT", "LANGUAGE_RECREATION_NOT_REACHED", "LANGUAGE_NOT_VIETNAMESE") -> "LIFECYCLE_CONFIG_NONPASS"
                    t is ControlFailure -> "CONTROL_FAILURE"
                    else -> "ASSERTION_NONPASS"
                })
                if (::container.isInitialized && ::currentRoot.isInitialized) {
                    try { recordGeometry("LATER_POST_FAILURE", captureCoherent(EMERGENCY, EMERGENCY_LABEL, "LATER_POST_FAILURE")) }
                    catch (later: Throwable) { evidence.put("laterContextFailure", throwable(later)) }
                }
            }
        } finally {
            // Every owned cleanup/restoration step is attempted even if an earlier step fails.
            // Keep the original assertion/control Throwable primary; cleanup uncertainty remains NONPASS.
            cleanupSuccess = true
            val cleanupFailures = JSONArray()
            fun cleanupStep(stage: String, action: () -> Unit) {
                try { action() }
                catch (cleanup: Throwable) {
                    cleanupSuccess = false
                    val detail = throwable(cleanup).put("cleanupStage", stage)
                    errors.put(detail); cleanupFailures.put(detail)
                    if (failure == null) failure = cleanup
                    else if (failure !== cleanup) failure!!.addSuppressed(cleanup)
                }
            }
            cleanupStep("FINISH_OWNED_WORK") { finishOwnedWork() }
            cleanupStep("CLOSE_ACTIVITY") { scenario?.close() }
            cleanupStep("CLOSE_CONTAINER") { if (::container.isInitialized) container.close() }
            cleanupStep("DELIVER_CANCELLATION") {
                val beforeCancellationDelivery = scheduler.currentTime
                scheduler.runCurrent() // finite cancellation delivery only; never advances virtual time
                requireControl(scheduler.currentTime == beforeCancellationDelivery, "VIRTUAL_TIME_ADVANCED")
            }
            cleanupStep("RESTORE_LOCALE") { app.sessionUiLocale = originalLocale }
            cleanupStep("RESTORE_FONT") { RuntimeEnvironment.setFontScale(originalFont) }
            cleanupStep("RESTORE_FACTORY") { app.replaceContainerForTesting(VariantAppContainerFactory.create(app)) }
            if (cleanupSuccess) cleanupStep("RECORD_OWNED_CLOSURE") {
                record("OWNED_CONTAINER_CLOSED", JSONObject().put("closeReturned", true)
                    .put("activityCloseReturned", true).put("schedulerTimeUnchanged", true))
            }
            evidence.put("cleanupFailures", cleanupFailures)
            if (fault != InjectedFault.NONE && !expectedRejected && failure == null) {
                failure = ControlFailure("NEGATIVE_CONTROL_NOT_REJECTED", fault.name)
                errors.put(throwable(failure!!))
            }
            evidence.put("complete", true).put("cleanup_success", cleanupSuccess)
                .put("milestones", milestones).put("measurements", measurements).put("errors", errors)
                .put("schedulerTime", scheduler.currentTime)
            if (isControl) evidence.put("controlstatus", if (cleanupSuccess && errors.length() == 0 &&
                    (fault == InjectedFault.NONE || expectedRejected)) "PASS" else "FAIL")
            cleanupStep("PERSIST_CASE_EVIDENCE") {
                val output = System.getenv("WE_BACK_DETERMINISTIC_EVIDENCE_DIR")
                    ?: throw ControlFailure("EVIDENCE_DIRECTORY_NOT_CONFIGURED", identity)
                val directory = File(output); require(directory.isDirectory || directory.mkdirs())
                val file = File(directory, identity.replace(Regex("[^A-Za-z0-9_.-]"), "_y_") + ".json")
                require(!file.exists()) { "Duplicate case evidence: $identity" }
                file.writeText(evidence.toString(2))
            }
        }
        if (failure != null && !(expectedRejected && cleanupSuccess && errors.length() == 0)) throw failure!!
    }

    private fun bootstrapDrain(stage: String) {
        val before = scheduler.currentTime
        scheduler.runCurrent()
        requireControl(scheduler.currentTime == before, "VIRTUAL_TIME_ADVANCED")
        mark(stage)
    }
    private fun rootReceipt(): RootReceipt {
        var result: RootReceipt? = null
        scenario!!.onActivity { activity ->
            val c = activity.resources.configuration
            result = RootReceipt(activity, activity.window.decorView,
                "${c.locales[0].language}|${c.screenWidthDp}|${c.screenHeightDp}|${c.orientation}|${c.densityDpi}|${c.fontScale}")
        }
        return result!!
    }
    private fun checkRoot(receipt: RootReceipt) {
        val actual = rootReceipt()
        requireControl(receipt.activity === actual.activity && receipt.root === actual.root &&
            receipt.configuration == actual.configuration && actual.root.isAttachedToWindow,
            "STALE_ACTIVITY_ROOT")
    }
    private fun state(): PublicState {
        val c = container.offlineMockPilotController
        val g = container.offlineMockAuthorizationGate
        return PublicState(c.pilotModeState.value.javaClass.simpleName, c.lastAbortReason.value?.safeCode,
            g.currentGeneration(), g.isAuthorized, g.hasInFlightOrIncompleteCleanup(), g.hasIncompleteCleanup(),
            c.isOperationInFlight.value, c.remainingObservationMs.value, c.sessionState.value.javaClass.simpleName,
            c.inventoryState.value.javaClass.simpleName, c.selectedDevice.value?.thingName,
            c.connectionState.value.javaClass.simpleName, c.lastDisconnectResult.value != null,
            synchronized(logLock) { log.count { it.category == "PILOT_EMERGENCY_DISCONNECT" } })
    }
    private fun requirePending(code: String = "CLEANUP_NOT_PENDING") {
        val s = state()
        requireControl(!s.authorized && !s.operation && s.remaining == 0L && s.mode == "OfflineDefault" &&
            s.abort == PilotAbortReason.UserEmergencyDisconnect.safeCode && s.cleanup && !s.result && s.completionEvents == 0, code)
    }
    private fun release(boundary: String) {
        requireControl(!released, "DUPLICATE_RELEASE")
        requirePending()
        checkRoot(currentRoot)
        val before = state()
        mark("RELEASE_BEGIN:$boundary")
        val beforeTime = scheduler.currentTime
        if (fault != InjectedFault.OMIT_RELEASE) scheduler.runCurrent()
        val after = state()
        mark("RELEASE_END:$boundary")
        requireControl(scheduler.currentTime == beforeTime, "VIRTUAL_TIME_ADVANCED")
        val receipt = CompletionReceipt(if (fault == InjectedFault.FOREIGN_RECEIPT) Any() else token,
            container.offlineMockPilotController, boundary)
        if (fault == InjectedFault.OMIT_RELEASE) injected("MISSING_PRODUCTION_COMPLETION") { verifyCompletion(before, after, receipt) }
        if (fault == InjectedFault.FOREIGN_RECEIPT) injected("FOREIGN_CASE_RECEIPT") { verifyCompletion(before, after, receipt) }
        if (fault == InjectedFault.COMPANION_DELTA) injected("UNEXPECTED_COMPANION_STATE") {
            verifyCompletion(before, after.copy(mode = "deliberately-invalid-control-copy"), receipt)
        }
        verifyCompletion(before, after, receipt)
        released = true
        mark("F:$boundary")
    }
    private fun verifyCompletion(before: PublicState, after: PublicState, receipt: CompletionReceipt) {
        requireControl(receipt.owner === token && receipt.controller === container.offlineMockPilotController, "FOREIGN_CASE_RECEIPT")
        requireControl(after.result && after.completionEvents == 1 && !after.cleanup && !after.incomplete, "MISSING_PRODUCTION_COMPLETION")
        requireControl(before.companion() == after.companion(), "UNEXPECTED_COMPANION_STATE")
        checkRoot(currentRoot)
        val result = container.offlineMockPilotController.lastDisconnectResult.value!!
        requireControl(result.networkRevokedImmediately && result.storageCleared && result.restoredOfflineSimulator &&
            !result.serverSideTokenRevocationClaimed, "WRONG_PRODUCTION_COMPLETION_RESULT")
        requireControl(synchronized(logLock) { log.single { it.category == "PILOT_EMERGENCY_DISCONNECT" }.errorCategory } ==
            PilotAbortReason.UserEmergencyDisconnect.safeCode, "WRONG_COMPLETION_EVENT")
    }
    private fun verifyOrder() {
        val expected = when (order) {
            CleanupOrder.A_BEFORE_TARGET -> listOf("C", "F:BEFORE_TARGET", "T", "V", "L", "G", "E")
            CleanupOrder.B1_TRANSITION_VISIBILITY -> listOf("C", "T", "F:AFTER_TARGET", "V", "L", "G", "E")
            CleanupOrder.B2_TRANSITION_CONTAINMENT -> listOf("C", "T", "V", "L", "F:AFTER_LAYOUT", "G", "E")
            CleanupOrder.C_AFTER_MEASUREMENT -> listOf("C", "T", "V", "L", "G", "E", "F:AFTER_EMERGENCY")
        }
        requireControl(stages.filter { it in expected } == expected, "WRONG_COMPLETION_ORDER")
        requireControl(released && state().result, "MISSING_PRODUCTION_COMPLETION")
        evidence.put("verifiedOrdering", JSONArray(expected))
    }
    private fun measure(tag: String, label: String, emergency: Boolean = false, scroll: Boolean = true) {
        val transition = emergency && order in setOf(CleanupOrder.B1_TRANSITION_VISIBILITY, CleanupOrder.B2_TRANSITION_CONTAINMENT)
        // Every B probe first completes ALL pending-state obligations. The subsequent probe is
        // explicitly cross-state, with independently captured completed-state geometry, never a hybrid.
        measureWhole(tag, label, scroll, boundaries = emergency && !transition)
        if (transition) transitionProbe(tag, label)
    }
    private fun measureWhole(tag: String, label: String, scroll: Boolean, boundaries: Boolean = false) {
        val button = ui.onNodeWithTag(tag)
        if (scroll) button.performScrollTo()
        val before = captureBound(tag, label, "WHOLE_BEFORE:$tag")
        recordGeometry("CONTEMPORANEOUS_WHOLE:$tag", before.geometry)
        if (boundaries) mark("T") // actual target operand from this whole capture
        button.assertIsDisplayed().assertHasClickAction()
        assertGeometry(tag, label, before.geometry)
        val text = ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        if (boundaries) mark("V") // actual built-in visibility assertion just returned
        val results = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        record("ORIGINAL_TEXT_LAYOUT:$tag", JSONObject().put("text", layout.layoutInput.text.text)
            .put("lineCount", layout.lineCount).put("size", layout.size.toString()))
        assertEquals(label, layout.layoutInput.text.text)
        if (boundaries) mark("L") // actual original text-layout action just returned
        val after = captureBound(tag, label, "WHOLE_AFTER:$tag")
        if (boundaries) mark("G") // all geometry is from this ONE second UI-owned capture
        requireControl(before.binding.phase == after.binding.phase && before.binding.producer == after.binding.producer &&
            before.binding.root == after.binding.root, "STATE_CHANGED_DURING_TRANSACTION")
        recordGeometry("ORIGINAL_OPERANDS:$tag", after.geometry)
        assertGeometry(tag, label, after.geometry) // never combine before-target with after-lines
        if (boundaries && fault == InjectedFault.OPERAND_FAULT) {
            val invalid = after.geometry.copy(lines = after.geometry.lines.mapIndexed { i, line ->
                if (i == 0) line.copy(left = after.geometry.visible.left - 1f) else line
            })
            recordGeometry("DELIBERATE_COPIED_OPERAND_FAULT", invalid)
            try { assertGeometry(tag, label, invalid) }
            catch (injectedAssertion: AssertionError) {
                val rejected = ControlFailure("INJECTED_CONTAINMENT_REJECTED", "same predicate rejected copied left=visibleLeft-1px")
                rejected.initCause(injectedAssertion); expectedThrowable = rejected; throw rejected
            }
            throw ControlFailure("NEGATIVE_CONTROL_NOT_REJECTED", "mutated containment operand")
        }
        if (boundaries) mark("E")
    }
    private fun transitionProbe(tag: String, label: String) {
        val target = captureBound(tag, label, "ACTUAL_TRANSITION_TARGET_RECEIPT")
        recordGeometry("PROBE_PENDING_TARGET", target.geometry)
        mark("T")
        if (order == CleanupOrder.B1_TRANSITION_VISIBILITY) release("AFTER_TARGET")
        // Capture actual current operands before any visibility assertion can throw.
        val atVisibility = captureBound(tag, label, "ACTUAL_TRANSITION_VISIBILITY_RECEIPT")
        recordGeometry("PROBE_VISIBILITY_OPERANDS", atVisibility.geometry)
        ui.onNodeWithTag(tag).assertIsDisplayed().assertHasClickAction()
        val text = ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        mark("V")
        val results = mutableListOf<TextLayoutResult>()
        text.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        val layout = results.single()
        record("ACTUAL_TRANSITION_LAYOUT_RECEIPT", JSONObject().put("text", layout.layoutInput.text.text)
            .put("lineCount", layout.lineCount).put("size", layout.size.toString())
            .put("state", state().toString()))
        assertEquals(label, layout.layoutInput.text.text)
        mark("L")
        if (order == CleanupOrder.B2_TRANSITION_CONTAINMENT) release("AFTER_LAYOUT")
        val completed = captureBound(tag, label, "ACTUAL_COMPLETED_TRANSITION_GEOMETRY")
        mark("G")
        recordGeometry("TU01_COMPLETED_NO_RESCROLL", completed.geometry)
        requireControl(completed.binding.phase == DeclaredState.COMPLETED, "MISSING_PRODUCTION_COMPLETION")
        ui.onNodeWithTag(tag).assertIsDisplayed().assertHasClickAction()
        ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        assertGeometry(tag, label, completed.geometry)
        mark("E")
        evidence.put("tu01NoRescrollVerified", true)
    }
    private fun declaredState(): DeclaredState = when {
        !cancelReached -> DeclaredState.READY
        state().result -> DeclaredState.COMPLETED
        else -> DeclaredState.PENDING
    }
    private fun renderedStatus(): List<String> {
        if (!cancelReached) return emptyList()
        val status = ui.onNodeWithTag("pilot_disconnect_status").fetchSemanticsNode()
        requireControl(status.layoutInfo.isPlaced && status.layoutInfo.coordinates.isAttached,
            "RENDERED_STATUS_NOT_ATTACHED")
        return status.config[SemanticsProperties.Text].map { it.text }
    }
    private fun verifyRendered(binding: UiBinding) {
        val expected = when (binding.phase) {
            DeclaredState.READY -> emptyList()
            DeclaredState.PENDING -> listOf(ABORT_TEXT)
            DeclaredState.COMPLETED -> listOf(ABORT_TEXT, COMPLETION_TEXT)
        }
        requireControl(binding.rendered == expected, "RENDERED_STATE_MISMATCH")
        if (binding.phase == DeclaredState.PENDING) {
            requireControl(!binding.producer.result && binding.producer.cleanup &&
                binding.producer.completionEvents == 0, "RENDERED_STATE_MISMATCH")
        }
        if (binding.phase == DeclaredState.COMPLETED) {
            requireControl(binding.producer.result && !binding.producer.cleanup &&
                !binding.producer.incomplete && binding.producer.completionEvents == 1,
                "RENDERED_STATE_MISMATCH")
        }
    }
    private fun verifyTransactionEnd(begin: UiBinding, end: UiBinding) {
        requireControl(begin == end, "STATE_CHANGED_DURING_TRANSACTION")
    }
    private fun validateReceipts(target: BoundGeometry, layout: BoundGeometry, node: BoundGeometry): Geometry {
        // This exact validator is used by every successful capture/measurement and all six faults.
        requireControl(target.binding.owner === token && layout.binding.owner === token && node.binding.owner === token &&
            target.binding.controller === container.offlineMockPilotController &&
            layout.binding.controller === container.offlineMockPilotController &&
            node.binding.controller === container.offlineMockPilotController, "FOREIGN_CASE_RECEIPT")
        requireControl(target.binding == layout.binding && layout.binding == node.binding, "MIXED_STATE_RECEIPT")
        verifyRendered(target.binding)
        checkRoot(target.binding.root)
        return node.geometry // all asserted numeric operands come from ONE actual UI-owned capture
    }
    private fun captureBound(tag: String, label: String, stage: String, interrupt: (() -> Unit)? = null): BoundGeometry {
        // Synchronizing queries stay outside the callback. No nested test API or layout forcing.
        val button = ui.onNodeWithTag(tag).fetchSemanticsNode()
        val text = ui.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
        val rendered = renderedStatus()
        val statusNode = if (cancelReached) ui.onNodeWithTag("pilot_disconnect_status").fetchSemanticsNode() else null
        val transaction = Any()
        val before = UiBinding(token, container.offlineMockPilotController, declaredState(), state(), rootReceipt(), rendered, transaction)
        checkRoot(before.root)
        var captured: Geometry? = null
        ui.runOnIdle {
            if (statusNode != null) {
                requireControl(statusNode.layoutInfo.isPlaced && statusNode.layoutInfo.coordinates.isAttached,
                    "RENDERED_STATUS_NOT_ATTACHED")
                requireControl(statusNode.config[SemanticsProperties.Text].map { it.text } == rendered,
                    "RENDERED_STATE_MISMATCH")
            }
            val values = mutableListOf<TextLayoutResult>()
            val action = text.config[SemanticsActions.GetTextLayoutResult].action
                ?: throw ControlFailure("MISSING_TEXT_LAYOUT_ACTION", stage)
            requireControl(action(values), "TEXT_LAYOUT_ACTION_REJECTED")
            val layout = values.single()
            val target = button.touchBoundsInRoot
            val visible = text.boundsInRoot.intersect(target)
            val origin = text.positionInRoot
            captured = Geometry(target, visible, layout.layoutInput.text.text,
                (0 until layout.lineCount).map { line ->
                    val rect = Rect(layout.getLineLeft(line), layout.getLineTop(line), layout.getLineRight(line), layout.getLineBottom(line)).translate(origin)
                    LineOperands(rect.left, rect.top, rect.right, rect.bottom, layout.isLineEllipsized(line), layout.getLineEnd(line, visibleEnd = true))
                }, button.layoutInfo.isPlaced && text.layoutInfo.isPlaced,
                button.layoutInfo.coordinates.isAttached && text.layoutInfo.coordinates.isAttached)
        }
        // An explicit negative control can complete real cleanup while this SAME transaction is open.
        // Normal product measurements never supply this hook; it is test-only oracle fault injection.
        interrupt?.invoke()
        val after = UiBinding(token, container.offlineMockPilotController, declaredState(), state(), rootReceipt(), renderedStatus(), transaction)
        verifyTransactionEnd(before, after)
        val result = BoundGeometry(before, captured!!)
        validateReceipts(result, result, result)
        record(stage, JSONObject().put("declaredState", before.phase.name).put("producer", before.producer.toString())
            .put("rendered", JSONArray(before.rendered)).put("rootConfiguration", before.root.configuration)
            .put("actualControllerBound", before.controller === container.offlineMockPilotController)
            .put("transactionStable", true))
        return result
    }
    private fun captureCoherent(tag: String, label: String, stage: String): Geometry = captureBound(tag, label, stage).geometry
    private fun exerciseBindingControl(): Nothing {
        ui.onNodeWithTag(EMERGENCY).performScrollTo().assertIsDisplayed().assertHasClickAction()
        val pending = captureBound(EMERGENCY, EMERGENCY_LABEL, "ACTUAL_PENDING_CONTROL_CAPTURE")
        assertGeometry(EMERGENCY, EMERGENCY_LABEL, pending.geometry)
        mark("CONTROL_REAL_PENDING")
        if (fault == InjectedFault.RELEASE_INSIDE_TRANSACTION) {
            injected("STATE_CHANGED_DURING_TRANSACTION") {
                captureBound(EMERGENCY, EMERGENCY_LABEL, "ACTUAL_INTERRUPTED_TRANSACTION") {
                    release("CONTROL_INSIDE_OPEN_TRANSACTION")
                }
            }
        }
        release("CONTROL_AFTER_PENDING_CAPTURE")
        val completed = captureBound(EMERGENCY, EMERGENCY_LABEL, "ACTUAL_COMPLETED_CONTROL_CAPTURE")
        recordGeometry("CONTROL_ACTUAL_COMPLETED_UNASSERTED_PRODUCT_GEOMETRY", completed.geometry)
        record("LABELLED_RECEIPT_FAULT", JSONObject().put("fault", fault.name)
            .put("actualPendingBinding", pending.binding.producer.toString())
            .put("actualCompletedBinding", completed.binding.producer.toString())
            .put("note", "Copied receipt fault only; no production state or scheduler fabrication"))
        injected(fault.expectedCode!!) {
            when (fault) {
                InjectedFault.MIXED_VISIBILITY -> validateReceipts(pending, completed, completed)
                InjectedFault.MIXED_GEOMETRY -> validateReceipts(pending, pending, completed)
                InjectedFault.COINCIDENT_GEOMETRY -> validateReceipts(pending, completed.copy(geometry = pending.geometry), completed.copy(geometry = pending.geometry))
                InjectedFault.REVERSE_STATE -> validateReceipts(completed, completed, pending)
                InjectedFault.UNRENDERED_COMPLETION -> {
                    val stale = completed.copy(binding = completed.binding.copy(rendered = pending.binding.rendered))
                    validateReceipts(stale, stale, stale)
                }
                InjectedFault.RELEASE_INSIDE_TRANSACTION -> throw ControlFailure("WRONG_BINDING_CONTROL", "must reach open capture path")
                else -> throw ControlFailure("WRONG_BINDING_CONTROL", fault.name)
            }
        }
    }
    private fun assertGeometry(tag: String, label: String, geometry: Geometry) {
        assertTrue("$tag has a clipped input target: ${geometry.target}", geometry.target.width >= 48f && geometry.target.height >= 48f)
        assertTrue("$tag is not placed/attached", geometry.placed && geometry.attached)
        assertTrue("$tag text is not visible: ${geometry.visible}", geometry.visible.width > 0f && geometry.visible.height > 0f)
        assertEquals(label, geometry.text)
        assertTrue("$label has no text lines", geometry.lines.isNotEmpty())
        geometry.lines.forEachIndexed { line, rect ->
            assertFalse(label, rect.ellipsized)
            val visible = geometry.visible
            assertTrue("$tag line $line at $rect leaves $visible",
                rect.left >= visible.left - 0.5f && rect.right <= visible.right + 0.5f &&
                    rect.top >= visible.top - 0.5f && rect.bottom <= visible.bottom + 0.5f)
        }
        assertEquals(label, label.length, geometry.lines.last().end)
    }
    private fun finishOwnedWork() {
        if (!::container.isInitialized) return
        if (cancelReached) {
            if (!state().result) scheduler.runCurrent()
            val actual = state()
            requireControl(actual.result && actual.completionEvents == 1 && !actual.cleanup && !actual.incomplete,
                "CLEANUP_NOT_COMPLETED_IN_FINALLY")
            record("FINALLY_REAL_CLEANUP_VERIFIED", JSONObject().put("publicState", actual.toString())
                .put("resultPresent", actual.result).put("completionEvents", actual.completionEvents)
                .put("cleanupInFlightOrIncomplete", actual.cleanup).put("incomplete", actual.incomplete))
        }
    }
    private fun injected(code: String, operation: () -> Unit): Nothing {
        try { operation() }
        catch (actual: ControlFailure) {
            if (actual.code != code) throw actual
            expectedThrowable = actual; throw actual
        }
        throw ControlFailure("NEGATIVE_CONTROL_NOT_REJECTED", code)
    }
    private fun requireControl(value: Boolean, code: String) {
        if (!value) throw ControlFailure(code, "$identity at ${stages.lastOrNull()}")
    }
    private fun mark(stage: String) {
        requireControl(stages.size < 128, "MILESTONE_OVERFLOW")
        stages.add(stage)
        val p = if (::container.isInitialized) state().toString() else "not-created"
        milestones.put(JSONObject().put("sequence", stages.size).put("stage", stage)
            .put("publicState", p).put("schedulerTime", scheduler.currentTime))
    }
    private fun record(stage: String, data: JSONObject) {
        requireControl(measurements.length() < 128, "OPERAND_OVERFLOW")
        measurements.put(data.put("stage", stage).put("milestoneSequence", stages.size))
    }
    private fun recordGeometry(stage: String, g: Geometry) = record(stage, JSONObject()
        .put("target", g.target.toString()).put("visible", g.visible.toString()).put("text", g.text)
        .put("placed", g.placed).put("attached", g.attached)
        .put("lines", JSONArray().also { lines -> g.lines.forEach { line ->
            lines.put(JSONObject().put("left", line.left).put("top", line.top).put("right", line.right)
                .put("bottom", line.bottom).put("ellipsized", line.ellipsized).put("end", line.end))
        } }))
    private fun throwable(t: Throwable): JSONObject = JSONObject().put("type", t.javaClass.name)
        .put("message", t.message).put("stack", t.stackTraceToString())
        .put("cause", t.cause?.let { JSONObject().put("type", it.javaClass.name).put("message", it.message).put("stack", it.stackTraceToString()) })
    companion object {
        private val BINDING_FAULTS = setOf(InjectedFault.MIXED_VISIBILITY, InjectedFault.MIXED_GEOMETRY,
            InjectedFault.COINCIDENT_GEOMETRY, InjectedFault.REVERSE_STATE,
            InjectedFault.UNRENDERED_COMPLETION, InjectedFault.RELEASE_INSIDE_TRANSACTION)
        private const val ABORT_TEXT = "Lần hủy gần nhất: USER_EMERGENCY_DISCONNECT"
        private const val COMPLETION_TEXT = "Đã thu hồi quyền mạng=true, Đã xóa bộ nhớ=true, Chưa hoàn tất=NONE, Đã khôi phục trình mô phỏng=true, Đã xác nhận thu hồi trên máy chủ=false"
        private const val EMERGENCY = "btn_pilot_emergency_disconnect"
        private const val EMERGENCY_LABEL = "Ngắt kết nối khẩn cấp và xóa dữ liệu"
    }
}
