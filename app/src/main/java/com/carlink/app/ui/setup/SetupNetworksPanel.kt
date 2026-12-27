package com.carlink.app.ui.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.carlink.app.R
import com.carlink.app.ui.premium.GlassButton
import com.carlink.app.ui.settings.GlassGroup
import com.carlink.app.ui.settings.WifiField
import com.carlink.app.ui.theme.CarLinkTokens
import com.carlink.core.settings.SystemWifi
import com.carlink.core.settings.WifiDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The networks step: the car hotspot and Same Wi-Fi, each with the name and password fields of the
 * Settings Wi-Fi sheets ([WifiField]), so the first wireless connection does not stop to ask for them.
 */
@Composable
internal fun NetworksPanel(ui: SetupUi, actions: SetupActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gap = CarLinkTokens.dimens.targetGap

    // Null until the driver types: the section then shows its prefill, which may arrive later.
    var carSsid by rememberSaveable { mutableStateOf<String?>(null) }
    var carPassword by rememberSaveable { mutableStateOf<String?>(null) }
    var fromCar by remember { mutableStateOf<WifiDetails?>(null) }
    var reading by remember { mutableStateOf(false) }
    var unreadable by rememberSaveable { mutableStateOf(false) }
    var carReveal by rememberSaveable { mutableStateOf(false) }
    val savedCar = ui.networks.carHotspot
    LaunchedEffect(Unit) {
        if (savedCar.ssid.isEmpty()) {
            fromCar = withContext(Dispatchers.IO) { runCatching { SystemWifi.readHotspot(context.applicationContext, allowRoot = false) }.getOrNull() }
        }
    }
    val carPrefill = prefillCarHotspot(savedCar, fromCar)
    val car = WifiDetails(carSsid ?: carPrefill.ssid, carPassword ?: carPrefill.password)
    val readFromCar: () -> Unit = {
        if (!reading) scope.launch {
            reading = true
            val found = actions.readCarHotspot()
            reading = false
            unreadable = found == null
            if (found != null) { carSsid = found.ssid; carPassword = found.password }
        }
    }

    var sameSsid by rememberSaveable { mutableStateOf<String?>(null) }
    var samePassword by rememberSaveable { mutableStateOf<String?>(null) }
    var sameReveal by rememberSaveable { mutableStateOf(false) }
    val samePrefill = prefillSameWifi(ui.networks.sameWifi, ui.networks.joinedWifi)
    val same = WifiDetails(sameSsid ?: samePrefill.ssid, samePassword ?: samePrefill.password)
    val joined = ui.networks.joinedWifi

    LaunchedEffect(car, same) { actions.networksEdited(car, same) }

    Column {
        NetworkSectionCard(stringResource(R.string.carlink_setup_network_car_hotspot),
            stringResource(R.string.carlink_setup_network_car_hotspot_hint), car, ui.networks.showErrors,
            carReveal, { carReveal = !carReveal }, { carSsid = it }, { carPassword = it }) {
            GlassButton(stringResource(if (reading) R.string.carlink_settings_hotspot_reading else R.string.carlink_settings_hotspot_read),
                readFromCar, icon = R.drawable.carlink_ic_wifi_tethering)
            if (unreadable) {
                Spacer(Modifier.height(gap))
                Text(stringResource(R.string.carlink_settings_hotspot_unreadable), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(gap * 1.5f))
        NetworkSectionCard(stringResource(R.string.carlink_setup_network_same_wifi),
            stringResource(R.string.carlink_setup_network_same_wifi_hint), same, ui.networks.showErrors,
            sameReveal, { sameReveal = !sameReveal }, { sameSsid = it }, { samePassword = it }) {
            if (!joined.isNullOrEmpty() && joined != same.ssid) {
                GlassButton(stringResource(R.string.carlink_settings_wifi_use_current, joined), {
                    sameSsid = joined
                    scope.launch { actions.readSavedWifiPassword(joined)?.let { samePassword = it } }
                }, icon = R.drawable.carlink_ic_wifi)
            }
        }
    }
}

@Composable
private fun NetworkSectionCard(
    title: String,
    hint: String,
    details: WifiDetails,
    showErrors: Boolean,
    reveal: Boolean,
    onReveal: () -> Unit,
    onSsid: (String) -> Unit,
    onPassword: (String) -> Unit,
    buttons: @Composable () -> Unit,
) {
    val gap = CarLinkTokens.dimens.targetGap
    val invalid = showErrors && networkSection(details) == NetworkSection.INVALID
    val nameError = details.ssid.toByteArray(Charsets.UTF_8).size > 32 || (details.ssid.isEmpty() && details.password.isNotEmpty())
    val passwordError = details.password.isNotEmpty() && details.password.length !in 8..63
    GlassGroup {
        Column(Modifier.padding(if (com.carlink.app.ui.settings.isCar) 24.dp else 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(gap))
            buttons()
            Spacer(Modifier.height(gap))
            WifiField(details.ssid, onSsid, stringResource(R.string.carlink_settings_wifi_name), R.drawable.carlink_ic_wifi,
                error = if (invalid && nameError) stringResource(R.string.carlink_settings_wifi_name_error) else null)
            Spacer(Modifier.height(gap))
            WifiField(details.password, onPassword, stringResource(R.string.carlink_settings_wifi_password), R.drawable.carlink_ic_lock,
                error = if (invalid && passwordError) stringResource(R.string.carlink_settings_wifi_password_error) else null,
                password = true, reveal = reveal, onReveal = onReveal)
        }
    }
}
