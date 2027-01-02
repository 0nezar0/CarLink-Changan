package com.carlink.app.ui.settings

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.carlink.app.R
import com.carlink.core.autokit.AutoKitCarPlayLogoPreference
import com.carlink.core.connection.CarPlayLogo
import com.shilapi.xcertplay.documentPickerIsSystem
import com.shilapi.xcertplay.launchCarButtonImagePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings › Car. Only the next CarPlay handshake reads the stored artwork. */
@Composable
internal fun CarPlayLogoRows() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var custom by remember { mutableStateOf(CarPlayLogo.hasCustom(context)) }
    var uploadEnabled by remember { mutableStateOf(AutoKitCarPlayLogoPreference.isEnabled(context)) }
    var busy by remember { mutableStateOf(false) }
    val error = stringResource(R.string.carlink_carplay_logo_error)
    val showError = { Toast.makeText(context, error, Toast.LENGTH_LONG).show() }
    val picked: (Uri?) -> Unit = { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    val success = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use {
                                CarPlayLogo.save(context, it)
                            } ?: false
                        }.getOrDefault(false)
                    }
                    custom = CarPlayLogo.hasCustom(context)
                    if (!success) showError()
                } finally {
                    busy = false
                }
            }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), picked)
    val get = rememberLauncherForActivityResult(ActivityResultContracts.GetContent(), picked)
    val choose = {
        launchCarButtonImagePicker(
            openDocument = { open.launch(arrayOf("image/*")) },
            getContent = { get.launch("image/*") },
            documentPickerIsSystem = runCatching { context.documentPickerIsSystem() }.getOrDefault(true),
        ).onFailure { showError() }
        Unit
    }

    ChoiceRow(
        title = stringResource(R.string.carlink_carplay_logo),
        value = stringResource(if (custom) R.string.carlink_carplay_logo_custom else R.string.carlink_carplay_logo_automatic),
        onClick = choose,
        description = stringResource(R.string.carlink_carplay_logo_detail),
        icon = R.drawable.carlink_ic_directions_car,
        enabled = !busy,
        tags = { NextConnectionTag() },
    )
    if (custom) {
        GroupDivider()
        ChoiceRow(
            title = stringResource(R.string.carlink_carplay_logo_reset),
            value = stringResource(R.string.carlink_carplay_logo_automatic),
            onClick = {
                busy = true
                scope.launch {
                    try {
                        val success = withContext(Dispatchers.IO) {
                            runCatching {
                                AutoKitCarPlayLogoPreference.setEnabled(context, false)
                                CarPlayLogo.reset(context)
                                !CarPlayLogo.hasCustom(context)
                            }.getOrDefault(false)
                        }
                        custom = CarPlayLogo.hasCustom(context)
                        uploadEnabled = AutoKitCarPlayLogoPreference.isEnabled(context)
                        if (!success) showError()
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            icon = R.drawable.carlink_ic_directions_car,
            tags = { NextConnectionTag() },
        )
    }
    GroupDivider()
    SwitchRow(
        title = stringResource(R.string.carlink_carplay_logo_autokit_upload),
        checked = uploadEnabled,
        onCheckedChange = { enabled ->
            AutoKitCarPlayLogoPreference.setEnabled(context, enabled)
            uploadEnabled = AutoKitCarPlayLogoPreference.isEnabled(context)
        },
        description = stringResource(R.string.carlink_carplay_logo_autokit_upload_detail),
        enabled = !busy && (custom || uploadEnabled),
        icon = R.drawable.carlink_ic_directions_car,
        tags = { NextConnectionTag() },
    )
}
