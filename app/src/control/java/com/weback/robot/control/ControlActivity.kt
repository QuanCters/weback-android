package com.weback.robot.control

import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.weback.robot.BuildConfig
import com.weback.robot.R
import com.weback.robot.core.AndroidAuthMonotonicClock
import com.weback.robot.ui.theme.WeBackTheme
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ControlActivity : ComponentActivity() {
    private var session by mutableStateOf<ControlSession?>(null)
    private var previous by mutableStateOf<ControlState?>(null)
    private var invalidProfile by mutableStateOf(false)
    private var loginJob: Job? = null
    private var importJob: Job? = null
    private var resumed = false
    private val chooseProfile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && BuildConfig.CONTROL_PROFILE_SHA256.isNotEmpty()) {
            importJob = lifecycleScope.launch {
                val binding = withContext(Dispatchers.IO) { readProfile(uri) }
                invalidProfile = binding == null
                if (binding != null && session == null && previous == null) startSession(binding)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val pending = savedInstanceState?.getString("unconfirmedAction")
        R8sAction.entries.firstOrNull { it.name == pending }?.let {
            previous = ControlState(ControlPhase.DISCONNECTED, outcome = ControlOutcome.UNKNOWN, lastAction = it)
        }
        setContent {
            WeBackTheme {
                val owner = session
                val ended = previous
                if (owner == null && ended == null) {
                    if (BuildConfig.CONTROL_PROFILE_SHA256.isNotEmpty()) {
                        Surface(Modifier.fillMaxSize()) {
                            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
                                Text(stringResource(R.string.control_profile_hint))
                                if (invalidProfile) Text(stringResource(R.string.control_profile_invalid))
                                Button(onClick = { chooseProfile.launch(arrayOf("application/json")) }) {
                                    Text(stringResource(R.string.control_choose_profile))
                                }
                            }
                        }
                    }
                } else key(owner) {
                    val state = owner?.state?.collectAsStateWithLifecycle()?.value ?: checkNotNull(ended)
                    LaunchedEffect(owner) {
                        if (owner != null) while (true) {
                            owner.tick()
                            delay(500)
                        }
                    }
                    ControlScreen(
                        state = state,
                        onLogin = { input ->
                            if (resumed && owner != null && session === owner && loginJob?.isActive != true) {
                                loginJob = lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    owner.login(input)
                                }
                            } else input.wipeSecret()
                        },
                        onSelect = { owner?.select() },
                        onReview = { owner?.review(it) },
                        onConfirm = { if (resumed && session === owner) owner?.confirm(it) },
                        onCancel = { owner?.cancelReview() },
                        onDisconnect = {
                            if (session === owner) {
                                if (owner == null) resetForm() else {
                                    endSession()
                                    // Acknowledge only the receipt already shown before this tap.
                                    // Closing a queued request can produce a new unknown outcome.
                                    if (previous == null || previous == state) resetForm()
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (previous == null && session == null) resetForm()
    }

    override fun onPause() {
        resumed = false
        importJob?.cancel()
        endSession()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val receipt = previous ?: session?.state?.value ?: return
        if (receipt.outcome in setOf(ControlOutcome.QUEUED, ControlOutcome.PENDING, ControlOutcome.UNKNOWN)) {
            outState.putString("unconfirmedAction", receipt.lastAction?.name)
        }
    }

    private fun startSession(binding: ControlProfile?) {
        val clock = AndroidAuthMonotonicClock
        session = ControlSession(binding, OkHttpControlCloud(binding, clock), clock, System::currentTimeMillis)
    }

    private fun endSession() {
        val owner = session ?: return
        owner.close()
        loginJob?.cancel()
        previous = owner.state.value.takeIf {
            it.outcome != ControlOutcome.NONE ||
                (it.phase == ControlPhase.SERVER_REJECTED && it.signInDetail is SignInDetail.Declined)
        }
        session = null
    }

    private fun resetForm() {
        previous = null
        if (BuildConfig.CONTROL_PROFILE_SHA256.isEmpty()) startSession(null)
    }

    private fun readProfile(uri: Uri): ControlProfile? {
        if (uri.scheme != "content") return null
        return try {
            contentResolver.openInputStream(uri)?.use { source ->
                val record = ByteArrayOutputStream()
                val buffer = ByteArray(1024)
                while (true) {
                    val count = source.read(buffer)
                    if (count == -1) break
                    if (count <= 0 || record.size() + count > ControlProfile.MAX_BYTES) return null
                    record.write(buffer, 0, count)
                }
                ControlProfile.parse(record.toByteArray(), BuildConfig.CONTROL_PROFILE_SHA256)
                    ?.takeIf { it.validUntilUtcMs > System.currentTimeMillis() }
            }
        } catch (_: Exception) {
            null
        }
    }
}
