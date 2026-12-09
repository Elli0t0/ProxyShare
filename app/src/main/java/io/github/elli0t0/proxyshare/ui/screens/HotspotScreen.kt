package io.github.elli0t0.proxyshare.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.elli0t0.proxyshare.R
import io.github.elli0t0.proxyshare.hotspot.ShizukuGate
import io.github.elli0t0.proxyshare.hotspot.ShizukuState
import io.github.elli0t0.proxyshare.hotspot.TetherClient
import io.github.elli0t0.proxyshare.ui.components.SectionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import rikka.shizuku.Shizuku

/**
 * Settings > Hotspot mode (no proxy): Shizuku status with the one
 * button that fits, plus "Check this phone" against the shell-side
 * compatibility check. No session, no tethering yet.
 */
@Composable
fun HotspotScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var gateState by remember { mutableStateOf(ShizukuGate.currentState(context)) }
    var checking by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        gateState = ShizukuGate.currentState(context)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh() }
    DisposableEffect(Unit) {
        val permissionListener = Shizuku.OnRequestPermissionResultListener { _, _ ->
            refresh()
        }
        val binderListener = Shizuku.OnBinderReceivedListener { refresh() }
        Shizuku.addRequestPermissionResultListener(permissionListener)
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        onDispose {
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            Shizuku.removeBinderReceivedListener(binderListener)
            TetherClient.disconnect(context)
        }
    }

    SectionCard(
        title = stringResource(R.string.settings_hotspot),
        modifier = modifier,
    ) {
        Text(
            text = when (val state = gateState) {
                ShizukuState.NotInstalled ->
                    stringResource(R.string.hotspot_status_not_installed)
                ShizukuState.NotRunning ->
                    stringResource(R.string.hotspot_status_not_running)
                ShizukuState.PermissionRequired ->
                    stringResource(R.string.hotspot_status_permission)
                is ShizukuState.Ready -> stringResource(
                    if (state.isRoot) R.string.hotspot_status_ready_root
                    else R.string.hotspot_status_ready,
                    state.uid,
                )
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (gateState !is ShizukuState.Ready) {
            FilledTonalButton(
                onClick = { ShizukuGate.remedy(context, gateState) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(
                        when (gateState) {
                            ShizukuState.NotInstalled -> R.string.hotspot_install
                            ShizukuState.NotRunning -> R.string.hotspot_open
                            else -> R.string.hotspot_grant
                        },
                    ),
                )
            }
        }
        Button(
            onClick = {
                checking = true
                resultText = null
                errorText = null
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            TetherClient.connect(context).checkCompatibility()
                        }
                    }.onSuccess { report ->
                        resultText = formatReport(report)
                    }.onFailure { failure ->
                        errorText = failure.message ?: failure.javaClass.simpleName
                    }
                    checking = false
                    refresh()
                }
            },
            enabled = gateState is ShizukuState.Ready && !checking,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (checking) R.string.hotspot_checking else R.string.hotspot_check,
                ),
            )
        }
        resultText?.let { text ->
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
        }
        errorText?.let { text ->
            Text(
                text = stringResource(R.string.hotspot_check_failed, text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/** "Verdict: SUPPORTED" plus one reason per line, from the JSON report. */
private fun formatReport(report: String): String {
    val json = runCatching { JSONObject(report) }.getOrNull()
        ?: return report
    val verdict = json.optString("verdict", "ERROR")
    val reasons = json.optJSONArray("reasons")
    val lines = mutableListOf("Verdict: $verdict")
    if (reasons != null) {
        for (i in 0 until reasons.length()) {
            lines += reasons.optString(i)
        }
    }
    return lines.joinToString("\n")
}
