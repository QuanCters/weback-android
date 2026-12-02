package com.weback.robot.provisioning

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import com.weback.robot.R
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

@Composable
internal fun TrainingProvisioningEntry() {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text(stringResource(R.string.training_nav_setup_entry)) }
    if (open) TrainingWizard { open = false }
}

@Composable
internal fun TrainingWizard(
    clientFactory: (kotlinx.coroutines.CoroutineScope) -> TrainingClient = ::InProcessTrainingClient,
    dismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    val wizard = remember(scope) { TrainingProvisioning(scope, clientFactory(scope)) { prompt = it } }
    val state by wizard.state.collectAsState()
    var secret by remember { mutableStateOf(charArrayOf()) }
    fun closeWizard() {
        secret.fill('\u0000')
        wizard.cancel()
        dismiss()
    }
    DisposableEffect(wizard) {
        onDispose {
            secret.fill('\u0000')
            wizard.cancel()
        }
    }
    AlertDialog(
        onDismissRequest = ::closeWizard,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(stringResource(R.string.training_nav_setup_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.training_nav_setup_disclosure))
                Text(stringResource(R.string.training_nav_setup_network, state.network))
                val phaseLabel = when (state.clientPhase) {
                    TrainingClientPhase.Idle -> R.string.training_nav_setup_idle
                    TrainingClientPhase.Transferring -> R.string.training_nav_setup_transferring
                    TrainingClientPhase.Configured -> R.string.training_nav_setup_configured
                }
                Text(stringResource(R.string.training_nav_setup_phase, stringResource(phaseLabel)))
                when (state.phase) {
                    TrainingPhase.Permission -> {
                        val permissionLabel = when (prompt) {
                            TrainingProfile.Ble.permission -> stringResource(R.string.training_nav_setup_nearby_device)
                            TrainingProfile.SoftAp.permission -> stringResource(R.string.training_nav_setup_nearby_wifi)
                            else -> prompt
                        }
                        Text(stringResource(R.string.training_nav_setup_permission, permissionLabel))
                        Button(onClick = { wizard.permission(true) }) { Text(stringResource(R.string.training_nav_setup_allow)) }
                        TextButton(onClick = { wizard.permission(false) }) { Text(stringResource(R.string.training_nav_setup_deny)) }
                    }
                    TrainingPhase.Ready -> {
                        val transport = when (state.profile) {
                            TrainingProfile.Ble -> "BLE"
                            TrainingProfile.SoftAp -> "SoftAP"
                            else -> error("Ready requires a supported training profile")
                        }
                        Text(stringResource(R.string.training_nav_setup_robot, transport))
                        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                            OutlinedTextField(
                                value = secret.concatToString(),
                                onValueChange = { value ->
                                    secret.fill('\u0000')
                                    secret = value.toCharArray()
                                },
                                label = { Text(stringResource(R.string.training_nav_setup_password)) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                            )
                        }
                        Button(enabled = secret.isNotEmpty(), onClick = {
                            wizard.confirm(secret)
                            secret = charArrayOf()
                        }) { Text(stringResource(R.string.training_nav_setup_confirm)) }
                    }
                    TrainingPhase.Transferring -> Text(stringResource(R.string.training_nav_setup_wait))
                    TrainingPhase.Confirmed -> Text(stringResource(R.string.training_nav_setup_confirmed))
                    else -> {
                        when (state.phase) {
                            TrainingPhase.Denied -> Text(stringResource(R.string.training_nav_setup_denied))
                            TrainingPhase.UnknownModel -> Text(stringResource(R.string.training_nav_setup_unknown))
                            TrainingPhase.UnsupportedTransport -> Text(stringResource(R.string.training_nav_setup_unsupported))
                            TrainingPhase.Insecure -> Text(stringResource(R.string.training_nav_setup_insecure))
                            TrainingPhase.TimedOut -> Text(stringResource(R.string.training_nav_setup_timeout))
                            TrainingPhase.Failed -> Text(stringResource(R.string.training_nav_setup_failed))
                            else -> Unit
                        }
                        OutlinedButton(onClick = { wizard.select(TrainingProfile.Ble) }) { Text(stringResource(R.string.training_nav_setup_ble)) }
                        OutlinedButton(onClick = { wizard.select(TrainingProfile.SoftAp) }) { Text(stringResource(R.string.training_nav_setup_softap)) }
                        TextButton(onClick = { wizard.select(TrainingProfile.Unknown) }) { Text(stringResource(R.string.training_nav_setup_try_unknown)) }
                        TextButton(onClick = { wizard.select(TrainingProfile.Unsupported) }) { Text(stringResource(R.string.training_nav_setup_try_unsupported)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = ::closeWizard) {
                Text(stringResource(if (state.phase == TrainingPhase.Transferring) {
                    R.string.training_nav_setup_cancel
                } else R.string.training_nav_setup_close))
            }
        }
    )
}
