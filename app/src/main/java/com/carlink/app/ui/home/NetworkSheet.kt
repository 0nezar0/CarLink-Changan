package com.carlink.app.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.carlink.app.R
import com.carlink.app.ui.settings.ChoiceSheet
import com.carlink.app.ui.settings.Preset
import com.carlink.app.ui.settings.connectionMethodLabel
import com.carlink.app.ui.settings.methodIcon
import com.carlink.app.ui.settings.rememberWifiDirectHere
import com.carlink.app.ui.settings.shownConnectionMethods
import com.carlink.core.settings.ConnectionMethod
import com.carlink.core.settings.WirelessPath

/**
 * Opened from Home's Network status: the same connection types as Settings › Connection, so the
 * driver can switch without leaving Home. The choice applies from the next connection.
 */
@Composable
internal fun NetworkSheet(ui: HomeUi, actions: HomeActions, onDismiss: () -> Unit) {
    // On the cable the wireless path is not in use: say so instead of naming the one the next start would try.
    val usb = onUsbSession(homeMode(ui.home, ui.permissionsNeeded, ui.cableOnly, ui.bluetoothViaModule), ui.home.link)
    val now = when (ui.network?.path) {
        WirelessPath.SAME_WIFI -> stringResource(R.string.carlink_settings_method_same_wifi)
        WirelessPath.CAR_HOTSPOT -> stringResource(R.string.carlink_home_net_hotspot)
        WirelessPath.HEADUNIT_SERVER -> stringResource(R.string.carlink_home_net_headunit_server)
        WirelessPath.WIFI_DIRECT, null -> stringResource(R.string.carlink_home_net_direct)
    }
    val selected = ui.network?.method ?: ConnectionMethod.AUTOMATIC
    ChoiceSheet(
        stringResource(R.string.carlink_home_network_sheet_title),
        // The same sentence as Settings' sheet, then what is in use right now.
        stringResource(R.string.carlink_settings_method_sheet_body) + "\n" +
            if (usb) stringResource(R.string.carlink_transport_connected_cable) else stringResource(R.string.carlink_home_network_using, now),
        nextConnection = true,
        options = shownConnectionMethods(rememberWifiDirectHere(), selected).map { m ->
            Preset(m, connectionMethodLabel(m), stringResource(com.carlink.app.ui.settings.connectionMethodDetail(m)), methodIcon(m))
        },
        selected = selected,
        onSelect = { m -> actions.setConnectionMethod(m); onDismiss() },
        onDismiss = onDismiss,
    )
}
