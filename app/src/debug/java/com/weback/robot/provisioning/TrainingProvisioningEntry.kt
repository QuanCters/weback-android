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
    OutlinedButton(onClick = { open = true }) { Text("Simulator provisioning") }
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
        title = { Text("Training robot setup") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("In-process simulator only")
                Text("Client network: ${state.network}")
                Text("Client phase: ${state.clientPhase}")
                when (state.phase) {
                    TrainingPhase.Permission -> {
                        Text("Training permission: $prompt")
                        Button(onClick = { wizard.permission(true) }) { Text("Allow training permission") }
                        TextButton(onClick = { wizard.permission(false) }) { Text("Deny") }
                    }
                    TrainingPhase.Ready -> {
                        val transport = when (state.profile) {
                            TrainingProfile.Ble -> "BLE"
                            TrainingProfile.SoftAp -> "SoftAP"
                            else -> error("Ready requires a supported training profile")
                        }
                        Text("Training robot · $transport")
                        CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                            OutlinedTextField(
                                value = secret.concatToString(),
                                onValueChange = { value ->
                                    secret.fill('\u0000')
                                    secret = value.toCharArray()
                                },
                                label = { Text("Synthetic password") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                            )
                        }
                        Button(enabled = secret.isNotEmpty(), onClick = {
                            wizard.confirm(secret)
                            secret = charArrayOf()
                        }) { Text("Confirm training setup") }
                    }
                    TrainingPhase.Transferring -> Text("Waiting for the training robot")
                    TrainingPhase.Confirmed -> Text("Training setup confirmed")
                    else -> {
                        when (state.phase) {
                            TrainingPhase.Denied -> Text("Training permission denied")
                            TrainingPhase.UnknownModel -> Text("Unknown training model")
                            TrainingPhase.UnsupportedTransport -> Text("Unsupported training transport")
                            TrainingPhase.Insecure -> Text("Training link is insecure")
                            TrainingPhase.TimedOut -> Text("Training setup timed out")
                            TrainingPhase.Failed -> Text("Training setup failed")
                            else -> Unit
                        }
                        OutlinedButton(onClick = { wizard.select(TrainingProfile.Ble) }) { Text("Use training BLE") }
                        OutlinedButton(onClick = { wizard.select(TrainingProfile.SoftAp) }) { Text("Use training SoftAP") }
                        TextButton(onClick = { wizard.select(TrainingProfile.Unknown) }) { Text("Try unknown model") }
                        TextButton(onClick = { wizard.select(TrainingProfile.Unsupported) }) { Text("Try unsupported transport") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = ::closeWizard) {
                Text(if (state.phase == TrainingPhase.Transferring) "Cancel training setup" else "Close")
            }
        }
    )
}
