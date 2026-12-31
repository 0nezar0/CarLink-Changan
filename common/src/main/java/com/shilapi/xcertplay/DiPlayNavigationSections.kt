// SPDX-License-Identifier: AGPL-3.0-only
// UI copy and visual language adapted from DiAuto. See docs/THIRD_PARTY_NOTICES.md.
package com.shilapi.xcertplay

import android.os.Build
import android.widget.*
import com.shilapi.xcertplay.host.R

internal fun DiPlayActivity.addLocationSections(content: LinearLayout) {
    filteredSection(content, SettingsSection.LOCATION,
        getString(R.string.location), R.drawable.ic_dp_navigation) { card ->
        toggle(card, getString(R.string.report_location_to_iphone),
            getString(R.string.sends_precise_android_location_as_carplay_gps_data_when_th),
            AirPlayPersistence.loadLocationReportingEnabled(this), save = permissions::onLocationReportingChanged)
        card.addView(label(getString(R.string.location_reporting_reconnects), 14, MUTED))
    }
    // Cluster video does not require a BYD navigation broadcast receiver.
}

internal fun DiPlayActivity.addNavigationSections(content: LinearLayout) {
    filteredSection(content, SettingsSection.CLUSTER_MAP,
        getString(R.string.carplay_map_on_instrument_cluster_experimental), R.drawable.ic_dp_dashboard) { card ->
        val clusterMapEnabled = AirPlayPersistence.loadClusterMapEnabled(this)
        reconnectingToggle(card, getString(R.string.carplay_map_on_instrument_cluster_experimental),
            getString(R.string.shows_the_iphone_s_cluster_map_virtual_stream_description),
            clusterMapEnabled) {
            AirPlayPersistence.saveClusterMapEnabled(this, it)
            render()
        }
        // Issue #119: 悬浮小白点，点击打开 DiPlay（部分车机无法添加桌面快捷方式）
        toggle(card, getString(R.string.floating_dot),
            getString(R.string.floating_dot_description),
            AirPlayPersistence.loadFloatingDot(this)) {
            AirPlayPersistence.saveFloatingDot(this, it)
            if (it && !FloatingDotOverlay.permitted(this)) permissions.openOverlayPermission()
            else FloatingDotOverlay.setEnabled(this, it)
            render()
        }
        if (clusterMapEnabled) {
            toggle(card, getString(R.string.center_map_card),
                getString(R.string.center_map_card_virtual_description),
                AirPlayPersistence.loadCenterMapOverlay(this)) {
                AirPlayPersistence.saveCenterMapOverlay(this, it)
                if (it && !CenterMapOverlay.permitted(this)) permissions.openOverlayPermission()
                render()
            }
            if (AirPlayPersistence.loadCenterMapOverlay(this)) {
                toggle(card, getString(R.string.center_map_follows_dashboard), getString(R.string.center_map_follows_dashboard_description),
                    AirPlayPersistence.loadCenterMapFollowsDashboard(this)) {
                    AirPlayPersistence.saveCenterMapFollowsDashboard(this, it)
                }
                toggle(card, getString(R.string.center_map_auto_hide), getString(R.string.center_map_auto_hide_description),
                    AirPlayPersistence.loadCenterMapAutoHide(this)) {
                    AirPlayPersistence.saveCenterMapAutoHide(this, it)
                }
            }
            toggle(card, getString(R.string.launcher_map_sharing), getString(R.string.launcher_map_sharing_description),
                AirPlayPersistence.loadLauncherMapSharing(this)) {
                AirPlayPersistence.saveLauncherMapSharing(this, it)
            }
            if (AirPlayPersistence.loadCenterMapOverlay(this)) {
                val overlay = CenterMapOverlay.permitted(this)
                card.addView(label(if (overlay) getString(R.string.center_map_overlay_allowed)
                    else getString(R.string.center_map_overlay_missing, packageName), 14, if (overlay) MUTED else WARNING))
                val usage = HomeScreenMonitor.hasAccess(this)
                card.addView(label(if (usage) getString(R.string.center_map_auto_hide_active)
                    else getString(R.string.center_map_auto_hide_needed), 14, if (usage) MUTED else WARNING))
                if (!usage) {
                    card.addView(button(getString(R.string.btn_auto_apply_permissions), false) { permissions.autoApplyPermissions() }, matchButton(8, 54))
                }
            }
        }
    }
}
