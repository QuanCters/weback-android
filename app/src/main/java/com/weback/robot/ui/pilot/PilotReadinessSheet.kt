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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.pilot.ObservedOriginSummary
import com.weback.robot.domain.pilot.PilotAbortReason
import com.weback.robot.domain.pilot.PilotEmergencyDisconnectResult
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.pilot.TargetInventorySummary
import java.util.Arrays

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

    fun isWiped(): Boolean = length == 0 && chars.all { it == '\u0000' }

    override fun toString(): String = "EphemeralPasswordBuffer(length=$length, wiped=${isWiped()})"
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
    val allowLiveWorkflowEntry: Boolean = false,
    val isLiveWorkflowActive: Boolean = false,
    val isLiveAuthReviewVisible: Boolean = false,
    val liveAuthReviewSummary: String? = null,
    val liveAuthReviewError: String? = null,
    val allowTelemetryObserve: Boolean = true,
    val targetInventorySummary: TargetInventorySummary? = null
)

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
    onStartLiveAuthReview: (() -> Unit)? = null,
    onValidateLiveAuthorization: (() -> Unit)? = null,
    onCancelLiveAuthReview: (() -> Unit)? = null
) {
    var regionInput by remember { mutableStateOf("") }
    var accountInput by remember { mutableStateOf("") }
    var bufferVersion by remember { mutableIntStateOf(0) }

    val isCredentialEntryVisible = state.modeState is PilotModeState.AuthorizedReady
    val view = LocalView.current

    // Wipe mutable credential buffer automatically whenever credential entry is not active (`SEC-406`, `AC-462.2`)
    LaunchedEffect(state.modeState) {
        if (state.modeState !is PilotModeState.AuthorizedReady) {
            passwordBuffer.wipe()
            bufferVersion++
        }
        if (state.modeState is PilotModeState.OfflineDefault) {
            regionInput = ""
            accountInput = ""
        }
    }

    // Apply FLAG_SECURE screenshot prevention to Dialog window (ModalBottomSheet) or Activity window
    DisposableEffect(view, isCredentialEntryVisible) {
        val dialogWindow = view.findDialogWindow()
        val activityWindow = view.context.findActivity()?.window
        val targetWindows = listOfNotNull(dialogWindow, activityWindow).distinct()
        val hadSecureFlags = targetWindows.associateWith { w ->
            (w.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        }
        if (isCredentialEntryVisible) {
            targetWindows.forEach { it.addFlags(WindowManager.LayoutParams.FLAG_SECURE) }
        }
        onDispose {
            passwordBuffer.wipe()
            bufferVersion++
            targetWindows.forEach { w ->
                if (hadSecureFlags[w] == false) {
                    w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Read-Only Pilot Readiness",
                style = MaterialTheme.typography.titleLarge
            )
            TextButton(
                onClick = {
                    passwordBuffer.wipe()
                    bufferVersion++
                    onDismissSheet()
                },
                modifier = Modifier.testTag("btn_pilot_close_sheet")
            ) {
                Text("Close")
            }
        }

        // Clear Offline / Mock Labeling Banner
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
                    text = state.modeLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Offline simulator preserved; physical robot commands blocked in pilot mode.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (onStartMockPilot != null &&
            !state.isLiveAuthReviewVisible &&
            (state.modeState is PilotModeState.OfflineDefault || state.modeState is PilotModeState.Aborted)
        ) {
            OutlinedButton(
                onClick = onStartMockPilot,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_start_mock_pilot")
            ) {
                Text("Start Offline Mock Pilot (Synthetic Fixture)")
            }
        }

        if (state.allowLiveWorkflowEntry &&
            onStartLiveAuthReview != null &&
            !state.isLiveAuthReviewVisible &&
            (state.modeState is PilotModeState.OfflineDefault || state.modeState is PilotModeState.Aborted)
        ) {
            Button(
                onClick = onStartLiveAuthReview,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_review_live_pilot")
            ) {
                Text("Review Live Pilot Authorization (Zero-WS)")
            }
        }

        if (state.allowLiveWorkflowEntry && state.isLiveAuthReviewVisible) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pilot_live_auth_review_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Live Pilot External Authorization Review",
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Requires countersigned PO + Lead Maintainer approval, dedicated isolated test account, exact LaserSlam target, and zero-WS budgets (0 initial, 0 reconnect, <= 15m). UI controls alone cannot authorize live networking.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = state.liveAuthReviewSummary
                            ?: "Status: NO_EXTERNAL_AUTHORIZATION_LOADED (Unapproved)",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("pilot_live_review_summary")
                    )
                    state.liveAuthReviewError?.let { err ->
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("pilot_live_review_error")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onValidateLiveAuthorization?.invoke() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_validate_live_auth")
                        ) {
                            Text("Validate External Auth")
                        }
                        OutlinedButton(
                            onClick = { onCancelLiveAuthReview?.invoke() },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_cancel_live_review")
                        ) {
                            Text("Cancel")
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
                    Text("Authorization ID: ${state.authorizationId}", fontWeight = FontWeight.Medium)
                    val stateLabel = when {
                        state.isLiveAuthReviewVisible -> "LIVE_AUTH_REVIEW"
                        state.isLiveWorkflowActive && !state.allowTelemetryObserve && state.modeState is PilotModeState.Observing ->
                            "AUTHENTICATED_READ_ONLY (ZERO_WS)"
                        else -> formatModeState(state.modeState)
                    }
                    Text("State: $stateLabel")
                    Text(
                        text = "External dual human approval required; UI controls cannot grant pilot authorization.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    text = "Observation Remaining: ${formatDurationMmSs(state.remainingObservationMs)}",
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
                Text("Endpoint Trust Review", fontWeight = FontWeight.Medium)
                Text("Auth: ${state.approvedAuthOrigin}")
                Text("Pinned API: ${state.pinnedApiOrigin ?: "UNPINNED (Quarantine Enforced)"}")
                Text("Pinned WSS: ${state.pinnedWssOrigin ?: "UNPINNED (Quarantine Enforced)"}")
                state.quarantinedSummary?.let { q ->
                    Text(
                        text = "Quarantined API=${q.apiOrigin ?: "NONE"}, WSS=${q.wssOrigin ?: "NONE"}, " +
                            "provenanceVerified=${q.provenanceVerified} (${q.quarantineReason})",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Human confirmation alone does NOT verify WeBack host ownership.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (state.isLiveWorkflowActive && !state.allowTelemetryObserve) {
                        Text(
                            text = "Quarantine Terminated: Untrusted dynamic origins discarded; authorization revoked.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Ephemeral Synthetic Credential Entry (only when AuthorizedReady)
        if (isCredentialEntryVisible) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Synthetic Credential Entry (Ephemeral, Never Persisted)", fontWeight = FontWeight.Medium)
                    OutlinedTextField(
                        value = regionInput,
                        onValueChange = { regionInput = it },
                        label = { Text("Region Code (+1 / +86)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pilot_input_region")
                    )
                    OutlinedTextField(
                        value = accountInput,
                        onValueChange = { accountInput = it },
                        label = { Text("Isolated Test Account") },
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
                        label = { Text("Synthetic Password") },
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
                                val creds = passwordBuffer.buildAndWipeCredentials(regionInput, accountInput)
                                bufferVersion++
                                onSubmitCredentials(creds)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_pilot_submit_login")
                        ) {
                            Text("Submit Probe")
                        }
                        OutlinedButton(
                            onClick = {
                                passwordBuffer.wipe()
                                bufferVersion++
                                regionInput = ""
                                accountInput = ""
                                onCancelCredentialEntry()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("btn_pilot_cancel_login")
                        ) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }

        // Read-Only Device Inventory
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
                    Text("Read-Only Device Inventory", fontWeight = FontWeight.Medium)
                    TextButton(
                        onClick = onRefreshInventory,
                        modifier = Modifier.testTag("btn_pilot_refresh_inventory")
                    ) {
                        Text("Refresh")
                    }
                }
                val targetSummary = state.targetInventorySummary
                if (state.isLiveWorkflowActive && !state.allowTelemetryObserve) {
                    if (targetSummary != null) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pilot_target_inventory_summary"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "${targetSummary.nickname} [${targetSummary.thingNameRedacted}]",
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "subType=${targetSummary.normalizedSubType} | category=${targetSummary.category.name} | admin=${targetSummary.isAdmin} | ${targetSummary.compatibility.name}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "TARGET_VERIFIED_READ_ONLY (ZERO_WS)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        when (val inv = state.inventoryState) {
                            InventoryState.Idle -> Text("Idle (Awaiting single authorized user_thing_list_get query)")
                            InventoryState.Loading -> Text("Loading target inventory...")
                            InventoryState.Empty -> Text("No target device returned")
                            is InventoryState.Error -> Text("Inventory error: ${inv.error.safeCategory}")
                            is InventoryState.Loaded -> Text("Target inventory validation pending or failed")
                        }
                    }
                } else {
                    when (val inv = state.inventoryState) {
                        InventoryState.Idle -> Text("Idle (No active pilot inventory)")
                        InventoryState.Loading -> Text("Loading inventory...")
                        InventoryState.Empty -> Text("No devices returned")
                        is InventoryState.Error -> Text("Inventory error: ${inv.error.safeCategory}")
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
                                            "subType=${item.capability.normalizedSubType} | admin=${item.isAdmin} | ${item.capability.compatibility.name}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    if (state.allowTelemetryObserve && item.capability.compatibility.isMvpControlSupported) {
                                        OutlinedButton(
                                            onClick = { onSelectDevice(item.thingName) },
                                            modifier = Modifier.testTag("btn_observe_${item.thingName}")
                                        ) {
                                            Text("Observe")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Selected Robot Status & Connection State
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
                Text("Connection & Selected Robot Status", fontWeight = FontWeight.Medium)
                Text("Connection: ${formatConnectionState(state.connectionState)}")
                val snapshot = (state.modeState as? PilotModeState.Observing)?.selectedSnapshot
                if (state.isLiveWorkflowActive && !state.allowTelemetryObserve) {
                    Text("Zero WebSocket policy active (0 initial, 0 reconnect, 0 robot commands)")
                } else if (snapshot != null) {
                    Text("Robot: ${snapshot.nickname} (${snapshot.thingNameRedacted})")
                    Text("Battery: ${snapshot.batteryPercentage}% | Mode: ${snapshot.mode.name} | Error: ${snapshot.errorCode}")
                } else {
                    Text("No active read-only telemetry observation")
                }
            }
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
                        Text("Last Abort: ${it.safeCode}", fontWeight = FontWeight.Bold)
                    }
                    state.lastDisconnectResult?.let { res ->
                        Text(
                            "Network Revoked=${res.networkRevokedImmediately}, Storage Cleared=${res.storageCleared}, " +
                                "Incomplete=${res.incompleteStorageReason ?: "NONE"}, Simulator Restored=${res.restoredOfflineSimulator}, " +
                                "ServerRevocationClaimed=${res.serverSideTokenRevocationClaimed}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        // Emergency Disconnect & Wipe Button
        Button(
            onClick = {
                passwordBuffer.wipe()
                bufferVersion++
                regionInput = ""
                accountInput = ""
                onEmergencyDisconnect()
            },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("btn_pilot_emergency_disconnect")
        ) {
            Text("Emergency Disconnect & Wipe")
        }

        Spacer(modifier = Modifier.height(8.dp))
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
    is PilotModeState.AwaitingOriginConfirmation -> "AWAITING_ORIGIN_CONFIRMATION (QUARANTINED)"
    is PilotModeState.Observing -> "OBSERVING_READ_ONLY"
    is PilotModeState.Aborted -> "ABORTED (${mode.reason.safeCode})"
}

private fun formatConnectionState(state: ConnectionState): String = when (state) {
    is ConnectionState.Disconnected -> "Disconnected (${state.reason?.safeCategory ?: "NONE"})"
    is ConnectionState.Connecting -> "Connecting (epoch=${state.epoch}, gen=${state.generation})"
    is ConnectionState.Connected -> "Connected (epoch=${state.epoch}, gen=${state.generation})"
    is ConnectionState.Reconnecting -> "Reconnecting (attempt=${state.attempt}, delayMs=${state.retryDelayMs})"
    ConnectionState.Closed -> "Closed"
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
