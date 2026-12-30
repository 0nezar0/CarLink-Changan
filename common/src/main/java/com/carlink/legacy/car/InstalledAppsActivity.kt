package com.carlink.legacy.car

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.carlink.legacy.ui.CarLinkPalette
import com.carlink.legacy.ui.CarLinkScale
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.carlink.legacy.ui.carLinkIcon
import com.carlink.legacy.ui.dpPx
import com.carlink.legacy.ui.glassCardDrawable
import com.carlink.legacy.ui.keepClearOfSystemBars
import com.shilapi.xcertplay.AppLocale
import com.shilapi.xcertplay.host.R

/**
 * The head unit's apps in a grid: opened by the navigation bar to start one, and by Settings
 * ([EXTRA_PICK]) to tick the apps where the car's status bar is hidden.
 */
class InstalledAppsActivity : Activity() {
    private val palette by lazy { CarLinkPalette.of(this) }
    private var apps: List<LaunchableApps.App> = emptyList()
    private val picking by lazy { intent.getBooleanExtra(EXTRA_PICK, false) }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(CarLinkScale.wrap(AppLocale.wrap(newBase)))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = dpPx(16)
        val cells = Cells()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = resources.configuration.layoutDirection
            setBackgroundColor(palette.background)
            setPadding(pad, pad, pad, pad)
            keepClearOfSystemBars()
            addView(text(20f).apply {
                setText(if (picking) R.string.carlink_settings_hide_bar_apps_heading else R.string.carlink_cs75_nav_apps)
                setPadding(0, 0, 0, pad)
            })
            addView(GridView(context).apply {
                numColumns = GridView.AUTO_FIT
                columnWidth = dpPx(140)
                horizontalSpacing = dpPx(8)
                verticalSpacing = dpPx(8)
                adapter = cells
                setOnItemClickListener { _, _, at, _ -> if (picking) { toggle(apps[at].packageName); cells.notifyDataSetChanged() } else start(apps[at].packageName) }
                setOnItemLongClickListener { _, _, at, _ -> !picking && details(apps[at].packageName) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(root)
        // Reading every icon takes a moment on an old head unit.
        val own = packageName
        val picked = if (picking) LegacySettingsPrefs.hideBarApps(this) else emptySet()
        Thread({
            val found = LaunchableApps.sorted(LaunchableApps.list(applicationContext.packageManager), own, picked)
            Handler(Looper.getMainLooper()).post { apps = found; cells.notifyDataSetChanged() }
        }, "carlink-apps").start()
    }

    private fun toggle(pkg: String) {
        if (pkg == packageName) return // always included
        val picked = LegacySettingsPrefs.hideBarApps(this)
        LegacySettingsPrefs.setHideBarApps(this, if (pkg in picked) picked - pkg else picked + pkg)
    }

    private fun start(pkg: String) {
        if (runCatching { startActivity(LaunchableApps.launchIntent(packageManager, pkg)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) finish()
        else unavailable()
    }

    private fun details(pkg: String): Boolean {
        runCatching { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))) }
            .onFailure { unavailable() }
        return true
    }

    private fun unavailable() = Toast.makeText(this, R.string.carlink_cs75_nav_apps_unavailable, Toast.LENGTH_SHORT).show()

    private fun text(sp: Float) = TextView(this).apply {
        setTextColor(palette.textPrimary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
    }

    private inner class Cells : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(at: Int) = apps[at]
        override fun getItemId(at: Int) = at.toLong()
        override fun getView(at: Int, old: View?, parent: ViewGroup): View {
            val app = apps[at]
            val ticked = picking && (app.packageName == packageName || app.packageName in LegacySettingsPrefs.hideBarApps(this@InstalledAppsActivity))
            return LinearLayout(parent.context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                val p = dpPx(12)
                setPadding(p, p, p, p)
                background = glassCardDrawable(context, palette, radiusDp = 16f, fill = if (ticked) palette.primaryContainer else palette.glassInner)
                addView(ImageView(context).apply { setImageBitmap(app.icon) }, LinearLayout.LayoutParams(dpPx(64), dpPx(64)))
                addView(text(14f).apply {
                    text = app.label
                    gravity = Gravity.CENTER
                    setLines(2)
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(0, dpPx(8), 0, 0)
                })
                if (picking) addView(carLinkIcon(R.drawable.carlink_ic_check_circle_filled, palette.primary).apply {
                    visibility = if (ticked) View.VISIBLE else View.INVISIBLE
                }, LinearLayout.LayoutParams(dpPx(20), dpPx(20)))
            }
        }
    }

    companion object { const val EXTRA_PICK = "pick" }
}
