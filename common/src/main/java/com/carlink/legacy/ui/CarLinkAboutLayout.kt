package com.carlink.legacy.ui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.shilapi.xcertplay.host.BuildConfig
import com.shilapi.xcertplay.host.R

/**
 * The About screen.
 * The app and its version, its developer, then the project it is built on, its source, licenses and trademarks.
 */
class CarLinkAboutLayout(
    context: Context,
    private val palette: CarLinkPalette = CarLinkPalette.Dark,
    private val onBack: () -> Unit,
) : FrameLayout(context) {

    /** The in-app updater's entry point, shown here as in modern CarLink's About. */
    interface Updates {
        /** Check for a new Lite release now, and offer it. */
        fun onCheckForUpdate()
        /** A label for an update the automatic check already found, or null when up to date. */
        fun updateAvailableLabel(): String?
        /** The status line of the main edition's About row; null keeps the default line. */
        fun updateDescription(): String? = null
        fun onUpdateChannelChanged() {}
    }

    constructor(context: Context, palette: CarLinkPalette, updates: Updates, onBack: () -> Unit) :
        this(context, palette, onBack) {
        this.updates = updates
        showUpdates()
    }

    private var updates: Updates? = null
    private lateinit var list: LinearLayout
    private lateinit var sourceCard: LinearLayout

    init {
        textDirection = View.TEXT_DIRECTION_LOCALE
        val isRtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        background = CarLinkAtmosphereDrawable(
            palette = palette,
            lightBiasX = if (isRtl) 0.72f else 0.28f,
            lightBiasY = 0.28f,
            plain = LegacySettingsPrefs.liteRendering(context),
        )

        val dm = resources.displayMetrics
        val heightDp = dm.heightPixels / dm.density
        val compact = CarLinkScale.unscaledHeightDp(context) <= 520f

        val outerH = context.dpPx(if (compact) 16 else 24)
        val outerV = context.dpPx(if (compact) 10 else 18)

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(outerH, outerV, outerH, outerV)
        }

        // Top bar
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
            setOnClickListener { onBack() }
        }
        val titleTv = TextView(context).apply {
            text = context.getString(R.string.carlink_settings_about)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 18f else 22f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(context.dpPx(12), 0, context.dpPx(12), 0)
        }
        topBar.addView(backBtn, LinearLayout.LayoutParams(backSize, backSize))
        topBar.addView(titleTv, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(topBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = context.dpPx(if (compact) 10 else 16)
        })

        val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        this.list = list

        // 1. Identity card
        val idCard = glassCard()
        val idRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iconPx = context.dpPx(if (compact) 48 else 60)
        idRow.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_carplay)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(iconPx, iconPx).apply { marginEnd = context.dpPx(14) })
        val idText = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        idText.addView(TextView(context).apply {
            text = context.getString(R.string.carlink_box_app_name)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 20f else 24f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        })
        idText.addView(TextView(context).apply {
            text = context.getString(R.string.carlink_about_tagline)
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, context.dpPx(2), 0, context.dpPx(4))
        })
        idText.addView(TextView(context).apply {
            text = context.getString(R.string.carlink_legacy_about_version, BuildConfig.CARLINK_LEGACY_VERSION_NAME, BuildConfig.CARLINK_LEGACY_VERSION_CODE)
            setTextColor(palette.primary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        })
        idRow.addView(idText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        idCard.addView(idRow)
        addCard(list, idCard)

        // 2. Who makes this app, and their own work in it
        val developerCard = glassCard()
        val developerText = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        developerText.addView(cardHeader(context.getString(R.string.carlink_about_developer_label)))
        developerText.addView(TextView(context).apply {
            val developerName = context.getString(R.string.carlink_about_developer_name)
            text = if (isRtl) ltrValue(developerName) else developerName
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 18f else 20f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(0, 0, 0, context.dpPx(2))
        })
        // The developer's nickname, smaller and muted. Android 4.4 needs an embedding to keep it left-to-right.
        developerText.addView(TextView(context).apply {
            val nickname = context.getString(R.string.carlink_about_developer_nickname)
            text = if (isRtl) ltrValue(nickname) else nickname
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, 0, 0, context.dpPx(8))
        })
        developerText.addView(TextView(context).apply {
            val adapters = context.getString(R.string.carlink_about_project_adapters)
            // Android 4.4 needs an embedding (not an isolate) to keep these Latin names and their parentheses intact.
            text = if (isRtl) adapters.replace("(AutoKit)", ltrValue("(AutoKit)"))
                .replace("(AI Box)", ltrValue("(AI\u00A0Box)")) else adapters
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            setPadding(0, 0, 0, context.dpPx(4))
        })

        val wide = dm.widthPixels / dm.density >= 520f
        val qrSize = context.dpPx(if (wide) (if (heightDp <= 340f) 120 else 144) else 160)
        val caption = context.getString(R.string.carlink_about_project_qr)
        val projectCode = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            isFocusable = true
            setOnClickListener { openUrl(PROJECT_URL) }
        }
        projectCode.addView(ImageView(context).apply {
            tag = PROJECT_QR_TAG
            setImageBitmap(CarLinkQr.bitmap(PROJECT_URL, maxOf(1, qrSize)))
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            contentDescription = caption
        }, LinearLayout.LayoutParams(qrSize, qrSize))
        // The app name and the developer's nickname, then the page link, as under the F-e-n-y-x code in the main edition.
        projectCode.addView(TextView(context).apply {
            val name = context.getString(R.string.carlink_about_project_qr_caption)
            text = if (isRtl) ltrValue(name) else name
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, context.dpPx(8), 0, 0)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        projectCode.addView(TextView(context).apply {
            val link = PROJECT_URL.removePrefix("https://")
            text = if (isRtl) ltrValue(link) else link
            setTextColor(palette.textTertiary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            setPadding(0, context.dpPx(2), 0, 0)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        projectCode.addView(TextView(context).apply {
            text = caption
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            setPadding(0, context.dpPx(6), 0, 0)
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val developerRow = LinearLayout(context).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = if (wide) Gravity.CENTER_VERTICAL else Gravity.CENTER_HORIZONTAL
        }
        if (wide) {
            developerRow.addView(developerText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = context.dpPx(20)
            })
            developerRow.addView(projectCode, LinearLayout.LayoutParams(
                context.dpPx(if (dm.widthPixels / dm.density >= 700f) 240 else 200),
                LinearLayout.LayoutParams.WRAP_CONTENT))
        } else {
            developerRow.addView(developerText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            developerRow.addView(projectCode, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dpPx(14)
            })
        }
        developerCard.addView(developerRow)
        addCard(list, developerCard)

        // 3. What it is built on, its source, licenses and trademarks
        val sourceCard = glassCard()
        this.sourceCard = sourceCard
        sourceCard.addView(bodyText(context.getString(R.string.carlink_legacy_base_note)))
        sourceCard.addView(hairline())
        sourceCard.addView(linkRow(
            title = context.getString(R.string.carlink_about_source),
            subtitle = LEGACY_BRANCH_URL.removePrefix("https://"),
            iconRes = R.drawable.carlink_ic_open_in_new,
            onClick = { openUrl(LEGACY_BRANCH_URL) },
        ))
        sourceCard.addView(hairline())
        sourceCard.addView(linkRow(
            title = context.getString(R.string.carlink_about_licenses),
            subtitle = context.getString(R.string.carlink_about_licenses_body),
            iconRes = R.drawable.carlink_ic_gavel,
            onClick = { showLicensesSheet() },
        ))
        sourceCard.addView(hairline())
        sourceCard.addView(linkRow(
            title = context.getString(R.string.carlink_about_legal),
            subtitle = "CarPlay · Android Auto · Changan",
            iconRes = R.drawable.carlink_ic_info,
            onClick = { showTrademarksSheet() },
        ))
        addCard(list, sourceCard)

        // 4. Contact card
        val contactCard = glassCard()
        contactCard.addView(cardHeader(context.getString(R.string.carlink_about_contact)))
        contactCard.addView(linkRow(
            title = context.getString(R.string.carlink_about_contact),
            subtitle = CONTACT_EMAIL,
            iconRes = R.drawable.carlink_ic_info,
            onClick = { openUrl("mailto:" + CONTACT_EMAIL) },
        ))
        addCard(list, contactCard)

        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        followLanguageDirection()
        keepClearOfSystemBars()
    }

    private fun showLicensesSheet() {
        val body = listOf(
            context.getString(R.string.carlink_about_licenses_intro),
            context.getString(R.string.carlink_about_licenses_source),
            "• DiPlay-Legacy-Android 0.4.25 — GPL-3.0 ($DIPLAY_LEGACY_URL)",
            "• DiPlay — " + context.getString(R.string.carlink_about_lic_diplay) + " " + context.getString(R.string.carlink_about_credit_diplay),
            "• DiAuto — " + context.getString(R.string.carlink_about_lic_diauto) + " " + context.getString(R.string.carlink_about_credit_diauto) + " ($DIAUTO_URL)",
            "• Open Headunit — " + context.getString(R.string.carlink_about_credit_openheadunit),
            "• Headunit — " + context.getString(R.string.carlink_about_credit_headunit),
            "• CarLink — F-e-n-y-x ($CARLINK_UPSTREAM_URL)",
            "• FFmpeg — " + context.getString(R.string.carlink_about_lic_ffmpeg),
            "• libusb — " + context.getString(R.string.carlink_about_lic_libusb),
            "• SpeexDSP — " + context.getString(R.string.carlink_about_lic_speex),
            "• Bouncy Castle — " + context.getString(R.string.carlink_about_lic_bc),
            "• Protocol Buffers — " + context.getString(R.string.carlink_about_lic_protobuf),
            "• Glide — " + context.getString(R.string.carlink_about_lic_glide),
            "• SLF4J — " + context.getString(R.string.carlink_about_lic_slf4j),
            "• " + context.getString(R.string.carlink_about_lic_apache_name) + ": " + context.getString(R.string.carlink_about_lic_apache),
        ).joinToString("\n\n")
        CarLinkSheet(context, context.getString(R.string.carlink_about_licenses), body)
            .button(context.getString(R.string.carlink_home_cancel))
            .show()
    }

    private fun showTrademarksSheet() {
        val body = listOf(
            R.string.carlink_about_trademarks,
            R.string.carlink_about_not_certified,
            R.string.carlink_about_changan_notice,
        ).joinToString("\n\n") { context.getString(it) }
        CarLinkSheet(context, context.getString(R.string.carlink_about_legal), body)
            .button(context.getString(R.string.carlink_home_cancel))
            .show()
    }

    private fun glassCard(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = glassCardDrawable(context, palette, radiusDp = 18f)
        setPadding(context.dpPx(18), context.dpPx(14), context.dpPx(18), context.dpPx(14))
    }

    private fun addCard(list: LinearLayout, card: LinearLayout) {
        list.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = context.dpPx(12)
        })
    }

    private fun cardHeader(text: String): TextView = TextView(context).apply {
        this.text = text.uppercase()
        setTextColor(palette.primary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        setPadding(0, 0, 0, context.dpPx(8))
    }

    private fun bodyText(text: String, primary: Boolean = false): TextView = TextView(context).apply {
        this.text = text
        setTextColor(if (primary) palette.textPrimary else palette.textSecondary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (primary) 14f else 12.5f)
        setPadding(0, 0, 0, context.dpPx(8))
    }

    private fun hairline(): View = View(context).apply {
        setBackgroundColor(palette.hairline)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, context.dpPx(1)).apply {
            topMargin = context.dpPx(8)
            bottomMargin = context.dpPx(8)
        }
    }

    /** Updates card right under the app's name and version, where modern CarLink's About has it. */
    private fun showUpdates() {
        val updates = updates ?: return
        val card = glassCard()
        updatesCard = card
        card.addView(cardHeader(context.getString(R.string.carlink_about_updates)))
        val waiting = updates.updateAvailableLabel()
        card.addView(linkRow(
            title = context.getString(R.string.carlink_update_check_now),
            subtitle = updates.updateDescription() ?: if (waiting != null) context.getString(R.string.carlink_update_available, waiting)
                else context.getString(R.string.carlink_update_check_now_detail),
            iconRes = R.drawable.carlink_ic_refresh,
            onClick = { updates.onCheckForUpdate() },
        ))
        fun toggle(title: Int, subtitle: Int, checked: Boolean, save: (Boolean) -> Unit) {
            card.addView(hairline())
            card.addView(rowBase(context.getString(title), context.getString(subtitle), R.drawable.carlink_ic_refresh,
                trailing = null, onClick = { save(!checked); rebuildUpdates(card) }).apply {
                addView(switchPill(context, palette, checked))
            })
        }
        toggle(R.string.carlink_update_auto, R.string.carlink_update_auto_detail,
            LegacySettingsPrefs.updateAutoCheck(context)) { LegacySettingsPrefs.setUpdateAutoCheck(context, it) }
        toggle(R.string.carlink_update_tests, R.string.carlink_update_tests_detail,
            LegacySettingsPrefs.updateIncludeTests(context)) {
            LegacySettingsPrefs.setUpdateIncludeTests(context, it)
            updates.onUpdateChannelChanged()
        }
        // After the developer card and before the source card, where modern CarLink's narrow About puts Updates.
        val at = list.indexOfChild(sourceCard)
        list.addView(card, at, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = context.dpPx(14)
        })
    }

    private var updatesCard: LinearLayout? = null

    /** Redraws the Updates card when a check starts or finishes. */
    fun refreshUpdates() {
        val card = updatesCard ?: return
        card.post {
            val current = updatesCard
            if (current != null && current.parent === list) rebuildUpdates(current)
        }
    }

    private fun rebuildUpdates(card: LinearLayout) {
        list.removeView(card)
        showUpdates()
    }

    private fun linkRow(title: String, subtitle: String, iconRes: Int, onClick: () -> Unit): LinearLayout =
        rowBase(title, subtitle, iconRes, trailing = "›", onClick = onClick)

    private fun rowBase(
        title: String,
        subtitle: String,
        iconRes: Int,
        trailing: String?,
        onClick: (() -> Unit)?,
    ): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.dpPx(48)
        setPadding(0, context.dpPx(4), 0, context.dpPx(4))
        if (onClick != null) {
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val tile = context.dpPx(34)
        val pad = context.dpPx(8)
        addView(context.carLinkIcon(iconRes, palette.textPrimary).apply {
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                cornerRadius = context.dpF(10f)
                setColor(palette.glassInner)
                setStroke(context.dpPx(1), palette.hairline)
            }
        }, LinearLayout.LayoutParams(tile, tile).apply { marginEnd = context.dpPx(12) })
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = title
                setTextColor(palette.textPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            })
            addView(TextView(context).apply {
                text = subtitle
                setTextColor(palette.textSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, context.dpPx(2), 0, 0)
            })
        }
        addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (trailing != null) {
            addView(TextView(context).apply {
                text = trailing
                setTextColor(palette.primary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setPadding(context.dpPx(10), 0, context.dpPx(4), 0)
            })
        }
    }

    private fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    companion object {
        const val PROJECT_URL = "https://0nezar0.github.io/carlink-releases/lite/"
        const val PROJECT_QR_TAG = "carlink-about-project-qr"
        const val CARLINK_UPSTREAM_URL = "https://github.com/F-e-n-y-x/CarLink"
        const val DIPLAY_LEGACY_URL = "https://github.com/chery-coder/DiPlay-Legacy-Android"
        const val DIAUTO_URL = "https://github.com/shihabal3amri/DiAuto"
        const val LEGACY_BRANCH_URL = "https://github.com/0nezar0/CarLink-Changan/tree/legacy/android-4.4"
        const val CONTACT_EMAIL = "alhazmi.n.car@gmail.com"
    }
}
