package com.carlink.legacy.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.shilapi.xcertplay.hicarreceiver.HiCarQrEncoder
import com.shilapi.xcertplay.host.BuildConfig
import com.shilapi.xcertplay.host.R

/**
 * Full Android Views About screen matching modern CarLink's AboutScreen structure:
 * Identity, Special thanks (with F-e-n-y-x QR), Source code (CarPlay & Android Auto engine QRs),
 * Legacy-safe Updates (no modern APK install), Engines, Device info, Contact, Open-source Licenses &
 * Credits sheets, and Legal / Trademarks.
 */
class CarLinkAboutLayout(
    context: Context,
    private val palette: CarLinkPalette = CarLinkPalette.Dark,
    private val onBack: () -> Unit,
) : FrameLayout(context) {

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

        // 2. Special thanks card (F-e-n-y-x + engines + DiPlay-Legacy-Android 0.4.25 & CarLink 2.5.4 base)
        val thanksCard = glassCard()
        thanksCard.addView(cardHeader(context.getString(R.string.carlink_about_thanks)))
        thanksCard.addView(bodyText(context.getString(R.string.carlink_about_thanks_body, "F-e-n-y-x"), primary = true))
        thanksCard.addView(bodyText(context.getString(R.string.carlink_about_thanks_builds_on)))
        thanksCard.addView(bodyText(context.getString(R.string.carlink_legacy_base_note), primary = true))
        thanksCard.addView(qrPanel(
            label = context.getString(R.string.carlink_about_thanks_qr),
            url = CARLINK_UPSTREAM_URL,
            sizePx = context.dpPx(minOf(widthDp * 0.36f, heightDp * 0.34f).toInt().coerceIn(96, 144)),
        ))
        thanksCard.addView(bodyText(context.getString(R.string.carlink_about_edition_credit), primary = true))
        thanksCard.addView(bodyText(context.getString(R.string.carlink_about_changan_notice)))
        addCard(list, thanksCard)

        // 3. Source code card (CarPlay legacy engine + Android Auto engine QRs)
        val sourceCard = glassCard()
        sourceCard.addView(cardHeader(context.getString(R.string.carlink_about_source)))
        sourceCard.addView(bodyText(context.getString(R.string.carlink_about_source_body)))
        val qrSize = context.dpPx(minOf(widthDp * (if (wide) 0.28f else 0.38f), heightDp * 0.34f).toInt().coerceIn(96, 144))
        val qrContainer = LinearLayout(context).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, context.dpPx(8), 0, context.dpPx(4))
        }
        val cpQr = qrPanel(context.getString(R.string.carlink_about_qr_carplay), DIPLAY_LEGACY_URL, qrSize)
        val aaQr = qrPanel(context.getString(R.string.carlink_about_qr_aa), DIAUTO_URL, qrSize)
        if (wide) {
            qrContainer.addView(cpQr, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            qrContainer.addView(aaQr, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        } else {
            qrContainer.addView(cpQr)
            qrContainer.addView(aaQr)
        }
        sourceCard.addView(qrContainer)
        addCard(list, sourceCard)

        // 4. Updates card (legacy-safe: link only, never downloads/installs modern minSdk 25+ APKs)
        val updatesCard = glassCard()
        updatesCard.addView(cardHeader(context.getString(R.string.carlink_about_updates)))
        updatesCard.addView(bodyText(
            context.getString(R.string.carlink_legacy_about_version, BuildConfig.CARLINK_LEGACY_VERSION_NAME, BuildConfig.CARLINK_LEGACY_VERSION_CODE),
            primary = true,
        ))
        updatesCard.addView(bodyText(context.getString(R.string.carlink_legacy_updates_body)))
        updatesCard.addView(hairline())
        updatesCard.addView(linkRow(
            title = context.getString(R.string.carlink_legacy_updates_open),
            subtitle = LEGACY_BRANCH_URL,
            iconRes = R.drawable.carlink_ic_open_in_new,
            onClick = { openUrl(LEGACY_BRANCH_URL) },
        ))
        addCard(list, updatesCard)

        // 5. Engines card
        val enginesCard = glassCard()
        enginesCard.addView(cardHeader(context.getString(R.string.carlink_about_engines)))
        enginesCard.addView(infoRow(
            title = context.getString(R.string.carlink_about_carplay_engine),
            subtitle = context.getString(R.string.carlink_about_carplay_engine_value, "Legacy-Android 0.4.25 (GPL-3.0)"),
            iconRes = R.drawable.carlink_ic_phone_iphone,
        ))
        enginesCard.addView(hairline())
        enginesCard.addView(infoRow(
            title = context.getString(R.string.carlink_about_aa_engine),
            subtitle = context.getString(R.string.carlink_about_aa_engine_value, "OpenHeadUnit"),
            iconRes = R.drawable.carlink_ic_android,
        ))
        addCard(list, enginesCard)

        // 6. Device info card
        val deviceCard = glassCard()
        deviceCard.addView(cardHeader(context.getString(R.string.carlink_about_device)))
        val screenStr = "${dm.widthPixels}×${dm.heightPixels}"
        val mfg = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val androidStr = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        deviceCard.addView(infoRow(
            title = context.getString(R.string.carlink_about_device_name, mfg, Build.MODEL.orEmpty()),
            subtitle = context.getString(R.string.carlink_about_device_system, androidStr, screenStr),
            iconRes = R.drawable.carlink_ic_display_settings,
        ))
        addCard(list, deviceCard)

        // 7. Contact card
        val contactCard = glassCard()
        contactCard.addView(cardHeader(context.getString(R.string.carlink_about_contact)))
        contactCard.addView(linkRow(
            title = context.getString(R.string.carlink_about_contact),
            subtitle = CONTACT_EMAIL,
            iconRes = R.drawable.carlink_ic_info,
            onClick = { openUrl("mailto:$CONTACT_EMAIL") },
        ))
        addCard(list, contactCard)

        // 8. Open source card (Licenses & Credits sheets)
        val ossCard = glassCard()
        ossCard.addView(cardHeader(context.getString(R.string.carlink_about_open_source)))
        ossCard.addView(linkRow(
            title = context.getString(R.string.carlink_about_licenses),
            subtitle = context.getString(R.string.carlink_about_licenses_body),
            iconRes = R.drawable.carlink_ic_gavel,
            onClick = { showLicensesSheet() },
        ))
        ossCard.addView(hairline())
        ossCard.addView(linkRow(
            title = context.getString(R.string.carlink_about_credits),
            subtitle = context.getString(R.string.carlink_about_credits_body),
            iconRes = R.drawable.carlink_ic_info,
            onClick = { showCreditsSheet() },
        ))
        addCard(list, ossCard)

        // 9. Legal & Trademarks card
        val legalCard = glassCard()
        legalCard.addView(cardHeader(context.getString(R.string.carlink_about_legal)))
        legalCard.addView(bodyText(context.getString(R.string.carlink_about_trademarks)))
        legalCard.addView(bodyText(context.getString(R.string.carlink_about_not_certified)))
        legalCard.addView(bodyText(context.getString(R.string.carlink_about_byd)))
        addCard(list, legalCard)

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
            "• " + context.getString(R.string.carlink_about_lic_diplay),
            "• " + context.getString(R.string.carlink_about_lic_diauto),
            "• " + context.getString(R.string.carlink_about_lic_ffmpeg),
            "• " + context.getString(R.string.carlink_about_lic_libusb),
            "• " + context.getString(R.string.carlink_about_lic_speex),
            "• " + context.getString(R.string.carlink_about_lic_bc),
            "• " + context.getString(R.string.carlink_about_lic_protobuf),
            "• " + context.getString(R.string.carlink_about_lic_glide),
            "• " + context.getString(R.string.carlink_about_lic_slf4j),
            "• " + context.getString(R.string.carlink_about_lic_apache_name) + ": " + context.getString(R.string.carlink_about_lic_apache),
        ).joinToString("\n\n")
        CarLinkSheet(context, context.getString(R.string.carlink_about_licenses), body)
            .button(context.getString(R.string.carlink_home_cancel))
            .show()
    }

    private fun showCreditsSheet() {
        val body = listOf(
            "• CarLink: " + context.getString(R.string.carlink_about_credit_carlink, "F-e-n-y-x", "github.com/F-e-n-y-x/CarLink"),
            "• DiPlay-Legacy-Android 0.4.25: $DIPLAY_LEGACY_URL",
            "• " + context.getString(R.string.carlink_about_credit_diplay),
            "• " + context.getString(R.string.carlink_about_credit_diauto),
            "• " + context.getString(R.string.carlink_about_credit_openheadunit),
            "• " + context.getString(R.string.carlink_about_credit_headunit),
            "• " + context.getString(R.string.carlink_about_credit_symbols),
        ).joinToString("\n\n")
        CarLinkSheet(context, context.getString(R.string.carlink_about_credits), body)
            .button(context.getString(R.string.carlink_home_cancel))
            .show()
    }

    private fun qrPanel(label: String, url: String, sizePx: Int): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(context.dpPx(8), context.dpPx(10), context.dpPx(8), context.dpPx(10))
        isClickable = true
        isFocusable = true
        setOnClickListener { openUrl(url) }
        val bmp = runCatching { HiCarQrEncoder.encodeBitmap(url, sizePx) }.getOrNull()
        if (bmp != null) {
            addView(ImageView(context).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(context.dpPx(6), context.dpPx(6), context.dpPx(6), context.dpPx(6))
                background = GradientDrawable().apply {
                    cornerRadius = context.dpF(12f)
                    setColor(Color.WHITE)
                }
            }, LinearLayout.LayoutParams(sizePx, sizePx))
        }
        addView(TextView(context).apply {
            text = label
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, context.dpPx(6), 0, 0)
        })
        addView(TextView(context).apply {
            text = url.removePrefix("https://")
            setTextColor(palette.primary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            setPadding(0, context.dpPx(2), 0, 0)
        })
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

    private fun infoRow(title: String, subtitle: String, iconRes: Int): LinearLayout =
        rowBase(title, subtitle, iconRes, trailing = null, onClick = null)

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
        const val CARLINK_UPSTREAM_URL = "https://github.com/F-e-n-y-x/CarLink"
        const val DIPLAY_LEGACY_URL = "https://github.com/chery-coder/DiPlay-Legacy-Android"
        const val DIAUTO_URL = "https://github.com/shihabal3amri/DiAuto"
        const val LEGACY_BRANCH_URL = "https://github.com/0nezar0/CarLink-Changan/tree/legacy/android-4.4"
        const val CONTACT_EMAIL = "0nezar0@users.noreply.github.com"
    }
}
