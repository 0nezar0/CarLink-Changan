package com.carlink.legacy.ui

import android.app.TimePickerDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.carlink.legacy.connection.CarLinkConnector
import com.carlink.legacy.aibox.AiBoxUsbGrant
import com.carlink.legacy.aibox.LegacyAiBoxMode
import com.carlink.legacy.aibox.LegacyAiBoxSettings
import com.carlink.legacy.autokit.AutoKitAndroidAutoDpi
import com.carlink.legacy.autokit.AutoKitBoxInfo
import com.carlink.legacy.autokit.AutoKitBoxAudio
import com.carlink.legacy.autokit.AutoKitCarPlaySize
import com.carlink.legacy.autokit.AutoKitNightMode
import com.carlink.legacy.autokit.LegacyAutoKitActivity
import com.carlink.legacy.connection.AudioLevels
import com.carlink.legacy.connection.LiteMode
import com.carlink.legacy.connection.LegacySessionSettings
import com.carlink.legacy.car.CarBarService
import com.carlink.legacy.car.InstalledAppsActivity
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.AppLocale
import com.shilapi.xcertplay.AppThemeMode
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.host.BuildConfig
import com.shilapi.xcertplay.WheelKeyService
import com.shilapi.xcertplay.WheelZoomSettings
import com.shilapi.xcertplay.host.R
import java.util.Locale

/**
 * Faithful Android Views recreation of CarLink's modern Settings screen
 * (settings-main-ar.png & settings-boxes-ar.png) matching trial/upstream-1.1.2-base:
 * 7-category start rail in exact modern order (Connection, Display, Audio & Assistant,
 * Navigation, Car, General, Box Support), with every API 19-supported option group,
 * modern string resource, and default value.
 */
class CarLinkSettingsLayout(
    context: Context,
    private val palette: CarLinkPalette = CarLinkPalette.Dark,
    private val callbacks: Callbacks,
) : FrameLayout(context) {

    enum class Tab(val titleRes: Int, val summaryRes: Int, val iconRes: Int) {
        CONNECTION(R.string.carlink_settings_cat_connection, R.string.carlink_settings_cat_connection_summary, R.drawable.carlink_ic_link),
        AUTOKIT(R.string.carlink_settings_cat_autokit, R.string.carlink_settings_cat_autokit_summary, R.drawable.carlink_ic_box),
        AI_BOX(R.string.carlink_settings_cat_ai_box, R.string.carlink_settings_cat_ai_box_summary, R.drawable.carlink_ic_box),
        DISPLAY(R.string.carlink_settings_cat_display, R.string.carlink_settings_cat_display_summary, R.drawable.carlink_ic_display_settings),
        SOUND(R.string.carlink_settings_cat_sound, R.string.carlink_settings_cat_sound_summary, R.drawable.carlink_ic_volume_up),
        NAVIGATION(R.string.carlink_settings_cat_navigation, R.string.carlink_settings_cat_navigation_summary, R.drawable.carlink_ic_navigation),
        CAR(R.string.carlink_settings_cat_car, R.string.carlink_settings_cat_car_summary, R.drawable.carlink_ic_directions_car),
        GENERAL(R.string.carlink_settings_cat_general, R.string.carlink_settings_cat_general_summary, R.drawable.carlink_ic_tune),
        EXTRA_FEATURES(R.string.carlink_settings_cat_added_features, R.string.carlink_settings_cat_added_features_summary, R.drawable.carlink_ic_dashboard),
    }

    interface Callbacks {
        fun onBack()
        fun onOpenAbout()
        /** The next steering-wheel key pressed gets this role. */
        fun onLearnWheelKey(role: WheelZoomSettings.Role)
        fun wheelKeyBeingLearnt(): WheelZoomSettings.Role?
        fun onEnableWheelKeys()
        fun onOpenAutoKit()
        fun onLaunchAiBox()
        fun onOpenDiagnostics()
        fun onPickIphone()
        fun onEditNetwork(sameWifi: Boolean)
        fun onSetupAgain()
        fun onChooseLanguage()
        fun onAppearanceChanged()
        fun onLocationWanted()
        /** The size of CarLink's own screens changed. */
        fun onScaleChanged()
        fun onBackup()
        fun onRestore()
    }

    var selectedTab: Tab = Tab.CONNECTION
        private set

    var showAdvanced: Boolean = LegacySettingsPrefs.showAdvanced(context)
        private set

    private var versionTaps = 0

    private val railContainer: LinearLayout
    private val contentContainer: LinearLayout
    private val advancedPill: LinearLayout
    private val advancedSwitchDot: View
    /** Modern CarLink's icon for each setting, by its name on screen. */
    private val rowIcons: Map<String, Int> by lazy {
        listOf(
            R.string.carlink_settings_connection_status to R.drawable.carlink_ic_monitor_heart,
            R.string.carlink_settings_auto_bluetooth to R.drawable.carlink_ic_bluetooth,
            R.string.carlink_settings_auto_usb to R.drawable.carlink_ic_usb,
            R.string.carlink_settings_aa_on_screen to R.drawable.carlink_ic_android,
            R.string.carlink_settings_start_boot to R.drawable.carlink_ic_power_settings_new,
            R.string.carlink_settings_method to R.drawable.carlink_ic_sync,
            R.string.carlink_settings_hotspot to R.drawable.carlink_ic_wifi_tethering,
            R.string.carlink_settings_car_hotspot_button to R.drawable.carlink_ic_open_in_new,
            R.string.carlink_settings_same_wifi to R.drawable.carlink_ic_wifi,
            R.string.carlink_settings_bluetooth to R.drawable.carlink_ic_bluetooth_searching,
            R.string.carlink_settings_permissions to R.drawable.carlink_ic_lock,
            R.string.carlink_settings_picture to R.drawable.carlink_ic_aspect_ratio,
            R.string.carlink_settings_floating_switcher to R.drawable.carlink_ic_open_in_new,
            R.string.carlink_settings_daynight to R.drawable.carlink_ic_brightness_auto,
            R.string.carlink_settings_night_start to R.drawable.carlink_ic_dark_mode,
            R.string.carlink_settings_night_end to R.drawable.carlink_ic_light_mode,
            R.string.carlink_settings_sound to R.drawable.carlink_ic_volume_up,
            R.string.carlink_settings_audio_delay to R.drawable.carlink_ic_graphic_eq,
            R.string.carlink_settings_level_media to R.drawable.carlink_ic_volume_up,
            R.string.carlink_settings_level_navigation to R.drawable.carlink_ic_navigation,
            R.string.carlink_settings_level_calls to R.drawable.carlink_ic_call,
            R.string.carlink_settings_call_stream to R.drawable.carlink_ic_phone_iphone,
            R.string.carlink_settings_mic_gain to R.drawable.carlink_ic_mic,
            R.string.carlink_settings_location to R.drawable.carlink_ic_location_on,
            R.string.carlink_settings_driving_side to R.drawable.carlink_ic_directions_car,
            R.string.carlink_settings_aa_back to R.drawable.carlink_ic_android,
            R.string.carlink_settings_language to R.drawable.carlink_ic_translate,
            R.string.carlink_settings_appearance to R.drawable.carlink_ic_dark_mode,
            R.string.carlink_settings_rendering to R.drawable.carlink_ic_dashboard,
            R.string.carlink_settings_diagnostics to R.drawable.carlink_ic_monitor_heart,
            R.string.carlink_settings_version to R.drawable.carlink_ic_info,
            R.string.carlink_settings_about_open to R.drawable.carlink_ic_gavel,
            R.string.carlink_settings_advanced to R.drawable.carlink_ic_tune,
            R.string.carlink_home_kind_iphone to R.drawable.carlink_ic_phone_iphone,
            R.string.carlink_box_carplay_size to R.drawable.carlink_ic_text_fields,
            R.string.carlink_wheel_keys to R.drawable.carlink_ic_search_hands_free,
            R.string.carlink_box_aibox_enable to R.drawable.carlink_ic_box,
            R.string.carlink_box_fps to R.drawable.carlink_ic_monitor_heart,
            R.string.carlink_box_codec to R.drawable.carlink_ic_aspect_ratio,
            R.string.carlink_aibox_button to R.drawable.carlink_ic_box,
            R.string.carlink_box_autokit_enable to R.drawable.carlink_ic_box,
            R.string.carlink_box_autokit_open to R.drawable.carlink_ic_open_in_new,
            R.string.carlink_box_aa_dpi to R.drawable.carlink_ic_text_fields,
            R.string.carlink_advanced_cp_fps_title to R.drawable.carlink_ic_monitor_heart,
            R.string.settings_dock_auto_hide to R.drawable.carlink_ic_dashboard,
            R.string.settings_force_square_corners to R.drawable.carlink_ic_aspect_ratio,
            R.string.carlink_advanced_cp_adapt_pip_title to R.drawable.carlink_ic_display_settings,
            R.string.carlink_advanced_cp_hevc_title to R.drawable.carlink_ic_tune,
            R.string.carlink_advanced_cp_smooth_title to R.drawable.carlink_ic_play_arrow_filled,
            R.string.carlink_advanced_cp_buffered_music_title to R.drawable.carlink_ic_volume_up,
            R.string.settings_announcement_duck_media to R.drawable.carlink_ic_navigation,
            R.string.carlink_advanced_cp_echo_title to R.drawable.carlink_ic_call,
            R.string.carlink_advanced_cp_voice_title to R.drawable.carlink_ic_graphic_eq,
            R.string.settings_call_mic_compatibility to R.drawable.carlink_ic_mic,
            R.string.wheel_siri_key to R.drawable.carlink_ic_mic,
            R.string.wheel_keys_enable_adb to R.drawable.carlink_ic_settings,
            R.string.carlink_wheel_keep_play_pause to R.drawable.carlink_ic_search_hands_free,
            R.string.carlink_settings_same_wifi_wired to R.drawable.carlink_ic_wifi,
            R.string.carlink_repair_action to R.drawable.carlink_ic_refresh,
            R.string.carlink_settings_lite_mode to R.drawable.carlink_ic_tune,
            R.string.carlink_settings_resume_music to R.drawable.carlink_ic_play_arrow_filled,
            R.string.carlink_settings_resume_assistant to R.drawable.carlink_ic_mic,
            R.string.carlink_settings_duck_directions to R.drawable.carlink_ic_navigation,
            R.string.carlink_settings_car_brand to R.drawable.carlink_ic_directions_car,
            R.string.carlink_settings_carlink_size to R.drawable.carlink_ic_text_fields,
            R.string.carlink_settings_setup_again to R.drawable.carlink_ic_settings,
            R.string.carlink_backup_action to R.drawable.carlink_ic_ios_share,
            R.string.carlink_restore_action to R.drawable.carlink_ic_refresh,
            R.string.carlink_settings_lab_toggle to R.drawable.carlink_ic_bug_report,
            R.string.carlink_settings_hide_bar_accessibility_on to R.drawable.carlink_ic_check_circle,
            R.string.carlink_settings_hide_bar_accessibility_off to R.drawable.carlink_ic_lock,
            R.string.carlink_settings_hide_bar_all to R.drawable.carlink_ic_dashboard,
            R.string.carlink_settings_hide_bar_selected to R.drawable.carlink_ic_dashboard,
            R.string.carlink_settings_hide_bar_apps_heading to R.drawable.carlink_ic_dashboard,
            R.string.carlink_cs75_nav_title to R.drawable.carlink_ic_navigation,
            R.string.carlink_cs75_nav_hide_projection_title to R.drawable.carlink_ic_dashboard,
            R.string.carlink_cs75_nav_side_title to R.drawable.carlink_ic_sync,
            R.string.carlink_settings_hide_app_status_bar to R.drawable.carlink_ic_display_settings,
            R.string.carlink_box_floating to R.drawable.carlink_ic_open_in_new,
            R.string.carlink_box_guard to R.drawable.carlink_ic_check_circle,
            R.string.carlink_box_adb to R.drawable.carlink_ic_terminal,
            R.string.carlink_box_aibox_aa_size to R.drawable.carlink_ic_text_fields,
            R.string.carlink_box_aibox_aa_resolution to R.drawable.carlink_ic_aspect_ratio,
            R.string.carlink_box_aibox_media_level to R.drawable.carlink_ic_volume_up,
            R.string.carlink_box_aibox_navigation_level to R.drawable.carlink_ic_navigation,
            R.string.carlink_box_aibox_mic_gain to R.drawable.carlink_ic_mic,
            R.string.carlink_box_aibox_forget_devices to R.drawable.carlink_ic_refresh,
            R.string.carlink_box_info_title to R.drawable.carlink_ic_info,
        ).associate { (name, icon) -> context.getString(name) to icon } +
            (context.getString(R.string.carlink_settings_interface_size) to R.drawable.carlink_ic_text_fields)
    }
    private val railViews = HashMap<Tab, Pair<LinearLayout, View>>()
    private var wideLayout = true
    private var valueMaxWidthPx = 0
    private var narrowShowsGrid = true
    private lateinit var railScrollView: ScrollView
    private lateinit var contentScrollView: ScrollView
    private lateinit var titleView: TextView

    init {
        // Arabic that starts with a Latin name (CarPlay, Wi-Fi) still reads right to left.
        textDirection = View.TEXT_DIRECTION_LOCALE
        val isRtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        background = CarLinkAtmosphereDrawable(
            palette = palette,
            lightBiasX = if (isRtl) 0.25f else 0.75f,
            lightBiasY = 0.25f,
            plain = LegacySettingsPrefs.liteRendering(context),
        )

        val dm = resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val heightDp = dm.heightPixels / dm.density
        val wide = widthDp >= 560f
        wideLayout = wide
        valueMaxWidthPx = context.dpPx((widthDp * if (wide) 0.24f else 0.34f).toInt())
        val compact = CarLinkScale.unscaledHeightDp(context) <= 520f

        val outerH = context.dpPx(if (compact) 16 else 24)
        val outerV = context.dpPx(if (compact) 10 else 18)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(outerH, outerV, outerH, outerV)
        }

        // Top bar: Back circle + Settings title + "Show advanced" pill
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val backSize = context.dpPx(48)
        val backBtn = TextView(context).apply {
            text = if (isRtl) "→" else "←"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            background = glassCircleDrawable(context, palette)
            contentDescription = context.getString(R.string.carlink_settings_back)
            isClickable = true
            isFocusable = true
            setOnClickListener { if (!handleBack()) callbacks.onBack() }
        }
        val titleTv = TextView(context).apply {
            titleView = this
            text = context.getString(R.string.carlink_settings_title)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 18f else 22f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(context.dpPx(12), 0, context.dpPx(12), 0)
        }

        advancedSwitchDot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.textSecondary)
            }
        }
        advancedPill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCardDrawable(context, palette, radiusDp = 999f)
            setPadding(context.dpPx(12), context.dpPx(6), context.dpPx(12), context.dpPx(6))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                showAdvanced = !showAdvanced
                LegacySettingsPrefs.setShowAdvanced(context, showAdvanced)
                refreshAdvancedPill()
                renderContent()
            }
            val dotPx = context.dpPx(10)
            addView(advancedSwitchDot, LinearLayout.LayoutParams(dotPx, dotPx))
            addView(TextView(context).apply {
                text = context.getString(R.string.carlink_settings_show_advanced)
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 12f else 13f)
                setPadding(context.dpPx(8), 0, context.dpPx(4), 0)
            })
        }

        topBar.addView(backBtn, LinearLayout.LayoutParams(backSize, backSize))
        topBar.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(advancedPill, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(topBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = context.dpPx(if (compact) 10 else 16)
        })

        // Body: two-pane (rail + content) on wide/landscape, stacked on narrow portrait
        railContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for (tab in Tab.values()) {
            val indicator = View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = context.dpF(3f)
                    setColor(palette.primary)
                }
            }
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                val pv = context.dpPx(if (compact) 9 else 13)
                val ph = context.dpPx(12)
                setPadding(ph, pv, ph, pv)
                isClickable = true
                isFocusable = true
                setOnClickListener { openTab(tab) }
                addView(indicator, LinearLayout.LayoutParams(context.dpPx(3), context.dpPx(20)))
                addView(context.carLinkIcon(tab.iconRes, palette.textSecondary),
                    LinearLayout.LayoutParams(context.dpPx(20), context.dpPx(20)).apply { marginStart = context.dpPx(10) })
                addView(TextView(context).apply {
                    text = context.getString(tab.titleRes)
                    setTextColor(palette.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 13f else 15f)
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.END
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    setPadding(context.dpPx(10), 0, context.dpPx(10), 0)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            railViews[tab] = row to indicator
            railContainer.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = context.dpPx(if (compact) 6 else 8)
            })
        }
        // About ends the list of categories, as in modern CarLink: it opens the About screen.
        railContainer.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val pv = context.dpPx(if (compact) 9 else 13)
            val ph = context.dpPx(12)
            setPadding(ph, pv, ph, pv)
            isClickable = true
            isFocusable = true
            background = glassCardDrawable(context, palette, radiusDp = 14f)
            setOnClickListener { callbacks.onOpenAbout() }
            addView(View(context), LinearLayout.LayoutParams(context.dpPx(3), context.dpPx(20)))
            addView(context.carLinkIcon(R.drawable.carlink_ic_info, palette.textSecondary),
                LinearLayout.LayoutParams(context.dpPx(20), context.dpPx(20)).apply { marginStart = context.dpPx(10) })
            addView(TextView(context).apply {
                text = context.getString(R.string.carlink_settings_about)
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 13f else 15f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setPadding(context.dpPx(10), 0, context.dpPx(10), 0)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(context.carLinkIcon(R.drawable.carlink_ic_chevron_right, palette.textSecondary),
                LinearLayout.LayoutParams(context.dpPx(18), context.dpPx(18)))
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.dpPx(if (compact) 4 else 8)
            bottomMargin = context.dpPx(if (compact) 6 else 8)
        })

        contentContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val railScroll = ScrollView(context).apply {
            railScrollView = this
            isVerticalScrollBarEnabled = false
            addView(railContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        val contentScroll = ScrollView(context).apply {
            contentScrollView = this
            addView(contentContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        if (wide) {
            val panes = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                // The main edition's rail: 380 of its 810 dp canvas, at most 32 % of the width.
                val railWidth = minOf(context.dpPx(204), (dm.widthPixels * 0.32f).toInt())
                addView(railScroll, LinearLayout.LayoutParams(railWidth, LinearLayout.LayoutParams.MATCH_PARENT))
                addView(View(context), LinearLayout.LayoutParams(context.dpPx(if (compact) 14 else 19), 1))
                addView(contentScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            }
            root.addView(panes, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            // Narrow/portrait: the modern app shows a grid of category cards first, then drills
            // into the chosen category; Back returns to the grid.
            buildCategoryGrid()
            val stacked = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(railScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
                addView(contentScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            }
            root.addView(stacked, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }

        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        refreshAdvancedPill()
        selectTab(Tab.CONNECTION)
        applyNarrowVisibility()
        keepClearOfSystemBars()
    }

    private fun buildCategoryGrid() {
        railContainer.removeAllViews()
        val tabs = Tab.values().toList()
        // About is the last card, as in modern CarLink.
        for (pair in (tabs.map { it as Tab? } + null).chunked(2)) {
            val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for ((column, tab) in pair.withIndex()) {
                val card = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = glassCardDrawable(context, palette, radiusDp = 18f)
                    setPadding(context.dpPx(14), context.dpPx(14), context.dpPx(14), context.dpPx(14))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { if (tab != null) openTab(tab) else callbacks.onOpenAbout() }
                    minimumHeight = context.dpPx(112)
                    addView(context.carLinkIcon(tab?.iconRes ?: R.drawable.carlink_ic_info, palette.primary),
                        LinearLayout.LayoutParams(context.dpPx(24), context.dpPx(24)))
                    addView(TextView(context).apply {
                        text = context.getString(tab?.titleRes ?: R.string.carlink_settings_about)
                        setTextColor(palette.textPrimary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        setPadding(0, context.dpPx(10), 0, context.dpPx(4))
                    })
                    addView(TextView(context).apply {
                        text = context.getString(tab?.summaryRes ?: R.string.carlink_settings_about_summary)
                        setTextColor(palette.textSecondary)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        maxLines = 8
                        ellipsize = TextUtils.TruncateAt.END
                    })
                }
                val cardHeight = if (pair.size == 1) {
                    LinearLayout.LayoutParams.WRAP_CONTENT
                } else {
                    LinearLayout.LayoutParams.MATCH_PARENT
                }
                line.addView(card, LinearLayout.LayoutParams(0, cardHeight, 1f).apply {
                    // The outer edges line up with the title and the cards of a category.
                    if (column == 0) marginEnd = context.dpPx(6) else marginStart = context.dpPx(6)
                })
            }
            if (pair.size == 1) {
                line.addView(View(context), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    marginStart = context.dpPx(6)
                })
            }
            railContainer.addView(line, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = context.dpPx(12)
            })
        }
    }

    /** False while a narrow screen shows the category grid. */
    val categoryOpen: Boolean get() = wideLayout || !narrowShowsGrid

    fun openTab(tab: Tab) {
        if (!wideLayout) narrowShowsGrid = false
        selectTab(tab)
        contentScrollView.scrollTo(0, 0)
        applyNarrowVisibility()
    }

    private fun applyNarrowVisibility() {
        if (wideLayout) return
        railScrollView.visibility = if (narrowShowsGrid) View.VISIBLE else View.GONE
        contentScrollView.visibility = if (narrowShowsGrid) View.GONE else View.VISIBLE
        titleView.text = if (narrowShowsGrid) context.getString(R.string.carlink_settings_title)
            else context.getString(selectedTab.titleRes)
    }

    /** Back inside Settings: on narrow screens a category returns to the grid first. */
    fun handleBack(): Boolean {
        if (!wideLayout && !narrowShowsGrid) {
            narrowShowsGrid = true
            applyNarrowVisibility()
            return true
        }
        return false
    }

    fun selectTab(tab: Tab) {
        selectedTab = tab
        for ((t, pair) in railViews) {
            val (row, indicator) = pair
            val active = t == tab
            row.background = glassCardDrawable(
                context, palette, radiusDp = 14f,
                fill = if (active) palette.primaryContainer else palette.glassFill,
            )
            indicator.visibility = if (active) View.VISIBLE else View.INVISIBLE
        }
        findSelectedInRail = true // once the new layout is in place
        renderContent()
    }

    private var findSelectedInRail = false

    /** On a short screen the list of categories scrolls: the open one must be in sight. */
    private fun showSelectedInRail() {
        if (!wideLayout) return
        val row = railViews[selectedTab]?.first ?: return
        val shown = railScrollView.scrollY..(railScrollView.scrollY + railScrollView.height - row.height)
        if (row.top !in shown) railScrollView.scrollTo(0, row.top - (railScrollView.height - row.height) / 2)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        findSelectedInRail = true
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (findSelectedInRail) showSelectedInRail()
        findSelectedInRail = false // the driver's own scrolling is left alone
    }

    /** Shows the current values again, after a dialog outside this view changed one. */
    fun refresh() = renderContent()

    /** One choice of a setting: its value, name and, for a choice that needs it, what it does. */
    private class Choice<T>(val value: T, val name: String, val detail: String? = null)

    /** A row that opens the list of its choices, as modern CarLink's sheets do. */
    private fun <T> choiceRow(title: String, subtitle: String, choices: List<Choice<T>>, current: T, onPick: (T) -> Unit) =
        actionRow(title, subtitle, choices.firstOrNull { it.value == current }?.name ?: current.toString()) {
            val sheet = CarLinkSheet(context, title, subtitle)
            for (item in choices) sheet.choice(item.name, item.detail, selected = item.value == current) {
                onPick(item.value)
                renderContent()
            }
            sheet.show()
        }

    private fun <T> choice(value: T, name: Int, detail: Int? = null) =
        Choice(value, context.getString(name), detail?.let(context::getString))

    /** One size for CarPlay and Android Auto, as modern CarLink's Display settings; it applies at the next connection. */
    private fun projectionSizeRow(): View {
        val current = LegacySettingsPrefs.interfaceSize(context)
        val title = context.getString(R.string.carlink_settings_interface_size)
        val subtitle = context.getString(R.string.carlink_settings_interface_size_detail)
        val presets = listOf(
            Choice(LegacySettingsPrefs.SIZE_SMALL, context.getString(R.string.carlink_settings_size_small),
                context.getString(R.string.carlink_settings_size_small_detail)),
            Choice(LegacySettingsPrefs.SIZE_MEDIUM, context.getString(R.string.carlink_settings_size_medium),
                context.getString(R.string.carlink_settings_size_medium_detail)),
            Choice(LegacySettingsPrefs.SIZE_LARGE, context.getString(R.string.carlink_settings_size_large),
                context.getString(R.string.carlink_settings_size_large_detail)),
            Choice(LegacySettingsPrefs.SIZE_EXTRA_LARGE, context.getString(R.string.carlink_settings_size_extra_large),
                context.getString(R.string.carlink_settings_size_extra_large_detail)),
        )
        val customName = context.getString(R.string.carlink_settings_custom)
        val value = presets.firstOrNull { it.value == current }?.name ?: customName
        return actionRow(title, subtitle, value) {
            val sheet = CarLinkSheet(context, title, subtitle)
                .note(context.getString(R.string.carlink_settings_applies_next))
            for (item in presets) sheet.preset(item.name, item.detail, null, selected = item.value == current) {
                LegacySettingsPrefs.setProjectionSize(context, item.value)
                renderContent()
            }
            if (current == LegacySettingsPrefs.SIZE_CUSTOM) {
                sheet.preset(customName, context.getString(R.string.carlink_settings_custom_detail),
                    R.drawable.carlink_ic_tune, selected = true, enabled = false) {}
            }
            sheet.show()
        }
    }

    private fun levelRow(title: Int, subtitle: Int, choices: List<Int>, current: Int, onPick: (Int) -> Unit) =
        choiceRow(context.getString(title), context.getString(subtitle), choices.map { Choice(it, dbLabel(it)) }, current, onPick)

    private fun timeRow(title: Int, minute: Int, onPick: (Int) -> Unit) =
        actionRow(context.getString(title), "", String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60)) {
            TimePickerDialog(context, { _, hour, min -> onPick(hour * 60 + min); renderContent() },
                minute / 60, minute % 60, DateFormat.is24HourFormat(context)).show()
        }

    private fun refreshAdvancedPill() {
        (advancedSwitchDot.background as? GradientDrawable)?.setColor(
            if (showAdvanced) palette.primary else palette.textSecondary
        )
    }

    private fun renderContent() {
        contentContainer.removeAllViews()
        val tab = selectedTab

        // A narrow screen already has the category's name in the top bar.
        if (wideLayout) contentContainer.addView(TextView(context).apply {
            text = context.getString(tab.titleRes)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        })
        contentContainer.addView(TextView(context).apply {
            text = context.getString(tab.summaryRes)
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, context.dpPx(4), 0, context.dpPx(14))
        })

        when (tab) {
            Tab.CONNECTION -> buildConnectionCards()
            Tab.DISPLAY -> buildDisplayCards()
            Tab.SOUND -> buildSoundCards()
            Tab.NAVIGATION -> buildNavigationCards()
            Tab.CAR -> buildCarCards()
            Tab.GENERAL -> buildGeneralCards()
            Tab.AUTOKIT -> buildAutoKitCards()
            Tab.AI_BOX -> buildAiBoxCards()
            Tab.EXTRA_FEATURES -> buildExtraFeaturesCards()
        }

        if (showAdvanced && tab != Tab.AUTOKIT && tab != Tab.AI_BOX && tab != Tab.EXTRA_FEATURES) buildAdvancedCard(tab)
        followLanguageDirection()
    }

    private fun buildConnectionCards() {
        if (LegacySettingsPrefs.autoConnectPaused(context)) {
            val pausedCard = glassCard()
            pausedCard.addView(actionRow(
                title = context.getString(R.string.carlink_settings_paused_title),
                subtitle = context.getString(R.string.carlink_settings_paused_body),
                value = context.getString(R.string.carlink_settings_resume),
                onClick = { LegacySettingsPrefs.setAutoConnectPaused(context, false); renderContent() },
            ))
            addCard(pausedCard)
        }

        val statusCard = glassCard()
        statusCard.addView(actionRow(
            title = context.getString(R.string.carlink_settings_connection_status),
            subtitle = context.getString(R.string.carlink_settings_connection_status_detail),
            value = "›",
            onClick = { callbacks.onOpenDiagnostics() },
        ))
        addCard(statusCard)

        val startCard = glassCard()
        startCard.addView(sectionHeader(context.getString(R.string.carlink_settings_group_start)))
        startCard.addView(toggleRow(
            title = context.getString(R.string.carlink_settings_auto_bluetooth),
            subtitle = context.getString(R.string.carlink_settings_auto_bluetooth_detail),
            checked = LegacySettingsPrefs.autoConnectBluetooth(context),
            onToggle = { LegacySettingsPrefs.setAutoConnectBluetooth(context, it); renderContent() },
        ))
        startCard.addView(hairline())
        startCard.addView(toggleRow(
            title = context.getString(R.string.carlink_settings_auto_usb),
            subtitle = context.getString(R.string.carlink_settings_auto_usb_detail),
            checked = LegacySettingsPrefs.autoConnectUsb(context),
            onToggle = { LegacySettingsPrefs.setAutoConnectUsb(context, it); renderContent() },
        ))
        startCard.addView(hairline())
        startCard.addView(toggleRow(
            title = context.getString(R.string.carlink_settings_start_boot),
            subtitle = context.getString(R.string.carlink_settings_start_boot_detail),
            checked = LegacySettingsPrefs.startOnBoot(context),
            onToggle = { LegacySettingsPrefs.setStartOnBoot(context, it); renderContent() },
        ))
        addCard(startCard)

        val wirelessCard = glassCard()
        wirelessCard.addView(sectionHeader(context.getString(R.string.carlink_settings_group_wireless)))
        val method = LegacySettingsPrefs.connectionMethod(context)
        wirelessCard.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_method),
            subtitle = context.getString(R.string.carlink_settings_method_detail),
            choices = buildList {
                add(choice(LegacySettingsPrefs.METHOD_AUTOMATIC, R.string.carlink_settings_method_auto, R.string.carlink_settings_method_auto_detail))
                add(choice(LegacySettingsPrefs.METHOD_SAME_WIFI, R.string.carlink_settings_method_same_wifi, R.string.carlink_settings_method_same_wifi_detail))
                add(choice(LegacySettingsPrefs.METHOD_CAR_HOTSPOT, R.string.carlink_settings_method_hotspot, R.string.carlink_settings_method_hotspot_detail))
                // As in modern CarLink: Wi-Fi Direct only where the screen has it, or when it is the saved choice.
                if (context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_WIFI_DIRECT) ||
                    method == LegacySettingsPrefs.METHOD_WIFI_DIRECT) {
                    add(choice(LegacySettingsPrefs.METHOD_WIFI_DIRECT, R.string.carlink_settings_method_direct, R.string.carlink_settings_method_direct_detail))
                }
            },
            current = method,
            onPick = { LegacySettingsPrefs.setConnectionMethod(context, it) },
        ))
        // Network details only where the chosen method can use them, as in modern CarLink.
        if (method == LegacySettingsPrefs.METHOD_AUTOMATIC || method == LegacySettingsPrefs.METHOD_CAR_HOTSPOT) {
            wirelessCard.addView(hairline())
            wirelessCard.addView(actionRow(
                title = context.getString(R.string.carlink_settings_hotspot),
                subtitle = context.getString(R.string.carlink_settings_hotspot_detail),
                value = AirPlayPersistence.loadManualHotspotSsid(context).ifEmpty { context.getString(R.string.carlink_settings_not_set) },
                onClick = { callbacks.onEditNetwork(sameWifi = false) },
            ))
            wirelessCard.addView(hairline())
            wirelessCard.addView(actionRow(
                title = context.getString(R.string.carlink_settings_car_hotspot_button),
                subtitle = context.getString(R.string.carlink_settings_hotspot_notice),
                value = "›",
                onClick = { openSystemSettings(listOf("com.android.settings.WIFI_TETHER_SETTINGS", Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS)) },
            ))
        }
        if (method == LegacySettingsPrefs.METHOD_AUTOMATIC || method == LegacySettingsPrefs.METHOD_SAME_WIFI) {
            wirelessCard.addView(hairline())
            wirelessCard.addView(actionRow(
                title = context.getString(R.string.carlink_settings_same_wifi),
                subtitle = context.getString(R.string.carlink_settings_same_wifi_detail),
                value = AirPlayPersistence.loadExistingWifiSsid(context).ifEmpty { context.getString(R.string.carlink_settings_not_set) },
                onClick = { callbacks.onEditNetwork(sameWifi = true) },
            ))
            // As in modern CarLink: only beside the explicit choice.
            if (showAdvanced && method == LegacySettingsPrefs.METHOD_SAME_WIFI) {
                wirelessCard.addView(hairline())
                wirelessCard.addView(toggleRow(
                    title = context.getString(R.string.carlink_settings_same_wifi_wired),
                    subtitle = context.getString(R.string.carlink_settings_same_wifi_wired_detail),
                    checked = LegacySettingsPrefs.sameWifiWired(context),
                    onToggle = { LegacySettingsPrefs.setSameWifiWired(context, it); renderContent() },
                ))
            }
        }
        // Last in Wireless, as in modern CarLink: Advanced, and only where Android Auto itself is installed.
        if (showAdvanced && CarLinkConnector.androidAutoInstalled(context)) {
            val canRun = CarLinkConnector.androidAutoCanRunCar(context)
            wirelessCard.addView(hairline())
            wirelessCard.addView(toggleRow(
                title = context.getString(R.string.carlink_settings_aa_on_screen),
                subtitle = context.getString(if (canRun) R.string.carlink_settings_aa_on_screen_detail
                    else R.string.carlink_settings_aa_on_screen_unsupported),
                checked = canRun && LegacySettingsPrefs.androidAutoOnScreen(context),
                onToggle = { if (canRun) LegacySettingsPrefs.setAndroidAutoOnScreen(context, it); renderContent() },
            ))
        }
        addCard(wirelessCard)

        val phonesCard = glassCard()
        phonesCard.addView(sectionHeader(context.getString(R.string.carlink_settings_group_phones)))
        phonesCard.addView(actionRow(
            title = context.getString(R.string.carlink_home_kind_iphone),
            subtitle = context.getString(R.string.carlink_home_phones_hint),
            value = if (DiPlayPreferences.phoneAddress(context) == null) context.getString(R.string.carlink_home_no_phones)
                else DiPlayPreferences.phoneName(context),
            onClick = { callbacks.onPickIphone() },
        ))
        phonesCard.addView(hairline())
        phonesCard.addView(actionRow(
            title = context.getString(R.string.carlink_settings_bluetooth),
            subtitle = context.getString(R.string.carlink_settings_bluetooth_detail),
            value = "›",
            onClick = { openSystemSettings(listOf(Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_SETTINGS)) },
        ))
        phonesCard.addView(hairline())
        phonesCard.addView(actionRow(
            title = context.getString(R.string.carlink_settings_permissions),
            subtitle = context.getString(R.string.carlink_settings_permissions_detail),
            value = "›",
            onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
        ))
        phonesCard.addView(hairline())
        phonesCard.addView(actionRow(
            title = context.getString(R.string.carlink_repair_action),
            subtitle = context.getString(R.string.carlink_repair_settings_detail),
            value = "›",
            onClick = { showForgetAndRepairSheet() },
        ))
        addCard(phonesCard)
    }

    private fun buildDisplayCards() {
        val card = glassCard()
        card.addView(sectionHeader(context.getString(R.string.carlink_settings_group_projection)))
        card.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_picture),
            subtitle = context.getString(R.string.carlink_settings_picture_detail),
            choices = listOf(
                choice(LegacySettingsPrefs.PICTURE_AUTO, R.string.carlink_settings_picture_auto, R.string.carlink_settings_picture_auto_detail),
                choice(LegacySettingsPrefs.PICTURE_BEST, R.string.carlink_settings_picture_best, R.string.carlink_settings_picture_best_detail),
                choice(LegacySettingsPrefs.PICTURE_BALANCED, R.string.carlink_settings_picture_balanced, R.string.carlink_settings_picture_balanced_detail),
                choice(LegacySettingsPrefs.PICTURE_LIGHT, R.string.carlink_settings_picture_light, R.string.carlink_settings_picture_light_detail),
            ),
            current = LegacySettingsPrefs.picture(context),
            onPick = { LegacySettingsPrefs.setPicture(context, it) },
        ))
        card.addView(hairline())
        card.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_lite_mode),
            subtitle = context.getString(when {
                LegacySettingsPrefs.liteMode(context) != LegacySettingsPrefs.LITE_OFF &&
                    LegacySettingsPrefs.picture(context) != LegacySettingsPrefs.PICTURE_AUTO -> R.string.carlink_settings_lite_mode_needs_automatic
                LegacySettingsPrefs.liteMode(context) == LegacySettingsPrefs.LITE_AUTO && LiteMode.inEffect(context) ->
                    R.string.carlink_settings_lite_mode_engaged
                else -> R.string.carlink_settings_lite_mode_detail
            }),
            choices = listOf(
                choice(LegacySettingsPrefs.LITE_OFF, R.string.carlink_settings_hide_bar_off, R.string.carlink_settings_lite_mode_off_detail),
                choice(LegacySettingsPrefs.LITE_AUTO, R.string.carlink_settings_daynight_auto, R.string.carlink_settings_lite_mode_auto_detail),
                choice(LegacySettingsPrefs.LITE_ON, R.string.carlink_settings_lite_mode_always, R.string.carlink_settings_lite_mode_always_detail),
            ),
            current = LegacySettingsPrefs.liteMode(context),
            onPick = { LegacySettingsPrefs.setLiteMode(context, it) },
        ))
        card.addView(hairline())
        card.addView(projectionSizeRow())
        card.addView(hairline())
        val dayNight = LegacySettingsPrefs.dayNight(context)
        card.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_daynight),
            subtitle = context.getString(R.string.carlink_settings_daynight_detail),
            choices = listOf(
                choice(LegacySettingsPrefs.DAY_NIGHT_AUTO, R.string.carlink_settings_daynight_auto, R.string.carlink_settings_daynight_auto_detail),
                choice(LegacySettingsPrefs.DAY_NIGHT_DAY, R.string.carlink_settings_daynight_day, R.string.carlink_settings_daynight_day_detail),
                choice(LegacySettingsPrefs.DAY_NIGHT_NIGHT, R.string.carlink_settings_daynight_night, R.string.carlink_settings_daynight_night_detail),
                choice(LegacySettingsPrefs.DAY_NIGHT_SCHEDULE, R.string.carlink_settings_daynight_schedule, R.string.carlink_settings_daynight_schedule_detail),
            ),
            current = dayNight,
            onPick = { LegacySettingsPrefs.setDayNight(context, it) },
        ))
        if (dayNight == LegacySettingsPrefs.DAY_NIGHT_SCHEDULE) {
            val start = LegacySettingsPrefs.nightStartMinute(context)
            val end = LegacySettingsPrefs.nightEndMinute(context)
            card.addView(hairline())
            card.addView(timeRow(R.string.carlink_settings_night_start, start) { LegacySettingsPrefs.setNightSchedule(context, it, end) })
            card.addView(hairline())
            card.addView(timeRow(R.string.carlink_settings_night_end, end) { LegacySettingsPrefs.setNightSchedule(context, start, it) })
        }
        addCard(card)
    }

    private fun audioDelayRow(): View = choiceRow(
        title = context.getString(R.string.carlink_settings_audio_delay),
        subtitle = context.getString(R.string.carlink_settings_audio_delay_detail),
        choices = listOf(
            choice(LegacySettingsPrefs.DELAY_LOW, R.string.carlink_settings_audio_delay_low, R.string.carlink_settings_audio_delay_low_detail),
            choice(LegacySettingsPrefs.DELAY_NORMAL, R.string.carlink_settings_audio_delay_normal, R.string.carlink_settings_audio_delay_normal_detail),
            choice(LegacySettingsPrefs.DELAY_HIGH, R.string.carlink_settings_audio_delay_high, R.string.carlink_settings_audio_delay_high_detail),
        ),
        current = LegacySettingsPrefs.audioDelay(context),
        onPick = { LegacySettingsPrefs.setAudioDelay(context, it) },
    )

    private fun buildSoundCards() {
        val soundCard = glassCard()
        soundCard.addView(sectionHeader(context.getString(R.string.carlink_settings_group_sound)))
        soundCard.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_sound),
            subtitle = context.getString(R.string.carlink_settings_sound_detail),
            choices = listOf(
                choice(false, R.string.carlink_settings_sound_carlink, R.string.carlink_settings_sound_carlink_detail),
                choice(true, R.string.carlink_settings_sound_bluetooth, R.string.carlink_settings_sound_bluetooth_detail),
            ),
            current = LegacySettingsPrefs.soundThroughCarBluetooth(context),
            onPick = { LegacySettingsPrefs.setSoundThroughCarBluetooth(context, it) },
        ))
        soundCard.addView(hairline())
        soundCard.addView(audioDelayRow())
        soundCard.addView(hairline())
        soundCard.addView(toggleRow(
            title = context.getString(R.string.carlink_settings_resume_music),
            subtitle = context.getString(R.string.carlink_settings_resume_music_detail),
            checked = LegacySettingsPrefs.resumeMusic(context),
            onToggle = { LegacySettingsPrefs.setResumeMusic(context, it); renderContent() },
        ))
        soundCard.addView(hairline())
        // As in modern CarLink: only while the music plays through CarLink.
        if (!LegacySettingsPrefs.soundThroughCarBluetooth(context)) {
            soundCard.addView(toggleRow(
                title = context.getString(R.string.carlink_settings_resume_assistant),
                subtitle = context.getString(R.string.carlink_settings_resume_assistant_detail),
                checked = LegacySettingsPrefs.resumeAfterAssistant(context),
                onToggle = { LegacySettingsPrefs.setResumeAfterAssistant(context, it); renderContent() },
            ))
            soundCard.addView(hairline())
        }
        soundCard.addView(toggleRow(
            title = context.getString(R.string.carlink_settings_duck_directions),
            subtitle = context.getString(R.string.carlink_settings_duck_directions_detail),
            checked = LegacySettingsPrefs.duckMusicForDirections(context),
            onToggle = { LegacySettingsPrefs.setDuckMusicForDirections(context, it); renderContent() },
        ))
        addCard(soundCard)

        val levelsCard = glassCard()
        levelsCard.addView(sectionHeader(context.getString(R.string.carlink_settings_group_levels)))
        levelsCard.addView(levelRow(R.string.carlink_settings_level_media, R.string.carlink_settings_level_media_detail,
            AudioLevels.PLAYBACK_DB, LegacySettingsPrefs.mediaLevelDb(context)) { LegacySettingsPrefs.setMediaLevelDb(context, it) })
        levelsCard.addView(hairline())
        levelsCard.addView(levelRow(R.string.carlink_settings_level_navigation, R.string.carlink_settings_level_navigation_detail,
            AudioLevels.PLAYBACK_DB, LegacySettingsPrefs.navigationLevelDb(context)) { LegacySettingsPrefs.setNavigationLevelDb(context, it) })
        levelsCard.addView(hairline())
        levelsCard.addView(levelRow(R.string.carlink_settings_level_calls, R.string.carlink_settings_level_calls_detail,
            AudioLevels.PLAYBACK_DB, LegacySettingsPrefs.callLevelDb(context)) { LegacySettingsPrefs.setCallLevelDb(context, it) })
        levelsCard.addView(hairline())
        levelsCard.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_call_stream),
            subtitle = context.getString(R.string.carlink_settings_call_stream_detail),
            choices = listOf(
                choice(false, R.string.carlink_settings_call_stream_phone, R.string.carlink_settings_call_stream_phone_detail),
                choice(true, R.string.carlink_settings_call_stream_media, R.string.carlink_settings_call_stream_media_detail),
            ),
            current = LegacySettingsPrefs.callAudioAsMedia(context),
            onPick = { LegacySettingsPrefs.setCallAudioAsMedia(context, it) },
        ))
        addCard(levelsCard)

        val micCard = glassCard()
        micCard.addView(sectionHeader(context.getString(R.string.carlink_settings_group_microphone)))
        micCard.addView(levelRow(R.string.carlink_settings_mic_gain, R.string.carlink_settings_mic_gain_detail,
            AudioLevels.MIC_DB, LegacySettingsPrefs.micGainDb(context)) {
            LegacySettingsPrefs.setMicGainDb(context, it)
            LegacySessionSettings.applyMicrophone(context)
        })
        addCard(micCard)
    }

    private fun buildNavigationCards() {
        val card = glassCard()
        card.addView(sectionHeader(context.getString(R.string.carlink_settings_group_location)))
        card.addView(toggleRow(
            title = context.getString(R.string.carlink_settings_location),
            subtitle = context.getString(R.string.carlink_settings_location_detail),
            checked = LegacySettingsPrefs.sendCarLocation(context),
            onToggle = {
                LegacySettingsPrefs.setSendCarLocation(context, it)
                if (it) callbacks.onLocationWanted()
                renderContent()
            },
        ))
        addCard(card)
    }

    private fun buildCarCards() {
        val card = glassCard()
        card.addView(sectionHeader(context.getString(R.string.carlink_settings_group_car)))
        val rhd = LegacySettingsPrefs.rightHandDrive(context)
        // A list of Left and Right, as in modern CarLink, instead of flipping on each tap.
        card.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_driving_side),
            subtitle = context.getString(R.string.carlink_settings_driving_side_detail),
            choices = listOf(
                choice(false, R.string.carlink_settings_drive_left, R.string.carlink_settings_drive_left_detail),
                choice(true, R.string.carlink_settings_drive_right, R.string.carlink_settings_drive_right_detail),
            ),
            current = rhd,
            onPick = { LegacySettingsPrefs.setRightHandDrive(context, it) },
        ))
        card.addView(hairline())
        card.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_car_brand),
            subtitle = context.getString(R.string.carlink_settings_car_brand_detail),
            choices = listOf(
                choice(LegacySettingsPrefs.BRAND_CHANGAN, R.string.carlink_settings_car_brand_changan),
                choice(LegacySettingsPrefs.BRAND_OTHER, R.string.carlink_legacy_brand_other),
            ),
            current = LegacySettingsPrefs.carBrand(context),
            onPick = { LegacySettingsPrefs.setCarBrand(context, it); renderContent() },
        ))
        card.addView(hairline())
        addCarPlayImageControls(card)
        addCard(card)

        buildWheelKeyCard()

        val aaCard = glassCard()
        aaCard.addView(toggleRow(
            title = context.getString(R.string.carlink_settings_aa_back),
            subtitle = context.getString(R.string.carlink_settings_aa_back_detail),
            checked = LegacySettingsPrefs.androidAutoBack(context),
            onToggle = { LegacySettingsPrefs.setAndroidAutoBack(context, it); renderContent() },
        ))
        addCard(aaCard)
    }

    private fun addCarPlayImageControls(card: LinearLayout) {
        val images = com.carlink.legacy.car.CarLinkCarPlayIcon
        val selected = images.preview(context) ?: AirPlayPersistence.loadCustomAirPlayIconBitmap(context)
        val bitmap = selected ?: android.graphics.BitmapFactory.decodeResource(context.resources, R.raw.ic_car_home)
        val row = actionRow(
            title = context.getString(R.string.carlink_carplay_image_choose),
            subtitle = context.getString(R.string.carlink_carplay_image_detail),
            value = "›",
            onClick = {
                var c: Context = context
                while (c is android.content.ContextWrapper && c !is CarLinkLegacyActivity) c = c.baseContext
                val result = if (c is CarLinkLegacyActivity) images.launch(c)
                    else Result.failure(IllegalStateException("No settings activity"))
                result.onFailure {
                    android.widget.Toast.makeText(context, R.string.carlink_carplay_image_no_picker, android.widget.Toast.LENGTH_LONG).show()
                }
            },
        )
        if (bitmap != null) row.addView(android.widget.ImageView(context).apply {
            setImageBitmap(bitmap)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, 1, LinearLayout.LayoutParams(context.dpPx(48), context.dpPx(48)))
        card.addView(row)
        if (images.hasSelection(context)) {
            card.addView(hairline())
            card.addView(actionRow(
                title = context.getString(R.string.carlink_carplay_image_reset),
                subtitle = context.getString(R.string.carlink_carplay_image_reset_detail),
                value = "",
                onClick = {
                    val message = if (images.reset(context)) R.string.carlink_carplay_image_reset_done
                        else R.string.carlink_carplay_image_error
                    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                    renderContent()
                },
            ))
        }
    }

    private fun buildWheelKeyCard() {
        val card = glassCard()
        card.addView(sectionHeader(context.getString(R.string.carlink_wheel_keys)))
        val siri = WheelZoomSettings.siriKey(context)
        if (siri && !WheelKeyService.connected()) {
            card.addView(actionRow(
                title = context.getString(R.string.wheel_keys_enable_adb),
                subtitle = context.getString(if (WheelKeyService.enabledInSettings(context)) R.string.wheel_keys_service_starting
                    else R.string.wheel_keys_service_off),
                value = "›",
                onClick = { callbacks.onEnableWheelKeys() },
            ))
            card.addView(hairline())
        }
        fun assignRow(role: WheelZoomSettings.Role, name: String) {
            card.addView(hairline())
            card.addView(actionRow(
                title = name,
                subtitle = if (callbacks.wheelKeyBeingLearnt() == role) context.getString(R.string.wheel_key_press, name) else "",
                value = WheelZoomSettings.key(context, role)?.toString() ?: context.getString(R.string.wheel_key_none),
                onClick = { callbacks.onLearnWheelKey(role) },
            ))
        }
        card.addView(settingToggle(R.string.wheel_siri_key, R.string.wheel_siri_key_description, siri) {
            WheelZoomSettings.setSiriKey(context, it)
        })
        if (siri) assignRow(WheelZoomSettings.Role.SIRI, context.getString(R.string.wheel_key_role_siri))
        card.addView(hairline())
        card.addView(settingToggle(R.string.carlink_wheel_keep_play_pause, R.string.carlink_wheel_keep_play_pause_detail,
            LegacySettingsPrefs.wheelCarKeepsPlayPause(context)) { LegacySettingsPrefs.setWheelCarKeepsPlayPause(context, it) })
        addCard(card)
    }

    private fun settingToggle(title: Int, subtitle: Int, checked: Boolean, save: (Boolean) -> Unit) = toggleRow(
        title = context.getString(title), subtitle = context.getString(subtitle), checked = checked,
        onToggle = { save(it); renderContent() })

    /** What a driver rarely needs, for CarPlay: the settings that were only on the engine's own page. */
    private fun buildAdvancedCard(tab: Tab) {
        val rows = ArrayList<View>()
        when (tab) {
            Tab.DISPLAY -> {
                rows += choiceRow(
                    title = context.getString(R.string.carlink_advanced_cp_fps_title),
                    subtitle = context.getString(R.string.carlink_advanced_cp_fps_description),
                    choices = listOf(
                        choice(15, R.string.s_15_fps_lightest_load),
                        choice(30, R.string.s_30_fps_lighter_load),
                        choice(45, R.string.s_45_fps_balanced),
                        choice(60, R.string.s_60_fps_smoother_motion),
                    ),
                    current = AirPlayPersistence.loadFps(context),
                    onPick = { AirPlayPersistence.saveFps(context, it) },
                )
                rows += settingToggle(R.string.settings_dock_auto_hide, R.string.settings_dock_auto_hide_description,
                    AirPlayPersistence.loadDockAutoHide(context)) { AirPlayPersistence.saveDockAutoHide(context, it) }
                rows += settingToggle(R.string.settings_force_square_corners, R.string.settings_force_square_corners_description,
                    AirPlayPersistence.loadForceSquareCorners(context)) { AirPlayPersistence.saveForceSquareCorners(context, it) }
                rows += settingToggle(R.string.carlink_advanced_cp_adapt_pip_title, R.string.carlink_advanced_cp_adapt_pip_description,
                    AirPlayPersistence.loadAdaptPipResolution(context)) { AirPlayPersistence.saveAdaptPipResolution(context, it) }
                // Android 4.4 has no HEVC decoder.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) rows += settingToggle(R.string.carlink_advanced_cp_hevc_title,
                    R.string.carlink_advanced_cp_hevc_description,
                    AirPlayPersistence.loadHevcEnabled(context)) { AirPlayPersistence.saveHevcEnabled(context, it) }
                rows += settingToggle(R.string.carlink_advanced_cp_smooth_title, R.string.carlink_advanced_cp_smooth_description,
                    AirPlayPersistence.loadSmoothVideo(context)) { AirPlayPersistence.saveSmoothVideo(context, it) }
            }
            Tab.SOUND -> {
                rows += settingToggle(R.string.carlink_advanced_cp_buffered_music_title, R.string.carlink_advanced_cp_buffered_music_description,
                    AirPlayPersistence.loadMainBufferedAudio(context)) { AirPlayPersistence.saveMainBufferedAudio(context, it) }
                rows += settingToggle(R.string.settings_announcement_duck_media, R.string.settings_announcement_duck_media_description,
                    AirPlayPersistence.loadAnnouncementDuckMedia(context)) { AirPlayPersistence.saveAnnouncementDuckMedia(context, it) }
                rows += settingToggle(R.string.carlink_advanced_cp_echo_title, R.string.carlink_advanced_cp_echo_description,
                    AirPlayPersistence.loadCallEchoCancellation(context)) { AirPlayPersistence.saveCallEchoCancellation(context, it) }
                rows += settingToggle(R.string.carlink_advanced_cp_voice_title, R.string.carlink_advanced_cp_voice_description,
                    AirPlayPersistence.loadCallVoiceFilter(context)) { AirPlayPersistence.saveCallVoiceFilter(context, it) }
                rows += settingToggle(R.string.settings_call_mic_compatibility, R.string.settings_call_mic_compatibility_description,
                    AirPlayPersistence.loadCallMicCompatibility(context)) { AirPlayPersistence.saveCallMicCompatibility(context, it) }
            }
            else -> Unit
        }
        val engineTab = LegacyEngineSettings.Tab.valueOf(tab.name)
        val lab = LegacySettingsPrefs.labUnlocked(context)
        // The main edition's order: CarPlay, then Android Auto; Lab rows once Lab is unlocked.
        addEngineCard("CarPlay", carPlayRows(engineTab, rows, lab),
            R.string.carlink_settings_advanced)
        addEngineCard("Android Auto", engineRows(LegacyEngineSettings.rows(engineTab, carPlay = false, lab = lab)),
            R.string.carlink_settings_advanced)
    }

    /** Existing Lite rows kept, with the main edition's rows placed where the main edition has them. */
    private fun carPlayRows(tab: LegacyEngineSettings.Tab, existing: List<View>, lab: Boolean): List<View> {
        val added = engineRows(LegacyEngineSettings.rows(tab, carPlay = true, lab = lab))
        val e = LegacyEngineSettings
        return when (tab) {
            // Scale, frame rate, dock position, hide bars, HEVC, split screen, direct output, then Lite's own, smooth video last.
            LegacyEngineSettings.Tab.DISPLAY -> {
                // Existing order: frame rate, dock auto-hide, square corners, split screen, HEVC, smooth video.
                val frameRate = existing.take(1)
                val smooth = existing.takeLast(1)
                val middle = existing.drop(1).dropLast(1)
                engineRows(listOf(e.cpScale)) + frameRate + engineRows(listOf(e.cpDock, e.cpHideTop, e.cpHideBottom)) +
                    middle + engineRows(listOf(e.cpDirectOutput)) + smooth
            }
            // Media stream, navigation stream, focus, yield, then Lite's own.
            LegacyEngineSettings.Tab.SOUND -> added + existing
            else -> existing + added
        }
    }

    private fun addEngineCard(engine: String, rows: List<View>, header: Int) {
        if (rows.isEmpty()) return
        val card = glassCard()
        card.addView(sectionHeader(engine + " · " + context.getString(header)))
        rows.forEachIndexed { i, row ->
            if (i > 0) card.addView(hairline())
            card.addView(row)
        }
        addCard(card)
    }

    private fun engineRows(list: List<LegacyEngineSettings.Row>): List<View> = list.map { r ->
        val title = context.getString(r.title)
        val detail = context.getString(r.detail)
        val options = r.options
        if (options == null) {
            toggleRow(title, detail, r.read(context) == 1) { r.write(context, if (it) 1 else 0); renderContent() }
        } else {
            val current = r.read(context)
            actionRow(title, detail, options.firstOrNull { it.value == current }?.let { context.getString(it.label) } ?: current.toString()) {
                val sheet = CarLinkSheet(context, title, detail)
                for (o in options) sheet.choice(context.getString(o.label), null, selected = o.value == current) {
                    r.write(context, o.value)
                    renderContent()
                }
                sheet.show()
            }
        }
    }

    private fun buildGeneralCards() {
        val appCard = glassCard()
        appCard.addView(sectionHeader(context.getString(R.string.carlink_settings_group_carlink)))
        appCard.addView(actionRow(
            title = context.getString(R.string.carlink_settings_language),
            subtitle = context.getString(R.string.carlink_settings_language_detail),
            value = AppLocale.displayName(context, AppLocale.preference(context)),
            onClick = { callbacks.onChooseLanguage() },
        ))
        appCard.addView(hairline())
        appCard.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_appearance),
            subtitle = context.getString(R.string.carlink_settings_appearance_detail),
            choices = listOf(
                // The main edition's order: follow the system, dark, light.
                choice(AppThemeMode.SYSTEM, R.string.carlink_settings_appearance_follow, R.string.carlink_settings_appearance_follow_detail),
                choice(AppThemeMode.DARK, R.string.carlink_settings_appearance_dark, R.string.carlink_settings_appearance_dark_detail),
                choice(AppThemeMode.LIGHT, R.string.carlink_settings_appearance_light, R.string.carlink_settings_appearance_light_detail),
            ),
            current = AirPlayPersistence.loadAppThemeMode(context).takeIf { it == AppThemeMode.DARK || it == AppThemeMode.LIGHT } ?: AppThemeMode.SYSTEM,
            onPick = { AirPlayPersistence.saveAppThemeMode(context, it); post { callbacks.onAppearanceChanged() } },
        ))
        appCard.addView(hairline())
        appCard.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_carlink_size),
            subtitle = context.getString(R.string.carlink_settings_carlink_size_detail),
            choices = listOf(
                // The main edition's sizes and names; the percent is each choice's detail.
                Choice(90, context.getString(R.string.carlink_settings_size_small), "90%"),
                Choice(100, context.getString(R.string.carlink_settings_size_default), "100%"),
                Choice(115, context.getString(R.string.carlink_settings_size_large), "115%"),
                Choice(130, context.getString(R.string.carlink_settings_size_extra_large), "130%"),
            ),
            current = LegacySettingsPrefs.interfaceScale(context),
            onPick = { LegacySettingsPrefs.setInterfaceScale(context, it); callbacks.onScaleChanged() },
        ))
        appCard.addView(hairline())
        // Modern order: Visual effects goes before Floating switcher.
        appCard.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_rendering),
            subtitle = context.getString(R.string.carlink_settings_rendering_detail),
            // The main edition's choices and order: Automatic, Full, Lite.
            choices = listOf(
                choice(LegacySettingsPrefs.RENDERING_AUTO, R.string.carlink_settings_rendering_auto,
                    if (android.os.Build.VERSION.SDK_INT < 21 || LiteMode.inEffect(context)) R.string.carlink_settings_rendering_auto_detail_lite
                    else R.string.carlink_settings_rendering_auto_detail_full),
                choice(LegacySettingsPrefs.RENDERING_FULL, R.string.carlink_settings_rendering_full, R.string.carlink_settings_rendering_full_detail),
                choice(LegacySettingsPrefs.RENDERING_LITE, R.string.carlink_settings_rendering_lite, R.string.carlink_settings_rendering_lite_detail),
            ),
            current = LegacySettingsPrefs.renderingChoice(context),
            onPick = { LegacySettingsPrefs.setRenderingChoice(context, it); callbacks.onAppearanceChanged() },
        ))
        appCard.addView(hairline())
        appCard.addView(toggleRow(
            title = context.getString(R.string.carlink_settings_floating_switcher),
            subtitle = context.getString(R.string.carlink_settings_floating_switcher_detail),
            checked = LegacySettingsPrefs.floatingButton(context),
            onToggle = { LegacySettingsPrefs.setFloatingButton(context, it); renderContent() },
        ))
        addCard(appCard)

        val helpCard = glassCard()
        helpCard.addView(sectionHeader(context.getString(R.string.carlink_settings_group_help)))
        helpCard.addView(actionRow(
            title = context.getString(R.string.carlink_settings_diagnostics),
            subtitle = context.getString(R.string.carlink_settings_diagnostics_detail),
            value = "›",
            onClick = { callbacks.onOpenDiagnostics() },
        ))
        helpCard.addView(hairline())
        helpCard.addView(actionRow(
            title = context.getString(R.string.carlink_settings_setup_again),
            subtitle = context.getString(R.string.carlink_settings_setup_again_detail),
            value = "›",
            onClick = { callbacks.onSetupAgain() },
        ))
        helpCard.addView(hairline())
        helpCard.addView(actionRow(
            title = context.getString(R.string.carlink_backup_action),
            subtitle = context.getString(R.string.carlink_backup_detail),
            value = "›",
            onClick = { callbacks.onBackup() },
        ))
        helpCard.addView(hairline())
        helpCard.addView(actionRow(
            title = context.getString(R.string.carlink_restore_action),
            subtitle = context.getString(R.string.carlink_restore_detail),
            value = "›",
            onClick = { callbacks.onRestore() },
        ))
        addCard(helpCard)

        val aboutCard = glassCard()
        aboutCard.addView(sectionHeader(context.getString(R.string.carlink_settings_group_about)))
        aboutCard.addView(actionRow(
            title = context.getString(R.string.carlink_settings_version),
            subtitle = context.packageName,
            value = "${BuildConfig.CARLINK_LEGACY_VERSION_NAME} (${BuildConfig.CARLINK_LEGACY_VERSION_CODE})",
            onClick = {
                versionTaps++
                if (versionTaps >= 7 && !LegacySettingsPrefs.labUnlocked(context)) {
                    LegacySettingsPrefs.setLabUnlocked(context, true)
                    versionTaps = 0
                    renderContent()
                }
            },
        ))
        if (LegacySettingsPrefs.labUnlocked(context)) {
            aboutCard.addView(hairline())
            aboutCard.addView(toggleRow(
                title = context.getString(R.string.carlink_settings_lab_toggle),
                subtitle = context.getString(R.string.carlink_settings_lab_toggle_detail),
                checked = true,
                onToggle = { on -> LegacySettingsPrefs.setLabUnlocked(context, on); renderContent() },
            ))
        }
        aboutCard.addView(hairline())
        aboutCard.addView(actionRow(
            title = context.getString(R.string.carlink_settings_about_open),
            subtitle = context.getString(R.string.carlink_settings_about_summary),
            value = "›",
            onClick = { callbacks.onOpenAbout() },
        ))
        addCard(aboutCard)
    }

    private fun buildExtraFeaturesCards() {
        val access = CarBarService.isEnabled(context)
        val carCard = glassCard()
        carCard.addView(sectionHeader(context.getString(R.string.carlink_settings_cat_added_features)))
        carCard.addView(actionRow(
            title = context.getString(if (access) R.string.carlink_settings_hide_bar_accessibility_on else R.string.carlink_settings_hide_bar_accessibility_off),
            subtitle = context.getString(R.string.carlink_settings_hide_bar_accessibility_notice),
            value = "›",
            onClick = { CarBarService.openSettings(context) },
        ))
        fun hideRow(mode: String, title: Int, subtitle: Int) {
            carCard.addView(hairline())
            carCard.addView(settingToggle(title, subtitle, LegacySettingsPrefs.hideBarMode(context) == mode) { on ->
                LegacySettingsPrefs.setHideBarMode(context, if (on) mode else LegacySettingsPrefs.HIDE_BAR_OFF)
                CarBarService.refresh(context)
            })
        }
        hideRow(LegacySettingsPrefs.HIDE_BAR_ALL, R.string.carlink_settings_hide_bar_all, R.string.carlink_settings_hide_bar_all_detail)
        hideRow(LegacySettingsPrefs.HIDE_BAR_SELECTED, R.string.carlink_settings_hide_bar_selected, R.string.carlink_settings_hide_bar_selected_detail)
        if (LegacySettingsPrefs.hideBarMode(context) == LegacySettingsPrefs.HIDE_BAR_SELECTED) {
            carCard.addView(hairline())
            carCard.addView(actionRow(
                title = context.getString(R.string.carlink_settings_hide_bar_apps_heading),
                subtitle = context.getString(R.string.carlink_settings_hide_bar_apps_carlink),
                value = "›",
                onClick = { context.startActivity(Intent(context, InstalledAppsActivity::class.java).putExtra(InstalledAppsActivity.EXTRA_PICK, true)) },
            ))
        }
        addCard(carCard)

        val barCard = glassCard()
        barCard.addView(settingToggle(R.string.carlink_cs75_nav_title, R.string.carlink_cs75_nav_description,
            LegacySettingsPrefs.navigationBar(context)) { on ->
            LegacySettingsPrefs.setNavigationBar(context, on)
            if (on && !access) CarBarService.openSettings(context)
        })
        if (LegacySettingsPrefs.navigationBar(context)) {
            barCard.addView(hairline())
            barCard.addView(settingToggle(R.string.carlink_cs75_nav_hide_projection_title, R.string.carlink_cs75_nav_hide_projection_detail,
                LegacySettingsPrefs.navigationBarHiddenInProjection(context)) { LegacySettingsPrefs.setNavigationBarHiddenInProjection(context, it) })
            barCard.addView(hairline())
            barCard.addView(choiceRow(
                title = context.getString(R.string.carlink_cs75_nav_side_title),
                subtitle = context.getString(R.string.carlink_cs75_nav_side_detail),
                choices = listOf(choice(LegacySettingsPrefs.SIDE_RIGHT, R.string.carlink_cs75_nav_side_right),
                    choice(LegacySettingsPrefs.SIDE_BOTH, R.string.carlink_cs75_nav_side_both),
                    choice(LegacySettingsPrefs.SIDE_LEFT, R.string.carlink_cs75_nav_side_left)),
                current = LegacySettingsPrefs.navigationBarSide(context),
                onPick = { LegacySettingsPrefs.setNavigationBarSide(context, it) },
            ))
        }
        barCard.addView(hairline())
        barCard.addView(toggleRow(
            title = context.getString(R.string.carlink_settings_hide_app_status_bar),
            subtitle = context.getString(R.string.carlink_settings_hide_app_status_bar_detail),
            checked = LegacySettingsPrefs.hideAppStatusBar(context),
            onToggle = { on ->
                LegacySettingsPrefs.setHideAppStatusBar(context, on)
                callbacks.onAppearanceChanged()
                renderContent()
            },
        ))
        addCard(barCard)
    }

    private var boxAccess: AiBoxUsbGrant.Access? = null
    private var checkingBoxAccess = false

    /** Off the main thread: with [ask] it waits for the driver's answer. */
    private fun checkBoxAccess(ask: Boolean) {
        if (checkingBoxAccess) return
        checkingBoxAccess = true
        Thread({
            val access = AiBoxUsbGrant.access(context, ask)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                checkingBoxAccess = false
                boxAccess = access
                if (selectedTab == Tab.AI_BOX) renderContent()
            }
        }, "carlink-aibox-adb").start()
    }

    private fun buildAiBoxCards() {
        val sameAsDirect = context.getString(R.string.carlink_box_aibox_same_as_direct)
        val ownDetail = context.getString(R.string.carlink_box_aibox_own_detail)
        val aiCard = glassCard()
        aiCard.addView(sectionHeader("AI BOX"))
        aiCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_aibox_enable),
            subtitle = context.getString(R.string.carlink_box_aibox_enable_detail),
            checked = LegacyAiBoxMode.isEnabled(context),
            onToggle = { next -> LegacyAiBoxMode.setEnabled(context, next); renderContent() },
        ))
        aiCard.addView(hairline())
        aiCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_fps),
            subtitle = context.getString(R.string.carlink_box_next_connection),
            choices = LegacyAiBoxSettings.FPS_CHOICES.map { Choice(it, "$it FPS") },
            current = LegacyAiBoxSettings.fps(context),
            onPick = { LegacyAiBoxSettings.setFps(context, it) },
        ))
        aiCard.addView(hairline())
        aiCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_codec),
            subtitle = context.getString(R.string.carlink_box_codec_detail),
            choices = if (Build.VERSION.SDK_INT < 21) listOf(Choice(LegacyAiBoxSettings.CODEC_H264, "H.264")) else listOf(
                choice(LegacyAiBoxSettings.CODEC_AUTO, R.string.carlink_box_codec_auto),
                Choice(LegacyAiBoxSettings.CODEC_H264, "H.264"),
                Choice(LegacyAiBoxSettings.CODEC_HEVC, "H.265 / HEVC"),
            ),
            current = LegacyAiBoxSettings.codec(context),
            onPick = { LegacyAiBoxSettings.setCodec(context, it) },
        ))
        aiCard.addView(hairline())
        // After frame rate and codec, as in modern CarLink's AI Box tab.
        if (boxAccess == null) checkBoxAccess(ask = false)
        aiCard.addView(actionRow(
            title = context.getString(R.string.carlink_box_adb),
            subtitle = context.getString(R.string.carlink_box_adb_detail),
            value = context.getString(when (boxAccess) {
                AiBoxUsbGrant.Access.READY -> R.string.carlink_box_adb_ready
                AiBoxUsbGrant.Access.NOT_APPROVED -> R.string.carlink_box_adb_not_approved
                AiBoxUsbGrant.Access.UNAVAILABLE -> R.string.carlink_box_adb_unavailable
                null -> R.string.carlink_box_adb_checking
            }),
            onClick = { if (!checkingBoxAccess) { boxAccess = null; checkBoxAccess(ask = true); renderContent() } },
        ))
        aiCard.addView(hairline())
        aiCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_aibox_aa_size),
            subtitle = ownDetail,
            choices = AutoKitAndroidAutoDpi.CHOICES.map {
                Choice(it, when (it) {
                    AutoKitAndroidAutoDpi.AUTO -> sameAsDirect
                    AutoKitAndroidAutoDpi.WIDE -> context.getString(R.string.carlink_box_aa_dpi_wide)
                    else -> "$it dpi"
                })
            } + Choice(LegacySettingsPrefs.AI_BOX_SIZE_CUSTOM, context.getString(R.string.carlink_box_aibox_aa_custom)),
            current = LegacySettingsPrefs.aiBoxAaSize(context),
            onPick = { LegacySettingsPrefs.setAiBoxAaSize(context, it); renderContent() },
        ))
        if (LegacySettingsPrefs.aiBoxAaSize(context) == LegacySettingsPrefs.AI_BOX_SIZE_CUSTOM) {
            aiCard.addView(hairline())
            val pct = LegacySettingsPrefs.aiBoxAaCustomPercent(context)
            aiCard.addView(actionRow(
                title = context.getString(R.string.carlink_box_aibox_aa_custom_percent),
                subtitle = ownDetail,
                value = "$pct%",
                onClick = {
                    val input = android.widget.EditText(context).apply {
                        inputType = android.text.InputType.TYPE_CLASS_NUMBER
                        setText(pct.toString())
                        setSelection(text.length)
                    }
                    android.app.AlertDialog.Builder(context)
                        .setTitle(R.string.carlink_box_aibox_aa_custom_percent)
                        .setView(input)
                        .setPositiveButton(android.R.string.ok) { _, _ ->
                            input.text.toString().trim().toIntOrNull()?.let {
                                LegacySettingsPrefs.setAiBoxAaCustomPercent(context, it)
                                renderContent()
                            }
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                },
            ))
        }
        aiCard.addView(hairline())
        aiCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_aibox_aa_resolution),
            subtitle = ownDetail,
            choices = listOf(
                Choice(0, sameAsDirect),
                Choice(1, "480p"),
                Choice(2, "720p"),
                Choice(3, "1080p"),
            ),
            current = LegacySettingsPrefs.aiBoxAaResolution(context),
            onPick = { LegacySettingsPrefs.setAiBoxAaResolution(context, it) },
        ))
        aiCard.addView(hairline())
        aiCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_aibox_media_level),
            subtitle = ownDetail,
            choices = listOf(Choice(LegacySettingsPrefs.AI_BOX_AS_DIRECT, sameAsDirect)) + AudioLevels.PLAYBACK_DB.map { Choice(it, dbLabel(it)) },
            current = LegacySettingsPrefs.aiBoxAaMediaDb(context),
            onPick = { LegacySettingsPrefs.setAiBoxAaMediaDb(context, it) },
        ))
        aiCard.addView(hairline())
        aiCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_aibox_navigation_level),
            subtitle = ownDetail,
            choices = listOf(Choice(LegacySettingsPrefs.AI_BOX_AS_DIRECT, sameAsDirect)) + AudioLevels.PLAYBACK_DB.map { Choice(it, dbLabel(it)) },
            current = LegacySettingsPrefs.aiBoxAaNavDb(context),
            onPick = { LegacySettingsPrefs.setAiBoxAaNavDb(context, it) },
        ))
        aiCard.addView(hairline())
        aiCard.addView(audioDelayRow())
        aiCard.addView(hairline())
        aiCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_aibox_mic_gain),
            subtitle = ownDetail,
            choices = listOf(Choice(LegacySettingsPrefs.AI_BOX_AS_DIRECT, sameAsDirect)) + AudioLevels.MIC_DB.map { Choice(it, dbLabel(it)) },
            current = LegacySettingsPrefs.aiBoxAaMicDb(context),
            onPick = { LegacySettingsPrefs.setAiBoxAaMicDb(context, it); LegacySessionSettings.applyMicrophone(context) },
        ))
        aiCard.addView(hairline())
        aiCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_aibox_mic_source),
            subtitle = ownDetail,
            choices = listOf(
                Choice(LegacySettingsPrefs.AI_BOX_AS_DIRECT, sameAsDirect),
                choice(1, R.string.carlink_box_aibox_mic_raw),
                choice(2, R.string.carlink_box_aibox_mic_recognition),
                choice(3, R.string.carlink_box_aibox_mic_communication),
                choice(4, R.string.carlink_box_aibox_mic_bluetooth),
            ),
            current = LegacySettingsPrefs.aiBoxAaMicSource(context),
            onPick = { LegacySettingsPrefs.setAiBoxAaMicSource(context, it) },
        ))
        aiCard.addView(hairline())
        aiCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_aibox_mic_aec),
            subtitle = ownDetail,
            checked = LegacySettingsPrefs.aiBoxAaMicAec(context),
            onToggle = { LegacySettingsPrefs.setAiBoxAaMicAec(context, it) },
        ))
        aiCard.addView(hairline())
        aiCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_aibox_mic_ns),
            subtitle = ownDetail,
            checked = LegacySettingsPrefs.aiBoxAaMicNs(context),
            onToggle = { LegacySettingsPrefs.setAiBoxAaMicNs(context, it) },
        ))
        aiCard.addView(hairline())
        aiCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_aibox_mic_agc),
            subtitle = ownDetail,
            checked = LegacySettingsPrefs.aiBoxAaMicAgc(context),
            onToggle = { LegacySettingsPrefs.setAiBoxAaMicAgc(context, it) },
        ))
        aiCard.addView(hairline())
        val remembered = LegacyAiBoxMode.rememberedCount(context)
        aiCard.addView(actionRow(
            title = context.getString(R.string.carlink_box_aibox_forget_devices),
            subtitle = context.getString(R.string.carlink_box_aibox_forget_devices_detail),
            value = if (remembered > 0) remembered.toString() else context.getString(R.string.carlink_box_aibox_forget_none),
            onClick = { if (remembered > 0) { LegacyAiBoxMode.forgetAll(context); renderContent() } },
        ))
        aiCard.addView(hairline())
        aiCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_floating),
            subtitle = context.getString(R.string.carlink_box_floating_detail),
            checked = LegacySettingsPrefs.aiBoxFloating(context),
            onToggle = { LegacySettingsPrefs.setAiBoxFloating(context, it); renderContent() },
        ))
        aiCard.addView(hairline())
        aiCard.addView(actionRow(
            title = context.getString(R.string.carlink_aibox_button),
            subtitle = context.getString(R.string.carlink_aibox_hint),
            value = "›",
            onClick = { callbacks.onLaunchAiBox() },
        ))
        addCard(aiCard)
    }

    private fun buildAutoKitCards() {
        val akCard = glassCard()
        akCard.addView(sectionHeader("AUTOKIT"))
        akCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_autokit_enable),
            subtitle = context.getString(R.string.carlink_box_autokit_enable_detail),
            checked = LegacyAutoKitActivity.isEnabled(context),
            onToggle = { next -> LegacyAutoKitActivity.setEnabled(context, next); renderContent() },
        ))
        akCard.addView(hairline())
        akCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_floating),
            subtitle = context.getString(R.string.carlink_box_floating_detail),
            checked = LegacySettingsPrefs.autoKitFloating(context),
            onToggle = { LegacySettingsPrefs.setAutoKitFloating(context, it); renderContent() },
        ))
        akCard.addView(hairline())
        akCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_fps),
            subtitle = context.getString(R.string.carlink_box_next_connection),
            choices = LegacyAutoKitActivity.FPS_CHOICES.map { Choice(it, "$it FPS") },
            current = LegacyAutoKitActivity.savedFps(context),
            onPick = { LegacyAutoKitActivity.setSavedFps(context, it) },
        ))
        akCard.addView(hairline())
        akCard.addView(actionRow(
            title = context.getString(R.string.carlink_box_autokit_open),
            subtitle = context.getString(R.string.carlink_box_autokit_open_detail),
            value = "›",
            onClick = { callbacks.onOpenAutoKit() },
        ))
        akCard.addView(hairline())
        akCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_carplay_size),
            subtitle = context.getString(R.string.carlink_box_next_connection),
            choices = listOf(
                choice(AutoKitCarPlaySize.AUTO, R.string.carlink_box_size_auto_direct),
                choice(AutoKitCarPlaySize.LARGE, R.string.carlink_box_size_large),
                choice(AutoKitCarPlaySize.MEDIUM, R.string.carlink_box_size_medium),
                choice(AutoKitCarPlaySize.SMALL, R.string.carlink_box_size_small),
            ),
            current = AutoKitCarPlaySize.widthMm(context),
            onPick = { AutoKitCarPlaySize.setWidthMm(context, it) },
        ))
        akCard.addView(hairline())
        akCard.addView(choiceRow(
            title = context.getString(R.string.carlink_box_aa_dpi),
            subtitle = context.getString(R.string.carlink_box_aa_dpi_detail),
            choices = AutoKitAndroidAutoDpi.CHOICES.map {
                Choice(it, when (it) {
                    AutoKitAndroidAutoDpi.AUTO -> context.getString(R.string.carlink_box_size_auto_direct)
                    AutoKitAndroidAutoDpi.WIDE -> context.getString(R.string.carlink_box_aa_dpi_wide)
                    else -> "$it dpi"
                })
            },
            current = AutoKitAndroidAutoDpi.savedDpi(context),
            onPick = { AutoKitAndroidAutoDpi.setSavedDpi(context, it) },
        ))
        akCard.addView(hairline())
        akCard.addView(levelRow(R.string.carlink_settings_level_calls, R.string.carlink_box_call_level_detail,
            AutoKitBoxAudio.CALL_CHOICES, AutoKitBoxAudio.callLevelDb(context)) { AutoKitBoxAudio.setCallLevelDb(context, it) })
        akCard.addView(hairline())
        akCard.addView(levelRow(R.string.carlink_settings_mic_gain, R.string.carlink_box_mic_level_detail,
            AutoKitBoxAudio.MIC_CHOICES, AutoKitBoxAudio.micGainDb(context)) { AutoKitBoxAudio.setMicGainDb(context, it) })
        akCard.addView(hairline())
        akCard.addView(choiceRow(
            title = context.getString(R.string.carlink_settings_daynight),
            subtitle = context.getString(R.string.carlink_box_next_connection),
            choices = listOf(
                choice(AutoKitNightMode.AUTO, R.string.carlink_settings_daynight_auto),
                choice(AutoKitNightMode.DAY, R.string.carlink_settings_daynight_day),
                choice(AutoKitNightMode.NIGHT, R.string.carlink_settings_daynight_night),
            ),
            current = LegacyAutoKitActivity.savedNightMode(context),
            onPick = { LegacyAutoKitActivity.setSavedNightMode(context, it) },
        ))
        akCard.addView(hairline())
        akCard.addView(actionRow(
            title = context.getString(R.string.carlink_box_codec),
            subtitle = context.getString(R.string.carlink_box_autokit_codec_detail),
            value = context.getString(R.string.carlink_box_codec_auto),
            onClick = { CarLinkSheet.message(context, R.string.carlink_box_codec, R.string.carlink_box_autokit_codec_detail) },
        ))
        akCard.addView(hairline())
        // As in the main edition: the box's version, model, hardware version and type, as it sent them.
        val unknown = context.getString(R.string.carlink_box_version_unknown)
        val boxVersion = AutoKitBoxInfo.version(context)
        fun detail(key: String) = AutoKitBoxInfo.detail(context, key) ?: unknown
        akCard.addView(actionRow(
            title = context.getString(R.string.carlink_box_info_title),
            subtitle = context.getString(R.string.carlink_box_info_detail),
            value = boxVersion ?: unknown,
            onClick = {
                val body = listOf(
                    context.getString(R.string.carlink_box_info_version, boxVersion ?: unknown),
                    context.getString(R.string.carlink_box_info_model, detail("productType")),
                    context.getString(R.string.carlink_box_info_hardware, detail("hwVersion")),
                    context.getString(R.string.carlink_box_info_type, detail("boxType")),
                ).joinToString("\n")
                CarLinkSheet(context, context.getString(R.string.carlink_box_info_title), body)
                    .button(context.getString(R.string.carlink_home_cable_ok)).show()
            },
        ))
        addCard(akCard)
    }

    private fun showForgetAndRepairSheet() {
        val phones = DiPlayPreferences.knownPhones(context)
        val aaName = LegacySettingsPrefs.androidPhoneName(context)
        val sheet = CarLinkSheet(context, context.getString(R.string.carlink_repair_title), context.getString(R.string.carlink_repair_body))
        for (p in phones) {
            sheet.choice(p.displayName(), icon = R.drawable.carlink_ic_phone_iphone) {
                DiPlayPreferences.removeKnownPhone(context, p.address)
                renderContent()
                openSystemSettings(listOf(Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_SETTINGS))
            }
        }
        if (aaName != null) {
            sheet.choice(aaName, icon = R.drawable.carlink_ic_android) {
                LegacySettingsPrefs.setAndroidPhone(context, null, null)
                renderContent()
                openSystemSettings(listOf(Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_SETTINGS))
            }
        }
        sheet.button(context.getString(R.string.carlink_settings_bluetooth)) {
            openSystemSettings(listOf(Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_SETTINGS))
            true
        }.button(context.getString(R.string.carlink_home_cancel)).show()
    }

    private fun dbLabel(db: Int): String =
        if (db == 0) context.getString(R.string.carlink_settings_level_normal)
        else context.getString(R.string.carlink_settings_level_db, if (db > 0) "+$db" else "−${-db}")

    private fun openSystemSettings(actions: List<String>) {
        for (a in actions) {
            try {
                context.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
    }

    private fun glassCard(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = glassCardDrawable(context, palette, radiusDp = 18f)
        // The main edition's card padding, 40 of its 810 dp canvas.
        val p = context.dpPx(21)
        setPadding(p, p, p, p)
    }

    private fun addCard(card: LinearLayout) {
        contentContainer.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = context.dpPx(14)
        })
    }

    private fun sectionHeader(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(palette.textTertiary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        setPadding(0, 0, 0, context.dpPx(8))
    }

    private fun hairline(): View = View(context).apply {
        setBackgroundColor(palette.hairline)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxOf(1, context.dpPx(1))).apply {
            topMargin = context.dpPx(10)
            bottomMargin = context.dpPx(10)
        }
    }

    private fun actionRow(title: String, subtitle: String, value: String, onClick: () -> Unit): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dpPx(if (subtitle.isNotEmpty()) 61 else 48)
            setPadding(0, context.dpPx(4), 0, context.dpPx(4))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = title
                    setTextColor(palette.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                })
                if (subtitle.isNotEmpty()) addView(TextView(context).apply {
                    text = subtitle
                    setTextColor(palette.textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding(0, context.dpPx(2), 0, 0)
                })
            }
            addRowIcon(title)
            addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(context).apply {
                text = ltrValue(value)
                gravity = Gravity.END
                setTextColor(palette.primary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                // A long network name must not push the setting's own name away.
                maxWidth = valueMaxWidthPx
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(context.dpPx(12), 0, context.dpPx(4), 0)
            })
        }

    private fun toggleRow(title: String, subtitle: String, checked: Boolean, onToggle: (Boolean) -> Unit): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = context.dpPx(if (subtitle.isNotEmpty()) 61 else 48)
            setPadding(0, context.dpPx(4), 0, context.dpPx(4))
            isClickable = true
            isFocusable = true
            setOnClickListener { onToggle(!checked) }
            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply {
                    text = title
                    setTextColor(palette.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                })
                addView(TextView(context).apply {
                    text = subtitle
                    setTextColor(palette.textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding(0, context.dpPx(2), 0, 0)
                })
            }
            addRowIcon(title)
            addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(switchPill(context, palette, checked))
        }

    /** The icon tile modern CarLink shows before a setting's name. */
    private fun LinearLayout.addRowIcon(title: String) {
        val icon = rowIcons[title] ?: return
        val tile = context.dpPx(34)
        val pad = context.dpPx(8)
        addView(context.carLinkIcon(icon, palette.textPrimary).apply {
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                cornerRadius = context.dpF(10f)
                setColor(palette.glassInner)
                setStroke(context.dpPx(1), palette.hairline)
            }
        }, LinearLayout.LayoutParams(tile, tile).apply { marginEnd = context.dpPx(12) })
    }
}
