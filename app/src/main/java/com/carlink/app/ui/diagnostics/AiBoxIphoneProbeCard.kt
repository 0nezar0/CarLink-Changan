package com.carlink.app.ui.diagnostics

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.carlink.app.R
import com.carlink.app.ui.premium.GlassButton
import com.carlink.app.ui.premium.IonButton
import com.carlink.app.ui.settings.GlassGroup
import com.carlink.app.ui.settings.GroupHeader
import com.carlink.app.ui.settings.rowPadding
import com.carlink.core.entry.AiBoxIphoneProbe
import com.carlink.core.entry.AiBoxIphoneProbe.Check
import com.carlink.core.entry.AiBoxIphoneProbe.Outcome
import com.carlink.core.entry.AiBoxIphoneProbe.Refusal
import kotlinx.coroutines.launch

/**
 * Diagnostics › AI Box in iPhone mode ([AiBoxIphoneProbe]), shown while Advanced diagnostics is on. Every
 * run is asked for and confirmed; the confirmation is only for this run, and leaving the screen stops it.
 */
@Composable
internal fun AiBoxIphoneProbeCard(sessionRunning: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<Int?>(null) }
    var confirm by remember { mutableStateOf<Check.Ready?>(null) }
    GlassGroup(header = { GroupHeader(stringResource(R.string.carlink_diag_box_probe), icon = R.drawable.carlink_ic_usb) }) {
        Column(Modifier.fillMaxWidth().padding(rowPadding)) {
            Text(stringResource(R.string.carlink_diag_box_probe_detail), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val shown = if (sessionRunning && !running) R.string.carlink_diag_box_probe_session else status
            if (shown != null) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(shown), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            if (status == R.string.carlink_diag_box_probe_done) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.carlink_diag_box_probe_advice),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!running && !sessionRunning) {
                Spacer(Modifier.height(12.dp))
                Box(Modifier.align(Alignment.End)) {
                    GlassButton(stringResource(R.string.carlink_diag_box_probe_start), icon = R.drawable.carlink_ic_search, onClick = {
                        when (val check = AiBoxIphoneProbe.check(context)) {
                            is Check.Ready -> { status = null; confirm = check }
                            is Check.Refused -> status = refusalText(check.reason)
                        }
                    })
                }
            }
        }
    }
    confirm?.let { ready ->
        val scheme = MaterialTheme.colorScheme
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.carlink_diag_box_probe_confirm_title)) },
            text = {
                Text(stringResource(R.string.carlink_diag_box_probe_confirm_body, ready.vidPid), color = scheme.onSurfaceVariant,
                    modifier = Modifier.verticalScroll(rememberScrollState()))
            },
            confirmButton = {
                IonButton(stringResource(R.string.carlink_diag_box_probe_confirm_yes), {
                    confirm = null
                    running = true
                    status = R.string.carlink_diag_box_probe_running
                    scope.launch {
                        try {
                            status = outcomeText(AiBoxIphoneProbe.run(context, ready))
                        } finally {
                            running = false
                        }
                    }
                }, icon = R.drawable.carlink_ic_check)
            },
            dismissButton = { GlassButton(stringResource(R.string.carlink_home_cancel), { confirm = null }) },
            containerColor = scheme.surfaceContainerHigh,
        )
    }
}

private fun outcomeText(outcome: Outcome): Int = when (outcome) {
    Outcome.Done -> R.string.carlink_diag_box_probe_done
    Outcome.OpenFailed -> R.string.carlink_diag_box_probe_open_failed
    is Outcome.Stopped -> R.string.carlink_diag_box_probe_stopped
    is Outcome.Refused -> refusalText(outcome.reason)
}

private fun refusalText(reason: Refusal): Int = when (reason) {
    Refusal.SESSION -> R.string.carlink_diag_box_probe_session
    Refusal.AUTOKIT -> R.string.carlink_diag_box_probe_autokit
    Refusal.NO_DEVICE -> R.string.carlink_diag_box_probe_no_device
    Refusal.SEVERAL_DEVICES -> R.string.carlink_diag_box_probe_several
    Refusal.OTHER_SHAPE -> R.string.carlink_diag_box_probe_other_shape
    Refusal.NO_PERMISSION -> R.string.carlink_diag_box_probe_no_permission
    Refusal.DEVICE_CHANGED -> R.string.carlink_diag_box_probe_changed
}
