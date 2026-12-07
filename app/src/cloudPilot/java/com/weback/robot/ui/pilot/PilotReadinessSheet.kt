package com.weback.robot.ui.pilot

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.weback.robot.R
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.pilot.FilterRemainingPercent
import com.weback.robot.domain.pilot.ObservedOriginSummary
import com.weback.robot.domain.pilot.PilotAbortReason
import com.weback.robot.domain.pilot.PilotEmergencyDisconnectResult
import com.weback.robot.domain.pilot.PilotLocalSelectionProjection
import com.weback.robot.domain.pilot.PilotTelemetrySource
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.pilot.TargetInventorySummary
import com.weback.robot.protocol.ws.SyntheticCloudLaserGrid
import com.weback.robot.security.ProvisionedAuthorizationLoadResult
import java.util.Arrays

private const val PILOT_READING_STALE_AFTER_MS = 30_000L

/**
 * Mutable character buffer for ephemeral synthetic credential entry (`SEC-406`).
 * Note: Compose [OutlinedTextField] emits JVM immutable [String] values from platform IME input
 * that cannot be deterministically zeroized in user space; this class bounds the mutable [CharArray]
 * lifetime and wipes it immediately on submit, cancel, error, and screen exit.
 */
class EphemeralPasswordBuffer(capacity: Int = 128) {
    val chars: CharArray = CharArray(capacity)
    var length: Int = 0
        private set

    fun updateFromInput(input: String) {
        val copyCount = minOf(input.length, chars.size)
        for (i in 0 until copyCount) {
            chars[i] = input[i]
        }
        if (copyCount < chars.size) {
            Arrays.fill(chars, copyCount, chars.size, '\u0000')
        }
        length = copyCount
    }

    fun asDisplayString(): String = if (length == 0) "" else String(chars, 0, length)

    fun buildAndWipeCredentials(regionCallingCode: String, account: String): AuthCredentials {
        return try {
            AuthCredentials(
                regionCallingCode = regionCallingCode,
                account = account,
                secret = chars.copyOfRange(0, length)
            )
        } finally {
            wipe()
        }
    }

    fun wipe() {
        Arrays.fill(chars, '\u0000')
        length = 0
    }
}

data class PilotSheetUiState(
    val modeState: PilotModeState,
    val authorizationId: String,
    val modeLabel: String,
    val approvedAuthOrigin: String,
    val pinnedApiOrigin: String?,
    val pinnedWssOrigin: String?,
    val quarantinedSummary: ObservedOriginSummary? = null,
    val remainingObservationMs: Long,
    val connectionState: ConnectionState,
    val inventoryState: InventoryState,
    val selectedDevice: DeviceInventoryItem?,
    val lastAbortReason: PilotAbortReason?,
    val lastDisconnectResult: PilotEmergencyDisconnectResult?,
    val isLivePilotSupported: Boolean = false,
    val isLiveWorkflowActive: Boolean = false,
    val showLiveAuthReview: Boolean = false,
    val provisionedAuthLoadResult: ProvisionedAuthorizationLoadResult? = null,
    val liveAuthValidationError: String? = null,
    val isLiveOperationInFlight: Boolean = false,
    val hasUnresolvedLiveSession: Boolean = false,
    val liveLifecycleNotice: String? = null,
    val targetInventorySummary: TargetInventorySummary? = null,
    val inventoryReadAgeMs: Long? = null,
    val mockLaserGrid: SyntheticCloudLaserGrid? = null,
    val mockFilterRemaining: FilterRemainingPercent? = null,
    val observationNowMs: Long? = null
)

@Composable
private fun UnavailableAccountActions() {
    Text(
        text = stringResource(R.string.pilot_account_actions_unavailable),
        style = MaterialTheme.typography.bodySmall
    )
}

@Composable
private fun fieldAge(labelId: Int, receipt: Long?, now: Long?): String {
    val label = stringResource(labelId)
    if (receipt == null || now == null || receipt < 0 || now < receipt) {
        return stringResource(R.string.pilot_age_unknown, label)
    }
    val age = now - receipt
    val format = if (age > PILOT_READING_STALE_AFTER_MS) R.string.pilot_age_stale else R.string.pilot_age
    return stringResource(format, label, age)
}

@Composable
fun PilotReadinessSheet(
    state: PilotSheetUiState,
    passwordBuffer: EphemeralPasswordBuffer = remember { EphemeralPasswordBuffer() },
    onSubmitCredentials: (AuthCredentials) -> Unit,
    onCancelCredentialEntry: () -> Unit,
    onRefreshInventory: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onEmergencyDisconnect: () -> Unit,
    onDismissSheet: () -> Unit,
    modifier: Modifier = Modifier,
    onStartMockPilot: (() -> Unit)? = null,
    onStartShortMockPilot: (() -> Unit)? = null,
    onOpenLiveAuthReview: (() -> Unit)? = null,
    onCancelLiveAuthReview: (() -> Unit)? = null,
    onRefreshProvisionedAuth: (() -> Unit)? = null,
    onActivateLivePilot: ((String) -> Unit)? = null,
    onFetchTargetInventory: (() -> Unit)? = null,
    onRequestLocalSelection: (() -> Boolean)? = null,
    readLocalSelection: (() -> PilotLocalSelectionProjection)? = null
) {
    var regionInput by remember { mutableStateOf("") }
    var accountInput by remember { mutableStateOf("") }
    var bufferVersion by remember { mutableIntStateOf(0) }
    // A notification requests a fresh guarded read; neither the click result nor a previously
    // rendered projection is retained as selection authority. The container also re-renders on
    // the controller's revision/lifecycle notifications.
    var localSelectionRequestRevision by remember { mutableIntStateOf(0) }

    val targetSummary = (state.modeState as? PilotModeState.InventoryVerified)?.targetSummary
        ?: state.targetInventorySummary
    val detailsAreVerified = state.modeState is PilotModeState.InventoryVerified
    // Presentation withdrawal only: this marker never establishes authority or freshness.
    var detailsSnapshot by remember { mutableStateOf(targetSummary, referentialEqualityPolicy()) }
    var detailsWereVerified by remember { mutableStateOf(detailsAreVerified) }
    var detailsWithdrawn by remember { mutableStateOf(false) }
    var detailsGeneration by remember { mutableIntStateOf(0) }
    if (detailsSnapshot !== targetSummary || (detailsAreVerified && !detailsWereVerified)) {
        detailsSnapshot = targetSummary
        detailsWithdrawn = false
        detailsGeneration++
    }
    detailsWereVerified = detailsAreVerified


    fun canSubmitCredentials() = !state.isLiveOperationInFlight && regionInput.isNotBlank() &&
        accountInput.isNotBlank() && passwordBuffer.length > 0

    var expectedRecordSha256Input by remember { mutableStateOf("") }

    fun clearLiveAuthInputs() {
        expectedRecordSha256Input = ""
    }

    val isCredentialEntryVisible = state.modeState is PilotModeState.AuthorizedReady
    val shouldProtectWindow = isCredentialEntryVisible ||
        (state.isLivePilotSupported && state.showLiveAuthReview) ||
        (state.isLiveWorkflowActive && (
            state.modeState is PilotModeState.AuthenticatedInventoryReady ||
                state.modeState is PilotModeState.InventoryVerified ||
                state.isLiveOperationInFlight
            ))
    val view = LocalView.current

    // Wipe mutable credential buffer and volatile inputs automatically on error/abort/reset (`SEC-406`, `SEC-466`)
    LaunchedEffect(state.modeState) {
        if (state.modeState is PilotModeState.Aborted || state.modeState is PilotModeState.OfflineDefault) {
            passwordBuffer.wipe()
            regionInput = ""
            accountInput = ""
            bufferVersion++
        }
        if (state.modeState is PilotModeState.AuthorizedReady) {
            clearLiveAuthInputs()
        }
    }

    // Apply FLAG_SECURE screenshot prevention during sensitive authorization review and credential entry
    DisposableEffect(view, shouldProtectWindow) {
        val dialogWindow = view.findDialogWindow()
        val activityWindow = view.context.findActivity()?.window
        val targetWindows = listOfNotNull(dialogWindow, activityWindow).distinct()
        val hadSecureFlags = targetWindows.associateWith { w ->
            (w.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        }
        if (shouldProtectWindow) {
            targetWindows.forEach { it.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        }
        onDispose {
            passwordBuffer.wipe()
            regionInput = ""
            accountInput = ""
            clearLiveAuthInputs()
            bufferVersion++
            targetWindows.forEach { w ->
                if (hadSecureFlags[w] == false) {
                    w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
    }

    val selectedTelemetry = (state.modeState as? PilotModeState.Observing)?.selectedSnapshot
    val sourceLabel = when (selectedTelemetry?.source) {
        PilotTelemetrySource.WEBSOCKET -> stringResource(R.string.pilot_source_websocket)
        PilotTelemetrySource.OFFLINE_FIXTURE -> stringResource(R.string.pilot_source_fixture)
        null -> if (state.isLiveWorkflowActive && state.modeState is PilotModeState.InventoryVerified) {
            stringResource(R.string.pilot_source_cloud_inventory)
        } else null
    }
    PilotSheetLayout(modifier, state.modeLabel, sourceLabel) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.pilot_nav_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge
            )
            TextButton(
                onClick = {
                    passwordBuffer.wipe()
                    bufferVersion++
                    detailsWithdrawn = true
                    onDismissSheet()
                },
                modifier = Modifier.testTag("btn_pilot_close_sheet")
            ) {
                Text(stringResource(R.string.pilot_nav_close))
            }
        }

        if (onStartMockPilot != null &&
            !state.showLiveAuthReview &&
            !state.hasUnresolvedLiveSession &&
            (state.modeState is PilotModeState.OfflineDefault || state.modeState is PilotModeState.Aborted)
        ) {
            OutlinedButton(
                onClick = onStartMockPilot,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_start_mock_pilot")
            ) {
                Text(stringResource(R.string.pilot_nav_start_mock))
            }
            if (onStartShortMockPilot != null) {
                OutlinedButton(
                    onClick = onStartShortMockPilot,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_start_short_mock_pilot")
                ) {
                    Text(stringResource(R.string.pilot_nav_start_short_mock))
                }
            }
        }

        if (state.hasUnresolvedLiveSession &&
            (state.modeState is PilotModeState.OfflineDefault || state.modeState is PilotModeState.Aborted)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pilot_unresolved_live_notice")
            ) {
                Text(
                    text = stringResource(R.string.pilot_review_cleanup_pending),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        state.liveLifecycleNotice?.let { notice ->
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pilot_lifecycle_notice")
            ) {
                Text(
                    text = notice,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (state.isLivePilotSupported &&
            onOpenLiveAuthReview != null &&
            !state.showLiveAuthReview &&
            !state.hasUnresolvedLiveSession &&
            (state.modeState is PilotModeState.OfflineDefault || state.modeState is PilotModeState.Aborted)
        ) {
            Button(
                onClick = onOpenLiveAuthReview,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_open_live_auth_review")
            ) {
                Text(stringResource(R.string.pilot_nav_review_live))
            }
        }

        if (state.isLivePilotSupported && state.showLiveAuthReview && onActivateLivePilot != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_auth_review_panel")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.pilot_review_title),
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.pilot_review_scope),
                        style = MaterialTheme.typography.bodySmall
                    )
                    when (val loadRes = state.provisionedAuthLoadResult) {
                        null, is ProvisionedAuthorizationLoadResult.Missing -> {
                            val msg = (loadRes as? ProvisionedAuthorizationLoadResult.Missing)?.safeMessage
                                ?: stringResource(R.string.pilot_review_missing)
                            Text(
                                text = msg,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("live_auth_provisioned_status")
                            )
                        }
                        is ProvisionedAuthorizationLoadResult.Invalid -> {
                            Text(
                                text = stringResource(R.string.pilot_review_invalid, loadRes.safeMessage),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("live_auth_provisioned_status")
                            )
                        }
                        is ProvisionedAuthorizationLoadResult.Loaded -> {
                            val p = loadRes.preview
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("live_auth_provisioned_preview"),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    stringResource(R.string.pilot_auth_id, p.authorizationId),
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    stringResource(R.string.pilot_review_approvers, p.approvedByProductOwner, p.approvedByLeadMaintainer),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_external_ref, p.externalRecordRef, p.approvalDate),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_candidate_commit, p.candidateCommitSha.take(12)),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_apk_digest, p.verifiedPilotApkSha256.take(12)),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_apk_verification, p.installedApkVerification.detail),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_app_identity, p.applicationId, p.versionName, p.versionCode),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_account_scope, p.accountAliasRedacted, p.regionCallingCode),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_target_scope, p.targetRedactedTag, p.targetSubTypeFamily),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_auth_origin, p.approvedAuthOrigin, p.approvedAuthPath),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(
                                        R.string.pilot_review_pins,
                                        p.pinnedApiOrigin ?: "UNPINNED",
                                        p.pinnedWssOrigin ?: "UNPINNED",
                                        p.endpointProvenanceRef ?: "NONE"
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_operations, p.permittedOperations.joinToString(", ")),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(
                                        R.string.pilot_review_budgets,
                                        p.maxInventoryRequests,
                                        p.httpCallTimeoutMs / 1000,
                                        p.maxObservationWindowMs / 60_000L
                                    ),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    stringResource(R.string.pilot_review_digest_hint, p.recordSha256Prefix, p.recordSha256Suffix),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = expectedRecordSha256Input,
                        onValueChange = { expectedRecordSha256Input = it },
                        label = { Text(stringResource(R.string.pilot_review_digest_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("live_auth_input_record_sha256")
                    )
                    state.liveAuthValidationError?.let { errMsg ->
                        Text(
                            text = errMsg,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("live_auth_validation_error")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onActivateLivePilot(expectedRecordSha256Input) },
                            modifier = Modifier.weight(1f).testTag("btn_validate_live_auth")
                        ) {
                            Text(stringResource(R.string.pilot_review_activate))
                        }
                        if (onRefreshProvisionedAuth != null) {
                            OutlinedButton(
                                onClick = onRefreshProvisionedAuth,
                                modifier = Modifier.testTag("btn_refresh_provisioned_auth")
                            ) {
                                Text(stringResource(R.string.pilot_review_reload))
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                clearLiveAuthInputs()
                                onCancelLiveAuthReview?.invoke()
                            },
                            modifier = Modifier.weight(1f).testTag("btn_cancel_live_auth")
                        ) {
                            Text(stringResource(R.string.pilot_review_cancel))
                        }
                    }
                }
            }
        }

        // Authorization Summary + Monotonic Observation Timer
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pilot_auth_summary")
                        .semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(stringResource(R.string.pilot_auth_id, state.authorizationId), fontWeight = FontWeight.Medium)
                    Text(stringResource(R.string.pilot_state, formatModeState(state.modeState)))
                    Text(
                        text = stringResource(R.string.pilot_external_approval),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    text = stringResource(R.string.pilot_remaining, formatDurationMmSs(state.remainingObservationMs)),
                    modifier = Modifier.testTag("pilot_observation_timer"),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Endpoint Review Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pilot_endpoint_review")
                .semantics(mergeDescendants = true) {}
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(R.string.pilot_endpoint_review), fontWeight = FontWeight.Medium)
                Text(stringResource(R.string.pilot_auth_origin, state.approvedAuthOrigin))
                Text(stringResource(R.string.pilot_pinned_api, state.pinnedApiOrigin ?: stringResource(R.string.pilot_unconfigured_endpoint)))
                Text(stringResource(R.string.pilot_pinned_wss, state.pinnedWssOrigin ?: stringResource(R.string.pilot_unconfigured_endpoint)))
                state.quarantinedSummary?.let { q ->
                    Text(
                        text = stringResource(
                            R.string.pilot_quarantine_summary, q.apiOrigin ?: "NONE", q.wssOrigin ?: "NONE",
                            q.provenanceVerified, q.quarantineReason
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = stringResource(R.string.pilot_ownership_notice),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // Ephemeral Credential Entry (explicitly separated Live vs Mock labels & actions)
        if (isCredentialEntryVisible) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.isLiveWorkflowActive) {
                        Text(
                            text = stringResource(R.string.pilot_review_live_credentials),
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.pilot_review_credential_limits),
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.pilot_mock_credentials),
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.pilot_mock_isolation),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    UnavailableAccountActions()
                    OutlinedTextField(
                        value = regionInput,
                        onValueChange = { regionInput = it },
                        label = {
                            Text(
                                if (state.isLiveWorkflowActive) {
                                    stringResource(R.string.pilot_review_region)
                                } else {
                                    stringResource(R.string.pilot_mock_region)
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pilot_input_region")
                    )
                    OutlinedTextField(
                        value = accountInput,
                        onValueChange = { accountInput = it },
                        label = {
                            Text(
                                if (state.isLiveWorkflowActive) {
                                    stringResource(
                                        if (readLocalSelection != null) R.string.pilot_local_selection_account
                                        else R.string.pilot_review_account
                                    )
                                } else {
                                    stringResource(R.string.pilot_mock_account)
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pilot_input_account")
                    )
                    @Suppress("UNUSED_EXPRESSION")
                    bufferVersion
                    OutlinedTextField(
                        value = passwordBuffer.asDisplayString(),
                        onValueChange = { next ->
                            passwordBuffer.updateFromInput(next)
                            bufferVersion++
                        },
                        label = {
                            Text(
                                if (state.isLiveWorkflowActive) {
                                    stringResource(R.string.pilot_review_password)
                                } else {
                                    stringResource(R.string.pilot_mock_password)
                                }
                            )
                        },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pilot_input_password")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                if (!canSubmitCredentials()) return@Button
                                val creds = passwordBuffer.buildAndWipeCredentials(regionInput, accountInput)
                                regionInput = ""
                                accountInput = ""
                                bufferVersion++
                                onSubmitCredentials(creds)
                            },
                            enabled = canSubmitCredentials(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_pilot_submit_login")
                        ) {
                            Text(
                                if (state.isLiveWorkflowActive) {
                                    stringResource(R.string.pilot_review_sign_in)
                                } else {
                                    stringResource(R.string.pilot_mock_sign_in)
                                }
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                passwordBuffer.wipe()
                                regionInput = ""
                                accountInput = ""
                                bufferVersion++
                                onCancelCredentialEntry()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_pilot_cancel_login")
                        ) {
                            Text(stringResource(R.string.pilot_cancel))
                        }
                    }
                }
            }
        }

        // Safe Authentication Result & Single Read-Only Inventory Trigger (FCT-004C live mode)
        val authReadyMode = state.modeState as? PilotModeState.AuthenticatedInventoryReady
        if (authReadyMode != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("live_auth_result_banner")
                    .semantics(mergeDescendants = true) {}
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.pilot_review_auth_result),
                        fontWeight = FontWeight.Medium
                    )
                    Text(authReadyMode.sanitizedAuthSummary, style = MaterialTheme.typography.bodySmall)
                    if (authReadyMode.inventoryPermitted && onFetchTargetInventory != null) {
                        Button(
                            onClick = onFetchTargetInventory,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("btn_pilot_fetch_target_inventory")
                        ) {
                            Text(stringResource(R.string.pilot_review_fetch_inventory))
                        }
                    } else if (!authReadyMode.inventoryPermitted) {
                        Text(
                            text = stringResource(R.string.pilot_review_inventory_disabled),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        // Authorized Target Robot Minimum Read-Only Inventory Result (Zero WebSocket)
        if (state.isLiveWorkflowActive && targetSummary != null) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("target_inventory_summary")
                    .semantics(mergeDescendants = true) {}
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        stringResource(R.string.pilot_review_inventory_title),
                        fontWeight = FontWeight.Medium
                    )
                    Text("${targetSummary.nickname} [${targetSummary.thingNameRedacted}]", fontWeight = FontWeight.SemiBold)
                    Text(
                        stringResource(
                            R.string.pilot_inventory_metadata, targetSummary.normalizedSubType,
                            targetSummary.isAdmin?.toString() ?: stringResource(R.string.pilot_inventory_role_unknown),
                            targetSummary.compatibility.name
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(stringResource(R.string.pilot_review_historical))
                    Text(state.inventoryReadAgeMs?.let { stringResource(R.string.pilot_review_read_age, it / 1_000) }
                        ?: stringResource(R.string.pilot_review_age_unavailable))
                    if (state.inventoryReadAgeMs != null && state.inventoryReadAgeMs > PILOT_READING_STALE_AFTER_MS) {
                        Text(stringResource(R.string.pilot_review_stale))
                    }
                    val battery = targetSummary.batteryPercentage?.let { "$it%" } ?: stringResource(R.string.pilot_review_unavailable)
                    val mode = targetSummary.mode?.name ?: stringResource(R.string.pilot_review_unavailable)
                    val error = targetSummary.errorCode?.toString() ?: stringResource(R.string.pilot_review_unavailable)
                    Text(
                        stringResource(R.string.pilot_review_snapshot, battery, mode, error),
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        stringResource(R.string.pilot_review_cleaning_unavailable),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        if (state.isLivePilotSupported && state.isLiveWorkflowActive && readLocalSelection != null) {
            @Suppress("UNUSED_EXPRESSION")
            localSelectionRequestRevision
            val projection = readLocalSelection()
            val selected = projection is PilotLocalSelectionProjection.Selected
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth().testTag("pilot_local_selection_panel")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(stringResource(R.string.pilot_local_selection_title), fontWeight = FontWeight.Bold)
                    Column(
                        modifier = Modifier.testTag("pilot_local_selection_status").semantics(mergeDescendants = true) {},
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(stringResource(if (selected) R.string.pilot_local_selection_auth_current else R.string.pilot_local_selection_auth_unconfirmed))
                        Text(stringResource(if (selected) R.string.pilot_local_selection_authority_current else R.string.pilot_local_selection_authority_unconfirmed))
                        Text(stringResource(if (selected) R.string.pilot_local_selection_inventory_current else R.string.pilot_local_selection_inventory_unconfirmed))
                        Text(
                            stringResource(if (selected) R.string.pilot_local_selection_selected else R.string.pilot_local_selection_not_selected),
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(stringResource(R.string.pilot_local_selection_connectivity))
                    }
                    if (projection is PilotLocalSelectionProjection.Selected) {
                        Text(
                            stringResource(R.string.pilot_local_selection_target, projection.targetSummary.thingNameRedacted),
                            modifier = Modifier.testTag("pilot_local_selection_target")
                        )
                    }
                    Text(stringResource(R.string.pilot_local_selection_limits), style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = {
                            // The controller validates again at the explicit action; a stale
                            // rendered button or a successful prior click cannot grant authority.
                            onRequestLocalSelection?.invoke()
                            localSelectionRequestRevision++
                        },
                        enabled = onRequestLocalSelection != null &&
                            state.modeState is PilotModeState.InventoryVerified &&
                            !state.isLiveOperationInFlight && state.lastDisconnectResult?.storageCleared != false,
                        modifier = Modifier.fillMaxWidth().testTag("btn_pilot_select_local_target")
                    ) {
                        Text(stringResource(R.string.pilot_local_selection_action))
                    }
                }
            }
        }

        if (!state.isLiveWorkflowActive) {
        // Read-Only Device Inventory (Mock / FCT-004A/B)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pilot_device_list")
                .semantics(mergeDescendants = true) {}
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.pilot_inventory_title), fontWeight = FontWeight.Medium)
                    TextButton(
                        onClick = onRefreshInventory,
                        modifier = Modifier.testTag("btn_pilot_refresh_inventory")
                    ) {
                        Text(stringResource(R.string.pilot_refresh))
                    }
                }
                when (val inv = state.inventoryState) {
                    InventoryState.Idle -> Text(stringResource(R.string.pilot_inventory_idle))
                    InventoryState.Loading -> Text(stringResource(R.string.pilot_inventory_loading))
                    InventoryState.Empty -> Text(stringResource(R.string.pilot_inventory_empty))
                    is InventoryState.Error -> Text(stringResource(R.string.pilot_inventory_error, inv.error.safeCategory))
                    is InventoryState.Loaded -> {
                        val snapshotTag = (state.modeState as? PilotModeState.Observing)
                            ?.selectedSnapshot?.thingNameRedacted
                        inv.items.forEachIndexed { idx, item ->
                            val redactedTag = if (item.thingName == state.selectedDevice?.thingName && snapshotTag != null) {
                                snapshotTag
                            } else {
                                "DEV_${idx + 1}_${item.capability.category.name}"
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val displayNickname = if (item.nickname == item.thingName) redactedTag else item.nickname
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("$displayNickname [$redactedTag]", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        stringResource(
                                            R.string.pilot_inventory_metadata, item.capability.normalizedSubType,
                                            item.isAdmin?.toString() ?: stringResource(R.string.pilot_inventory_role_unknown),
                                            item.capability.compatibility.name
                                        ),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                if (item.canObservePilotTelemetry) {
                                    OutlinedButton(
                                        onClick = { onSelectDevice(item.thingName) },
                                        modifier = Modifier.testTag("btn_observe_${item.thingName}")
                                    ) {
                                        Text(stringResource(R.string.pilot_observe))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }

        // Selected Robot Status & Connection State (hidden in zero-WS FCT-004C live mode)
        if (!state.isLiveWorkflowActive) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pilot_selected_status")
                .semantics(mergeDescendants = true) {}
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(stringResource(R.string.pilot_selected_status), fontWeight = FontWeight.Medium)
                Text(stringResource(R.string.pilot_connection, formatConnectionState(state.connectionState)))
                val snapshot = selectedTelemetry
                if (snapshot != null) {
                    Text(stringResource(R.string.pilot_robot, snapshot.nickname, snapshot.thingNameRedacted))
                    val unknown = stringResource(R.string.pilot_details_unknown)
                    val battery = snapshot.batteryPercentage?.let { "$it%" } ?: unknown
                    Text(stringResource(
                        R.string.pilot_reported_fields, battery, snapshot.mode?.name ?: unknown,
                        snapshot.errorCode?.toString() ?: unknown
                    ))
                    if (snapshot.source == PilotTelemetrySource.OFFLINE_FIXTURE) {
                        snapshot.cleaning?.let { metrics ->
                            snapshot.cleaningReceiptMs?.let { receipt ->
                                Text(stringResource(R.string.pilot_cleaning_source))
                                Text(fieldAge(R.string.pilot_field_cleaning, receipt, state.observationNowMs))
                            }
                            Text(stringResource(R.string.pilot_cleaning_duration, metrics.durationSeconds?.let { "$it s" } ?: unknown))
                            Text(stringResource(R.string.pilot_cleaning_area, metrics.squareMetres?.let { "$it m²" } ?: unknown))
                            Text(stringResource(R.string.pilot_cleaning_progress, metrics.progressPercent?.let { "$it%" } ?: unknown))
                        }
                    }
                    sourceLabel?.let { label ->
                        Text(label)
                        if (snapshot.batteryPercentage != null) Text(fieldAge(R.string.pilot_field_battery, snapshot.batteryReceiptMs, state.observationNowMs))
                        if (snapshot.mode != null) Text(fieldAge(R.string.pilot_field_mode, snapshot.modeReceiptMs, state.observationNowMs))
                        if (snapshot.errorCode != null) Text(fieldAge(R.string.pilot_field_error, snapshot.errorReceiptMs, state.observationNowMs))
                    }
                } else {
                    Text(stringResource(R.string.pilot_no_observation))
                }
            }
        }
        }

        val hasExpiredDetails = state.modeState is PilotModeState.OfflineDefault &&
            state.lastAbortReason == PilotAbortReason.ObservationWindowExpired
        if (state.isLiveWorkflowActive && targetSummary != null && !detailsWithdrawn &&
            (detailsAreVerified || hasExpiredDetails)) {
            key(detailsGeneration) {
                DeviceInformation(
                    targetSummary.thingNameRedacted, targetSummary.normalizedSubType,
                    stringResource(R.string.pilot_details_cloud_source),
                    historicalNotice = if (detailsAreVerified) null
                    else stringResource(R.string.pilot_review_historical)
                )
            }
        }
        if (!state.isLiveWorkflowActive && state.modeState is PilotModeState.Observing) {
            state.modeState.selectedSnapshot?.let { selected ->
                DeviceInformation(
                    selected.thingNameRedacted, selected.normalizedSubType,
                    stringResource(R.string.pilot_details_fixture_source),
                    state.mockFilterRemaining
                )
            }
            state.mockLaserGrid?.let { grid ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.pilot_synthetic_cloud), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.pilot_geometry_unverified), style = MaterialTheme.typography.bodySmall)
                    SyntheticLaserPreview(grid)
                }
            }
        }

        // Emergency Disconnect & Wipe Button
        Button(
            onClick = {
                passwordBuffer.wipe()
                regionInput = ""
                accountInput = ""
                clearLiveAuthInputs()
                bufferVersion++
                detailsWithdrawn = true
                onEmergencyDisconnect()
            },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("btn_pilot_emergency_disconnect")
        ) {
            Text(stringResource(R.string.pilot_emergency_disconnect))
        }

        // Emergency Disconnect Result / Abort Status
        if (state.lastAbortReason != null || state.lastDisconnectResult != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pilot_disconnect_status")
                    .semantics(mergeDescendants = true) {}
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    state.lastAbortReason?.let {
                        Text(stringResource(R.string.pilot_abort, it.safeCode), fontWeight = FontWeight.Bold)
                        if (it == PilotAbortReason.ChallengeRequired) {
                            Text(
                                text = stringResource(R.string.pilot_verify_manually),
                                style = MaterialTheme.typography.bodySmall
                            )
                            UnavailableAccountActions()
                        }
                    }
                    state.lastDisconnectResult?.let { res ->
                        Text(
                            stringResource(
                                R.string.pilot_disconnect_result, res.networkRevokedImmediately, res.storageCleared,
                                res.incompleteStorageReason ?: "NONE", res.restoredOfflineSimulator,
                                res.serverSideTokenRevocationClaimed
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun PilotSheetLayout(
    modifier: Modifier,
    modeLabel: String,
    sourceLabel: String?,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth().padding(16.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("pilot_mode_badge")
                .semantics(mergeDescendants = true) {}
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                if (sourceLabel != null) {
                    Text(sourceLabel, modifier = Modifier.testTag("pilot_selected_source"))
                }
                Text(
                    text = stringResource(R.string.pilot_offline_disclosure),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

private fun formatDurationMmSs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L)) / 1_000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}

private fun formatModeState(mode: PilotModeState): String = when (mode) {
    PilotModeState.OfflineDefault -> "OFFLINE_DEFAULT"
    is PilotModeState.AuthorizedReady -> "AUTHORIZED_READY"
    is PilotModeState.AuthenticatedInventoryReady -> "AUTHENTICATED_INVENTORY_READY"
    is PilotModeState.InventoryVerified -> "INVENTORY_VERIFIED_READ_ONLY"
    is PilotModeState.AwaitingOriginConfirmation -> "AWAITING_ORIGIN_CONFIRMATION (QUARANTINED)"
    is PilotModeState.Observing -> "OBSERVING_READ_ONLY"
    is PilotModeState.Aborted -> "ABORTED (${mode.reason.safeCode})"
}

@Composable
private fun DeviceInformation(
    selection: String,
    normalizedSubType: String,
    sourceLabel: String,
    fixtureFilter: FilterRemainingPercent? = null,
    historicalNotice: String? = null
) {
    var open by remember(selection, normalizedSubType) { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text(stringResource(R.string.pilot_details_title)) }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.pilot_details_title)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(sourceLabel)
                    historicalNotice?.let { Text(it) }
                    val model = if (normalizedSubType == "rapido-r8s-") "Rapido R8S" else stringResource(R.string.pilot_details_unknown)
                    Text(stringResource(R.string.pilot_details_model, model))
                    Text(stringResource(R.string.pilot_details_firmware))
                    Text(stringResource(R.string.pilot_details_board))
                    Text(stringResource(R.string.pilot_details_settings))
                    Text(
                        if (fixtureFilter == null) stringResource(R.string.pilot_details_filter_unavailable)
                        else stringResource(R.string.pilot_details_filter_remaining, fixtureFilter.value)
                    )
                    Text(stringResource(R.string.pilot_details_brush))
                    Text(stringResource(R.string.pilot_details_mop))
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.pilot_details_done)) } }
        )
    }
}

@Composable
private fun formatConnectionState(state: ConnectionState): String = when (state) {
    is ConnectionState.Disconnected -> stringResource(R.string.pilot_disconnected, state.reason?.safeCategory ?: "NONE")
    is ConnectionState.Connecting -> stringResource(R.string.pilot_connecting, state.epoch, state.generation)
    is ConnectionState.Connected -> stringResource(R.string.pilot_connected, state.epoch, state.generation)
    is ConnectionState.Reconnecting -> stringResource(R.string.pilot_reconnecting, state.attempt, state.retryDelayMs)
    ConnectionState.Closed -> stringResource(R.string.pilot_closed)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun View.findDialogWindow(): Window? {
    var current: Any? = parent
    while (current is View) {
        if (current is DialogWindowProvider) {
            return current.window
        }
        current = current.parent
    }
    return (current as? DialogWindowProvider)?.window
}


@Composable
internal fun SyntheticLaserPreview(grid: SyntheticCloudLaserGrid) {
    val description = remember(grid) { AnnotatedString(grid.rows.joinToString("\n")) }
    Canvas(Modifier.fillMaxWidth().height(160.dp).testTag("mock_laser_grid").semantics { text = description }) {
        val side = minOf(size.width / grid.width, size.height / grid.height)
        val left = (size.width - side * grid.width) / 2f
        val top = (size.height - side * grid.height) / 2f
        for (y in 0 until grid.height) {
            for (x in 0 until grid.width) {
                val shade = grid.cellAt(x, y) * 85
                drawRect(Color(shade, shade, shade), Offset(left + x * side, top + y * side), Size(side, side))
            }
        }
    }
}
