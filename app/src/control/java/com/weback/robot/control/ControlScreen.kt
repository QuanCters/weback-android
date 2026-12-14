package com.weback.robot.control

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.weback.robot.R
import com.weback.robot.domain.model.AuthCredentials
import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.auth.RegionResolution

private val actionSize = Modifier.fillMaxWidth().heightIn(min = 48.dp)

@Composable
internal fun ControlScreen(
    state: ControlState,
    onLogin: (AuthCredentials) -> Unit,
    onSelect: () -> Unit,
    onReview: (R8sAction) -> Unit,
    onConfirm: (CommandReview) -> Unit,
    onCancel: () -> Unit,
    onDisconnect: () -> Unit
) {
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            key(state.phase, state.review) {
                Column(
                    modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                        .verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() }
                    )
                    Outcome(state)
                    when (state.phase) {
                        ControlPhase.SIGN_IN -> SignIn(state.profileAvailable, onLogin)
                        ControlPhase.SIGNING_IN -> Status(R.string.control_signing_in)
                        ControlPhase.UNVERIFIED_ORIGINS -> {
                            Status(R.string.control_unverified, R.string.control_unverified_detail)
                            state.origins?.takeIf { it.isNotBlank() }?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (!state.profileAvailable) Hint(R.string.control_check_only)
                        }
                        ControlPhase.AUTH_FAILED -> if (state.signInDetail == SignInDetail.ProfileMismatch) {
                            Status(R.string.control_sign_in_not_sent, R.string.control_profile_mismatch)
                        } else {
                            Status(R.string.control_auth_failed, R.string.control_auth_detail)
                        }
                        ControlPhase.NETWORK_FAILED -> Status(
                            if (state.signInDetail == SignInDetail.Timeout) R.string.control_sign_in_timeout
                            else R.string.control_network_error
                        )
                        ControlPhase.SERVER_REJECTED -> {
                            val detail = state.signInDetail
                            Status(
                                if (detail == SignInDetail.HttpError) R.string.control_http_error
                                else R.string.control_service_error
                            )
                            if (detail is SignInDetail.Declined) {
                                Text(
                                    stringResource(R.string.control_service_code, detail.code.toString()),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        ControlPhase.UNTRUSTED_RESPONSE -> Status(R.string.control_response_error)
                        ControlPhase.CHALLENGE -> Status(R.string.control_challenge, R.string.control_challenge_detail)
                        ControlPhase.INVENTORY_FAILED ->
                            Status(R.string.control_inventory_failed, R.string.control_inventory_detail)
                        ControlPhase.EMPTY -> Status(R.string.control_empty, R.string.control_empty_detail)
                        ControlPhase.TARGET_MISSING -> Status(R.string.control_missing, R.string.control_missing_detail)
                        ControlPhase.DISCONNECTED ->
                            Status(R.string.control_disconnected, R.string.control_disconnected_detail)
                        ControlPhase.EXPIRED -> Status(R.string.control_expired, R.string.control_expired_detail)
                        ControlPhase.SELECT -> if (state.profileAvailable) {
                            Status(R.string.control_verified)
                            state.deviceLabel?.let { Text(it, style = MaterialTheme.typography.titleLarge) }
                            Button(onClick = onSelect, modifier = actionSize) {
                                Text(stringResource(R.string.control_select))
                            }
                        } else Hint(R.string.control_check_only)
                        ControlPhase.CONNECTING, ControlPhase.WAITING, ControlPhase.READY, ControlPhase.BLOCKED ->
                            if (state.profileAvailable) {
                                RobotControls(state, onReview, onConfirm, onCancel)
                            } else Hint(R.string.control_check_only)
                    }
                    if (state.phase != ControlPhase.SIGN_IN) {
                        HorizontalDivider()
                        if (state.phase == ControlPhase.READY || state.phase == ControlPhase.BLOCKED ||
                            state.outcome != ControlOutcome.NONE
                        ) {
                            Hint(R.string.control_close_notice)
                        }
                        TextButton(onClick = onDisconnect, modifier = actionSize) {
                            Text(stringResource(R.string.control_close))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Status(@StringRes title: Int, @StringRes detail: Int? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics {
                heading()
                liveRegion = LiveRegionMode.Polite
            }
        )
        if (detail != null) Hint(detail)
    }
}

@Composable
private fun Hint(@StringRes text: Int) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SignIn(profileAvailable: Boolean, onLogin: (AuthCredentials) -> Unit) {
    var region by remember { mutableStateOf("") }
    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf(charArrayOf()) }
    fun clear() {
        password.fill('\u0000')
        password = charArrayOf()
        account = ""
        region = ""
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var active by remember(lifecycle) { mutableStateOf(lifecycle.currentState == Lifecycle.State.RESUMED) }
    LifecycleResumeEffect(Unit) {
        active = true
        onPauseOrDispose {
            active = false
            clear()
        }
    }
    if (!active) return

    val router = remember { RegionEndpointRouter() }
    val validCode = router.resolve(region) is RegionResolution.Resolved
    Status(
        R.string.control_owner,
        if (profileAvailable) R.string.control_sign_in_hint else R.string.control_check_only
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = region,
            onValueChange = { if (active) region = it },
            label = { Text(stringResource(R.string.control_region)) },
            supportingText = { Text(stringResource(R.string.control_region_example)) },
            singleLine = true,
            isError = region.isNotBlank() && !validCode,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth().testTag("control_region")
        )
        OutlinedTextField(
            value = account,
            onValueChange = { if (active) account = it },
            label = { Text(stringResource(R.string.control_account)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth().testTag("control_account")
        )
        OutlinedTextField(
            value = password.concatToString(),
            onValueChange = {
                if (active) {
                    password.fill('\u0000')
                    password = it.toCharArray()
                }
            },
            label = { Text(stringResource(R.string.control_password)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done
            ),
            modifier = Modifier.fillMaxWidth().testTag("control_password")
        )
    }
    Hint(R.string.control_privacy)
    Button(
        modifier = actionSize,
        enabled = validCode && account.isNotBlank() && password.isNotEmpty(),
        onClick = {
            if (active && validCode && account.isNotBlank() && password.isNotEmpty()) {
                val credentials = try {
                    AuthCredentials(region.trim(), account.trim(), password)
                } finally {
                    clear()
                }
                onLogin(credentials)
            }
        }
    ) {
        Text(stringResource(if (profileAvailable) R.string.control_sign_in else R.string.control_check))
    }
    Hint(R.string.control_account_limits)
}

@Composable
private fun RobotControls(
    state: ControlState,
    onReview: (R8sAction) -> Unit,
    onConfirm: (CommandReview) -> Unit,
    onCancel: () -> Unit
) {
    val ready = state.phase == ControlPhase.READY
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (state.phase) {
                ControlPhase.CONNECTING -> Status(R.string.control_connecting)
                ControlPhase.WAITING -> Status(R.string.control_waiting)
                ControlPhase.BLOCKED -> Status(R.string.control_blocked, when (state.blockReason) {
                    BlockReason.FAULT -> R.string.control_fault_detail
                    BlockReason.FIRMWARE_MISMATCH -> R.string.control_firmware_mismatch
                    BlockReason.STALE -> R.string.control_stale_detail
                    BlockReason.UNVERIFIED -> R.string.control_blocked_detail
                })
                ControlPhase.READY -> Status(R.string.control_ready)
                else -> return@Column
            }
            state.deviceLabel?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            if (ready) {
                state.mode?.let { mode ->
                    Text(
                        stringResource(when (mode) {
                            R8sMode.STANDBY -> R.string.control_mode_standby
                            R8sMode.CLEANING -> R.string.control_mode_cleaning
                            R8sMode.RETURNING -> R.string.control_mode_returning
                            R8sMode.CHARGING -> R.string.control_mode_charging
                        }),
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
                state.battery?.let { Text(stringResource(R.string.control_battery, it)) }
                state.firmware?.let {
                    Text(stringResource(R.string.control_firmware, it), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
    val actions = if (ready && state.outcome == ControlOutcome.NONE) state.available else emptySet()
    val review = state.review
    if (review != null && review.action in actions) {
        Review(review, onConfirm, onCancel)
    } else {
        if (ready && state.outcome == ControlOutcome.NONE) {
            Hint(if (actions.isEmpty()) R.string.control_no_actions else R.string.control_action_hint)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (action in R8sAction.entries) {
                OutlinedButton(
                    enabled = action in actions,
                    onClick = { if (action in actions) onReview(action) },
                    modifier = actionSize
                ) {
                    Text(stringResource(action.label()))
                }
            }
        }
    }
}

@Composable
private fun Review(review: CommandReview, onConfirm: (CommandReview) -> Unit, onCancel: () -> Unit) {
    var checked by remember(review) { mutableStateOf(false) }
    var consumed by remember(review) { mutableStateOf(false) }
    DisposableEffect(review) {
        onDispose { consumed = true }
    }
    LifecycleResumeEffect(review) { onPauseOrDispose { checked = false } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.control_review, stringResource(review.action.label())),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        Hint(R.string.control_supervise)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = actionSize.toggleable(
                value = checked,
                enabled = !consumed,
                role = Role.Checkbox,
                onValueChange = { checked = it }
            )
        ) {
            Checkbox(checked, onCheckedChange = null, enabled = !consumed, modifier = Modifier.padding(12.dp))
            Text(stringResource(R.string.control_acknowledge), style = MaterialTheme.typography.bodyMedium)
        }
        Button(
            modifier = actionSize,
            enabled = checked && !consumed,
            onClick = {
                if (checked && !consumed) {
                    consumed = true
                    onConfirm(review)
                }
            }
        ) {
            Text(stringResource(R.string.control_send))
        }
        OutlinedButton(
            modifier = actionSize,
            enabled = !consumed,
            onClick = {
                if (!consumed) {
                    consumed = true
                    onCancel()
                }
            }
        ) {
            Text(stringResource(R.string.control_cancel))
        }
    }
}

@Composable
private fun Outcome(state: ControlState) {
    val message = when (state.outcome) {
        ControlOutcome.NONE -> return
        ControlOutcome.PENDING -> R.string.control_pending
        ControlOutcome.QUEUED -> R.string.control_queued
        ControlOutcome.REJECTED -> R.string.control_rejected
        ControlOutcome.UNKNOWN -> R.string.control_unknown
    }
    val problem = state.outcome == ControlOutcome.UNKNOWN || state.outcome == ControlOutcome.REJECTED
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (problem) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            state.lastAction?.let {
                Text(
                    stringResource(R.string.control_last_action, stringResource(it.label())),
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Text(stringResource(message))
        }
    }
}

@StringRes
private fun R8sAction.label(): Int = when (this) {
    R8sAction.START -> R.string.control_action_start
    R8sAction.STANDBY -> R.string.control_action_standby
    R8sAction.DOCK -> R.string.control_action_dock
}
