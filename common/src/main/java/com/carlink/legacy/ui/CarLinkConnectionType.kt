package com.carlink.legacy.ui

import android.content.Context
import android.content.pm.PackageManager
import com.carlink.legacy.connection.LegacyWirelessPath
import com.shilapi.xcertplay.host.R

/** Home's connection type, as in modern CarLink: the same saved choice as Settings › Connection. */
internal fun connectionTypeSheet(c: Context, path: LegacyWirelessPath, changed: (String) -> Unit = {}): CarLinkSheet {
    val saved = LegacySettingsPrefs.connectionMethod(c)
    val current = when (saved) {
        LegacySettingsPrefs.METHOD_SAME_WIFI, LegacySettingsPrefs.METHOD_CAR_HOTSPOT,
        LegacySettingsPrefs.METHOD_WIFI_DIRECT -> saved
        else -> LegacySettingsPrefs.METHOD_AUTOMATIC
    }
    val now = when (path) {
        LegacyWirelessPath.SAME_WIFI -> R.string.carlink_home_net_same_wifi
        LegacyWirelessPath.CAR_HOTSPOT -> R.string.carlink_home_net_hotspot
        LegacyWirelessPath.WIFI_DIRECT -> R.string.carlink_home_net_direct
    }
    val sheet = CarLinkSheet(
        c,
        c.getString(R.string.carlink_home_network_sheet_title),
        c.getString(R.string.carlink_home_network_sheet_now, c.getString(now)),
    ).note(c.getString(R.string.carlink_settings_applies_next))

    fun add(method: String, title: Int, detail: Int, icon: Int) {
        if (method == LegacySettingsPrefs.METHOD_WIFI_DIRECT &&
            !c.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) {
            sheet.preset(c.getString(title), c.getString(R.string.carlink_diag_p2p_missing), icon, current == method, enabled = false) {}
        } else {
            sheet.preset(c.getString(title), c.getString(detail), icon, current == method) {
                LegacySettingsPrefs.setConnectionMethod(c, method)
                changed(method)
            }
        }
    }
    add(LegacySettingsPrefs.METHOD_AUTOMATIC, R.string.carlink_settings_method_auto,
        R.string.carlink_settings_method_auto_detail, R.drawable.carlink_ic_sync)
    add(LegacySettingsPrefs.METHOD_SAME_WIFI, R.string.carlink_settings_method_same_wifi,
        R.string.carlink_settings_method_same_wifi_detail, R.drawable.carlink_ic_wifi)
    add(LegacySettingsPrefs.METHOD_CAR_HOTSPOT, R.string.carlink_settings_method_hotspot,
        R.string.carlink_settings_method_hotspot_detail, R.drawable.carlink_ic_wifi_tethering)
    add(LegacySettingsPrefs.METHOD_WIFI_DIRECT, R.string.carlink_settings_method_direct,
        R.string.carlink_settings_method_direct_detail, R.drawable.carlink_ic_p2p)
    return sheet
}
