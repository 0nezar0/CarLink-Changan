package com.carlink.legacy.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.carlink.legacy.aibox.LegacyAiBoxMode
import com.carlink.legacy.aibox.LegacyAiBoxSettings
import com.carlink.legacy.autokit.AutoKitAndroidAutoDpi
import com.carlink.legacy.autokit.AutoKitBoxAudio
import com.carlink.legacy.autokit.AutoKitNightMode
import com.carlink.legacy.autokit.LegacyAutoKitActivity
import com.shilapi.xcertplay.host.R

/**
 * Faithful Android Views recreation of CarLink's modern Settings screen
 * (settings-main-ar.png & settings-boxes-ar.png):
 * Top bar with circular glass Back button + title + "Show advanced" pill,
 * 7-category start rail in exact modern CarLink order with Ion cyan active bar,
 * and glass cards with hairline dividers, Ion cyan switches, and value rows.
 */
class CarLinkSettingsLayout(
    context: Context,
    private val palette: CarLinkPalette = CarLinkPalette.Dark,
    private val callbacks: Callbacks,
) : FrameLayout(context) {

    enum class Tab(val titleRes: Int, val summaryRes: Int) {
        CONNECTION(R.string.carlink_settings_cat_connection, R.string.carlink_settings_cat_connection_summary),
        DISPLAY(R.string.carlink_settings_cat_display, R.string.carlink_settings_cat_display_summary),
        SOUND(R.string.carlink_settings_cat_sound, R.string.carlink_settings_cat_sound_summary),
        NAVIGATION(R.string.carlink_settings_cat_navigation, R.string.carlink_settings_cat_navigation_summary),
        CAR(R.string.carlink_settings_cat_car, R.string.carlink_settings_cat_car_summary),
        GENERAL(R.string.carlink_settings_cat_general, R.string.carlink_settings_cat_general_summary),
        BOXES(R.string.carlink_settings_cat_boxes, R.string.carlink_settings_cat_boxes_summary),
    }

    interface Callbacks {
        fun onBack()
        fun onOpenEngineSettings(section: String)
        fun onOpenAutoKit()
        fun onLaunchAiBox()
        fun onExportDiagnostics()
        fun onCycleAndroidMode(enabled: Boolean)
        fun isAndroidModeEnabled(): Boolean
    }

    var selectedTab: Tab = Tab.CONNECTION
        private set

    var showAdvanced: Boolean = false
        private set

    private val railContainer: LinearLayout
    private val contentContainer: LinearLayout
    private val advancedPill: LinearLayout
    private val advancedSwitchDot: View
    private val railViews = HashMap<Tab, Pair<LinearLayout, View>>()

    init {
        val isRtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        background = CarLinkAtmosphereDrawable(
            palette = palette,
            lightBiasX = if (isRtl) 0.25f else 0.75f,
            lightBiasY = 0.25f,
        )

        val dm = resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val heightDp = dm.heightPixels / dm.density
        val wide = widthDp >= 560f
        val compact = heightDp <= 520f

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
        val backSize = context.dpPx(if (compact) 38 else 44)
        val backBtn = TextView(context).apply {
            text = if (isRtl) "→" else "←"
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            background = glassCircleDrawable(context, palette)
            contentDescription = context.getString(R.string.carlink_settings_back)
            isClickable = true
            isFocusable = true
            setOnClickListener { callbacks.onBack() }
        }
        val titleTv = TextView(context).apply {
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
        railContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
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
                setOnClickListener { selectTab(tab) }
                addView(indicator, LinearLayout.LayoutParams(context.dpPx(3), context.dpPx(20)))
                addView(TextView(context).apply {
                    text = context.getString(tab.titleRes)
                    setTextColor(palette.textPrimary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 13f else 15f)
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    isSingleLine = true
                    ellipsize = TextUtils.TruncateAt.END
                    setPadding(context.dpPx(10), 0, context.dpPx(10), 0)
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            }
            railViews[tab] = row to indicator
            railContainer.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = context.dpPx(if (compact) 6 else 8)
            })
        }

        contentContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val railScroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            addView(railContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        val contentScroll = ScrollView(context).apply {
            addView(contentContainer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        if (wide) {
            val panes = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                val railWeight = if (widthDp >= 900f) 0.28f else 0.32f
                addView(railScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, railWeight))
                addView(View(context), LinearLayout.LayoutParams(context.dpPx(if (compact) 14 else 22), 1))
                addView(contentScroll, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f - railWeight))
            }
            root.addView(panes, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            val stacked = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(railScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dpPx(180)))
                addView(View(context), LinearLayout.LayoutParams(1, context.dpPx(12)))
                addView(contentScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            }
            root.addView(stacked, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }

        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        refreshAdvancedPill()
        selectTab(Tab.CONNECTION)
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
        renderContent()
    }

    private fun refreshAdvancedPill() {
        (advancedSwitchDot.background as? GradientDrawable)?.setColor(
            if (showAdvanced) palette.primary else palette.textSecondary
        )
    }

    private fun renderContent() {
        contentContainer.removeAllViews()
        val tab = selectedTab

        // Category header
        contentContainer.addView(TextView(context).apply {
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
            Tab.DISPLAY -> buildEngineShortcutCard("display")
            Tab.SOUND -> buildEngineShortcutCard("audio")
            Tab.NAVIGATION -> buildEngineShortcutCard("navigation")
            Tab.CAR -> buildEngineShortcutCard("controls")
            Tab.GENERAL -> buildGeneralCards()
            Tab.BOXES -> buildBoxesCards()
        }

        if (showAdvanced) {
            val advCard = glassCard()
            advCard.addView(actionRow(
                title = context.getString(R.string.carlink_settings_show_advanced),
                subtitle = context.getString(R.string.carlink_settings_show_advanced_detail),
                value = "›",
                onClick = { callbacks.onOpenEngineSettings(tab.name.lowercase()) },
            ))
            addCard(advCard)
        }
    }

    private fun buildConnectionCards() {
        val card = glassCard()
        card.addView(toggleRow(
            title = "Android Auto",
            subtitle = context.getString(R.string.carlink_home_ready_body),
            checked = callbacks.isAndroidModeEnabled(),
            onToggle = { next -> callbacks.onCycleAndroidMode(next); renderContent() },
        ))
        card.addView(hairline())
        card.addView(actionRow(
            title = context.getString(R.string.carlink_settings_cat_connection),
            subtitle = context.getString(R.string.carlink_settings_cat_connection_summary),
            value = "›",
            onClick = { callbacks.onOpenEngineSettings("connection") },
        ))
        addCard(card)
    }

    private fun buildEngineShortcutCard(section: String) {
        val card = glassCard()
        card.addView(actionRow(
            title = context.getString(selectedTab.titleRes),
            subtitle = context.getString(selectedTab.summaryRes),
            value = "›",
            onClick = { callbacks.onOpenEngineSettings(section) },
        ))
        addCard(card)
    }

    private fun buildGeneralCards() {
        val card = glassCard()
        card.addView(actionRow(
            title = context.getString(R.string.carlink_diagnostics_button),
            subtitle = context.getString(R.string.carlink_settings_cat_general_summary),
            value = "›",
            onClick = { callbacks.onExportDiagnostics() },
        ))
        card.addView(hairline())
        card.addView(actionRow(
            title = context.getString(R.string.carlink_settings_about),
            subtitle = context.getString(R.string.carlink_settings_about_summary),
            value = "API ${Build.VERSION.SDK_INT}",
            onClick = { callbacks.onOpenEngineSettings("about") },
        ))
        addCard(card)
    }

    private fun buildBoxesCards() {
        // AI Box card (matches settings-boxes-ar.png!)
        val aiCard = glassCard()
        aiCard.addView(sectionHeader("AI BOX"))
        aiCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_aibox_enable),
            subtitle = context.getString(R.string.carlink_box_aibox_enable_detail),
            checked = LegacyAiBoxMode.isEnabled(context),
            onToggle = { next -> LegacyAiBoxMode.setEnabled(context, next); renderContent() },
        ))
        aiCard.addView(hairline())
        val curFps = LegacyAiBoxSettings.fps(context)
        aiCard.addView(actionRow(
            title = context.getString(R.string.carlink_box_fps),
            subtitle = context.getString(R.string.carlink_box_next_connection),
            value = "FPS $curFps",
            onClick = {
                val next = if (curFps == 30) 60 else 30
                LegacyAiBoxSettings.setFps(context, next)
                renderContent()
            },
        ))
        aiCard.addView(hairline())
        val curCodec = LegacyAiBoxSettings.codec(context)
        val codecLabel = when (curCodec) {
            LegacyAiBoxSettings.CODEC_H264 -> "H.264"
            LegacyAiBoxSettings.CODEC_HEVC -> "H.265 / HEVC"
            else -> context.getString(R.string.carlink_box_codec_auto)
        }
        aiCard.addView(actionRow(
            title = context.getString(R.string.carlink_box_codec),
            subtitle = context.getString(R.string.carlink_box_codec_detail),
            value = codecLabel,
            onClick = {
                val next = when (curCodec) {
                    LegacyAiBoxSettings.CODEC_H264 -> if (Build.VERSION.SDK_INT >= 21) LegacyAiBoxSettings.CODEC_AUTO else LegacyAiBoxSettings.CODEC_H264
                    LegacyAiBoxSettings.CODEC_AUTO -> LegacyAiBoxSettings.CODEC_HEVC
                    else -> LegacyAiBoxSettings.CODEC_H264
                }
                LegacyAiBoxSettings.setCodec(context, next)
                renderContent()
            },
        ))
        aiCard.addView(hairline())
        aiCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_guard),
            subtitle = context.getString(R.string.carlink_box_guard_detail),
            checked = LegacyAiBoxSettings.videoGuard(context),
            onToggle = { next -> LegacyAiBoxSettings.setVideoGuard(context, next); renderContent() },
        ))
        aiCard.addView(hairline())
        aiCard.addView(actionRow(
            title = context.getString(R.string.carlink_aibox_button),
            subtitle = context.getString(R.string.carlink_aibox_hint),
            value = "›",
            onClick = { callbacks.onLaunchAiBox() },
        ))
        addCard(aiCard)

        // AutoKit card
        val akCard = glassCard()
        akCard.addView(sectionHeader("AUTOKIT"))
        akCard.addView(toggleRow(
            title = context.getString(R.string.carlink_box_autokit_enable),
            subtitle = context.getString(R.string.carlink_box_autokit_enable_detail),
            checked = LegacyAutoKitActivity.isEnabled(context),
            onToggle = { next -> LegacyAutoKitActivity.setEnabled(context, next); renderContent() },
        ))
        akCard.addView(hairline())
        akCard.addView(actionRow(
            title = context.getString(R.string.carlink_box_autokit_open),
            subtitle = context.getString(R.string.carlink_box_autokit_open_detail),
            value = "›",
            onClick = { callbacks.onOpenAutoKit() },
        ))
        akCard.addView(hairline())
        val callDb = AutoKitBoxAudio.callLevelDb(context)
        akCard.addView(actionRow(
            title = "AutoKit Call Level",
            subtitle = "dB",
            value = "${if (callDb > 0) "+" else ""}${callDb} dB",
            onClick = {
                val idx = AutoKitBoxAudio.CALL_CHOICES.indexOf(callDb).coerceAtLeast(0)
                val next = AutoKitBoxAudio.CALL_CHOICES[(idx + 1) % AutoKitBoxAudio.CALL_CHOICES.size]
                AutoKitBoxAudio.setCallLevelDb(context, next)
                renderContent()
            },
        ))
        akCard.addView(hairline())
        val micDb = AutoKitBoxAudio.micGainDb(context)
        akCard.addView(actionRow(
            title = "AutoKit Mic Gain",
            subtitle = "dB",
            value = "${if (micDb > 0) "+" else ""}${micDb} dB",
            onClick = {
                val idx = AutoKitBoxAudio.MIC_CHOICES.indexOf(micDb).coerceAtLeast(0)
                val next = AutoKitBoxAudio.MIC_CHOICES[(idx + 1) % AutoKitBoxAudio.MIC_CHOICES.size]
                AutoKitBoxAudio.setMicGainDb(context, next)
                renderContent()
            },
        ))
        akCard.addView(hairline())
        val nightMode = LegacyAutoKitActivity.savedNightMode(context)
        val nightLabel = when (nightMode) {
            AutoKitNightMode.DAY -> "Day"
            AutoKitNightMode.NIGHT -> "Night"
            else -> context.getString(R.string.carlink_box_codec_auto)
        }
        akCard.addView(actionRow(
            title = "AutoKit Night Mode",
            subtitle = context.getString(R.string.carlink_box_next_connection),
            value = nightLabel,
            onClick = {
                val next = when (nightMode) {
                    AutoKitNightMode.AUTOMATIC -> AutoKitNightMode.DAY
                    AutoKitNightMode.DAY -> AutoKitNightMode.NIGHT
                    else -> AutoKitNightMode.AUTOMATIC
                }
                LegacyAutoKitActivity.setSavedNightMode(context, next)
                renderContent()
            },
        ))
        akCard.addView(hairline())
        val aaDpi = AutoKitAndroidAutoDpi.savedDpi(context)
        akCard.addView(actionRow(
            title = "AutoKit Android Auto DPI",
            subtitle = context.getString(R.string.carlink_box_next_connection),
            value = if (aaDpi == 0) context.getString(R.string.carlink_box_codec_auto) else "$aaDpi dpi",
            onClick = {
                val idx = AutoKitAndroidAutoDpi.CHOICES.indexOf(aaDpi).coerceAtLeast(0)
                val next = AutoKitAndroidAutoDpi.CHOICES[(idx + 1) % AutoKitAndroidAutoDpi.CHOICES.size]
                AutoKitAndroidAutoDpi.setSavedDpi(context, next)
                renderContent()
            },
        ))
        addCard(akCard)
    }

    private fun glassCard(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = glassCardDrawable(context, palette, radiusDp = 18f)
        val p = context.dpPx(14)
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
                addView(TextView(context).apply {
                    text = subtitle
                    setTextColor(palette.textSecondary)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding(0, context.dpPx(2), 0, 0)
                })
            }
            addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(TextView(context).apply {
                text = value
                setTextColor(palette.primary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                setPadding(context.dpPx(12), 0, context.dpPx(4), 0)
            })
        }

    private fun toggleRow(title: String, subtitle: String, checked: Boolean, onToggle: (Boolean) -> Unit): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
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
            addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(ionSwitchPill(checked))
        }

    private fun ionSwitchPill(checked: Boolean): FrameLayout {
        val w = context.dpPx(46)
        val h = context.dpPx(26)
        val thumb = context.dpPx(20)
        val pad = context.dpPx(3)
        return FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(w, h).apply { marginStart = context.dpPx(12) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = context.dpF(999f)
                setColor(if (checked) palette.primary else palette.surfaceHigh)
            }
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (checked) palette.onPrimary else palette.textSecondary)
                }
            }, LayoutParams(thumb, thumb, Gravity.CENTER_VERTICAL or if (checked) Gravity.END else Gravity.START).apply {
                marginStart = pad
                marginEnd = pad
            })
        }
    }
}
