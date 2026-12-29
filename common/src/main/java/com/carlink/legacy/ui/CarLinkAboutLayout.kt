package com.carlink.legacy.ui

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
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
 * Faithful Android Views About screen (matching modern about-thanks-ar.png):
 * Clearly states that this legacy app is built on DiPlay-Legacy-Android 0.4.25
 * (with link and GPL-3.0 / AGPL-3.0 license) and carries the UI and USB box support
 * from CarLink CS75 Plus 2023 v2.5.4 (10217). All version numbers come from BuildConfig.
 */
class CarLinkAboutLayout(
    context: Context,
    private val palette: CarLinkPalette = CarLinkPalette.Dark,
    private val onBack: () -> Unit,
) : FrameLayout(context) {

    init {
        // Arabic that starts with a Latin name (CarPlay, Wi-Fi) still reads right to left.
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
            bottomMargin = context.dpPx(if (compact) 10 else 18)
        })

        // Brand column
        val brandCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
        }
        val iconPx = context.dpPx(if (compact) 52 else 68)
        brandCol.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_carplay)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = context.getString(R.string.app_name)
        }, LinearLayout.LayoutParams(iconPx, iconPx))
        brandCol.addView(TextView(context).apply {
            text = context.getString(R.string.app_name)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 20f else 24f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(0, context.dpPx(10), 0, context.dpPx(4))
        })
        brandCol.addView(TextView(context).apply {
            text = context.getString(R.string.carlink_legacy_tagline)
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, 0, 0, context.dpPx(12))
        })
        brandCol.addView(TextView(context).apply {
            text = context.getString(
                R.string.carlink_legacy_about_version,
                ltrValue(BuildConfig.CARLINK_LEGACY_VERSION_NAME),
                BuildConfig.CARLINK_LEGACY_VERSION_CODE,
            )
            setTextColor(palette.onPrimaryContainer)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            background = glassCardDrawable(context, palette, radiusDp = 999f, fill = palette.primaryContainer)
            setPadding(context.dpPx(14), context.dpPx(6), context.dpPx(14), context.dpPx(6))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // Cards column: Built on DiPlay-Legacy-Android 0.4.25 + CarLink CS75 Plus 2023 v2.5.4 (10217)
        val cardsCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        val developerCard = glassCard().apply {
            addView(sectionHeading(context.getString(R.string.carlink_legacy_about_developer_heading)))
            addView(bodyText(context.getString(R.string.carlink_legacy_about_developer_name)).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            })
            addView(linkText(R.string.carlink_legacy_about_repository, BuildConfig.CARLINK_REPOSITORY_URL))
        }
        cardsCol.addView(developerCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = context.dpPx(12)
        })

        val baseCard = glassCard().apply {
            addView(sectionHeading(context.getString(R.string.carlink_legacy_about_base_heading)))
            addView(bodyText(context.getString(
                R.string.carlink_legacy_about_base_body,
                BuildConfig.BASE_ENGINE_NAME,
                BuildConfig.BASE_ENGINE_VERSION,
            )))
            addView(metaText(context.getString(
                R.string.carlink_legacy_about_base_license,
                BuildConfig.BASE_ENGINE_LICENSE,
            )))
            addView(linkText(R.string.carlink_legacy_about_source_link, BuildConfig.BASE_ENGINE_URL))
        }
        cardsCol.addView(baseCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = context.dpPx(12)
        })

        val portCard = glassCard().apply {
            addView(sectionHeading(context.getString(R.string.carlink_legacy_about_port_heading)))
            addView(bodyText(context.getString(
                R.string.carlink_legacy_about_port_body,
                BuildConfig.CARLINK_PORT_SOURCE,
                BuildConfig.CARLINK_PORT_VERSION,
                BuildConfig.CARLINK_PORT_CODE,
            )))
        }
        cardsCol.addView(portCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val body = LinearLayout(context).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            if (wide) {
                addView(brandCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.42f))
                addView(View(context), LinearLayout.LayoutParams(context.dpPx(20), 1))
                addView(cardsCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.58f))
            } else {
                addView(brandCol, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(View(context), LinearLayout.LayoutParams(1, context.dpPx(14)))
                addView(cardsCol, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        }

        val scroll = ScrollView(context).apply {
            addView(body, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(root, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        followLanguageDirection()
        keepClearOfSystemBars()
    }

    private fun glassCard(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = glassCardDrawable(context, palette, radiusDp = 18f)
        val p = context.dpPx(16)
        setPadding(p, p, p, p)
    }

    private fun sectionHeading(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(palette.textTertiary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        setPadding(0, 0, 0, context.dpPx(6))
    }

    private fun bodyText(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(palette.textPrimary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
    }

    private fun linkText(label: Int, url: String): TextView = TextView(context).apply {
        text = context.getString(label, ltrValue(url))
        setTextColor(palette.primary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setPadding(0, context.dpPx(6), 0, 0)
        isClickable = true
        isFocusable = true
        setOnClickListener { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    }

    private fun metaText(text: String): TextView = TextView(context).apply {
        this.text = text
        setTextColor(palette.textSecondary)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        setPadding(0, context.dpPx(6), 0, 0)
    }
}
