package com.weback.robot.map.fixture

import androidx.annotation.StringRes
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun TrainingDialogEntry(owner: Any, @StringRes label: Int, open: Boolean, onOpen: () -> Unit) {
    key(owner, open) {
        // Dismissal and a retained accessibility click can arrive before the next composition.
        val available = remember { AtomicBoolean(!open) }
        DisposableEffect(available) { onDispose { available.set(false) } }
        OutlinedButton(enabled = !open, onClick = {
            if (available.compareAndSet(true, false)) onOpen()
        }) { Text(stringResource(label)) }
    }
}
