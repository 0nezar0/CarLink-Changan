package com.carlink.legacy.ui

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.carlink.legacy.diagnostics.CheckFix
import com.carlink.legacy.diagnostics.CheckResult
import com.carlink.legacy.diagnostics.CheckStatus
import com.carlink.legacy.diagnostics.LinkStage
import com.carlink.legacy.diagnostics.LogLine
import com.carlink.legacy.diagnostics.LogSource
import com.shilapi.xcertplay.host.R

internal object DiagnosticsSamples {
    fun checks(c: Context, bad: Boolean): List<CheckResult> {
        val screen = CheckFix.Screen(Intent())
        val problems = if (!bad) emptyList() else listOf(
            CheckResult(CheckStatus.FAIL, c.getString(R.string.carlink_diag_bt_off), c.getString(R.string.carlink_diag_bt_off_body), screen),
            CheckResult(CheckStatus.WARN, c.getString(R.string.carlink_diag_battery_on), c.getString(R.string.carlink_diag_battery_body), screen),
            CheckResult(CheckStatus.WARN, c.getString(R.string.carlink_diag_overlay_missing), c.getString(R.string.carlink_diag_overlay_body), screen),
            CheckResult(CheckStatus.INFO, c.getString(R.string.carlink_diag_auto_off), c.getString(R.string.carlink_diag_auto_off_body), CheckFix.ConnectionSettings),
        )
        return problems + listOf(
            CheckResult(CheckStatus.PASS, c.getString(R.string.carlink_diag_auth_ok), c.getString(R.string.carlink_diag_auth_bundled)),
            CheckResult(CheckStatus.PASS, c.getString(R.string.carlink_diag_avc_ok),
                c.getString(R.string.carlink_diag_decoder_detail, ltrValue("OMX.allwinner.video.decoder.avc"), ltrValue("1920×1088"))),
        )
    }

    fun session(c: Context) = CarLinkDiagnosticsLayout.Session(
        LinkStage.CONNECTED, "iPhone", SystemClock.elapsedRealtime() - 125_000, null, listOf(
            c.getString(R.string.carlink_diag_tile_engine) to "CarPlay",
            c.getString(R.string.carlink_diag_tile_transport) to c.getString(R.string.carlink_home_net_hotspot),
            c.getString(R.string.carlink_status_resolution) to ltrValue("1024×600"),
            c.getString(R.string.carlink_status_fps) to c.getString(R.string.carlink_status_fps_value, 30),
            c.getString(R.string.carlink_status_incoming_fps) to c.getString(R.string.carlink_status_picture_background),
            c.getString(R.string.carlink_status_decoder) to c.getString(R.string.carlink_status_decoder_hardware, ltrValue("OMX.allwinner.video.decoder.avc")),
            c.getString(R.string.carlink_status_dropped) to "0",
        ))

    fun log(): List<LogLine> {
        val t = 1_798_500_000_000L
        return listOf(
            LogLine(t, LogSource.CARPLAY, null, "video stats rx=29.8fps shown=29.7fps kbps=4200"),
            LogLine(t - 2_000, LogSource.CARLINK, null, "Connect: android auto reconnect"),
            LogLine(t - 4_000, LogSource.CARPLAY, 'W', "timeout waiting for the phone, retrying"),
            LogLine(t - 6_000, LogSource.ANDROID_AUTO, 'E', "Handshake failed"),
        )
    }
}
