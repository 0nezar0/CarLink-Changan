package com.carlink.legacy.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.graphics.PorterDuff
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.appcompat.content.res.AppCompatResources
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.carlink.legacy.autokit.AutoKitLink
import com.shilapi.xcertplay.host.R
import java.util.Locale
import kotlin.math.min

/**
 * Faithful Android Views recreation of CarLink's modern Home screen (home-ar.png):
 * Graphite & Ion atmosphere, top bar with CarLink brand and circular glass Settings button,
 * hero stage with LinkDialView + status pill + headline + Ion cyan pill CTA, and a 3-cell
 * bottom glass dock for Phone, Network, and USB Boxes (AutoKit & AI Box).
 * Adapts cleanly to 1920x720, 1024x600, 800x480, and portrait handheld screens.
 */
class CarLinkHomeLayout(
    context: Context,
    private val palette: CarLinkPalette = CarLinkPalette.Dark,
    private val callbacks: Callbacks,
) : FrameLayout(context) {

    interface Callbacks {
        fun onPrimaryConnect()
        fun onUsbConnect()
        fun onStartSelf()
        fun onOpenSettings()
        fun onSelectPhoneOrMode()
        fun onOpenNetwork()
        fun onOpenBluetooth()
    }

    data class State(
        val phoneName: String? = null,
        val engineLabel: String = "CarPlay",
        val bluetoothOn: Boolean? = null,
        val networkLabel: String = "Wi-Fi Direct",
        val networkIcon: Int = R.drawable.carlink_ic_p2p,
        val connected: Boolean = false,
        val connecting: Boolean = false,
        val boxAttachedName: String? = null,
        /** Wireless Android Auto is ready; the phone starts it when its Bluetooth connects. */
        val waitingForPhone: Boolean = false,
        /** "Run Android Auto on this screen": switched on in Settings and possible on this device. */
        val offersSelf: Boolean = false,
        val dialProgress: Float = 0f,
        /** The driver picked an engine that has no saved phone, so its name replaces the general hint. */
        val engineChosen: Boolean = false,
        /** An Android phone or iPhone is on the cable, so the USB button has something to start. */
        val phoneOnCable: Boolean = false,
        val still: Boolean = false,
        /** The attempt's details, on the screen that waits for CarPlay's picture. */
        val attempt: Attempt? = null,
        /** A runtime permission the connection needs is missing (Android 6 and later only). */
        val permissionsNeeded: Boolean = false,
        /** Words of their own instead of the phone's, while a box connects or runs. */
        val title: String? = null,
        val body: String? = null,
    )

    data class Attempt(
        /** 0 reaching the phone, 1 answered, 2 linking, 3 picture. */
        val step: Int,
        val notAnswering: Boolean,
        val wireless: Boolean,
        val iphone: Boolean = true,
        /** Why it failed, in the engine's words. */
        val problem: CharSequence? = null,
        /** What the driver has to know or do meanwhile, in the engine's words. */
        val message: CharSequence? = null,
        val hint: CharSequence? = null,
        val technical: CharSequence? = null,
        /** What the driver can press, such as "Retry"; null while it goes on by itself. */
        val action: CharSequence? = null,
        /** The first two steps reach the box, not the phone. */
        val box: Boolean = false,
    )

    val dialView: LinkDialView
    /** The main button offers pairing, because no phone or engine has been chosen yet. */
    internal var offersPairing = false
        private set
    /** What the main button does now, as in modern CarLink. */
    internal enum class MainAction { PERMISSION, BLUETOOTH_OFF, BOX, PAIR, CONNECT, SESSION }
    internal var mainAction = MainAction.CONNECT
        private set
    private val eyebrowDot: View
    private val eyebrowText: TextView
    private val headlineView: TextView
    private val subtitleView: TextView
    private val primaryButton: TextView
    private val secondaryButton: TextView
    private val selfButton: TextView
    private val phoneCellValue: TextView
    private val networkCellValue: TextView
    private val bluetoothCellValue: TextView
    private val bluetoothIcon: ImageView
    private val networkIcon: ImageView
    private var shownNetworkIcon = 0
    private val boxDot: View

    init {
        // Arabic that starts with a Latin name (CarPlay, Wi-Fi) still reads right to left.
        textDirection = View.TEXT_DIRECTION_LOCALE
        val isRtl = resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        background = CarLinkAtmosphereDrawable(
            palette = palette,
            lightBiasX = if (isRtl) 0.72f else 0.28f,
            lightBiasY = 0.44f,
            plain = LegacySettingsPrefs.liteRendering(context),
        )

        val dm = resources.displayMetrics
        val widthDp = dm.widthPixels / dm.density
        val heightDp = dm.heightPixels / dm.density
        val wide = widthDp >= 580f
        val compactHeight = CarLinkScale.unscaledHeightDp(context) <= 520f

        val outerPadH = context.dpPx(if (compactHeight) 18 else 28)
        val outerPadV = context.dpPx(if (compactHeight) 12 else 20)

        val rootCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(outerPadH, outerPadV, outerPadH, outerPadV)
        }

        // 1. Top bar: CarLink brand on start, circular glass Settings button on end
        val topBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brandRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brandIcon = ImageView(context).apply {
            setImageResource(R.drawable.ic_carplay)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = context.getString(R.string.carlink_box_app_name)
        }
        val iconPx = context.dpPx(if (compactHeight) 26 else 32)
        brandRow.addView(brandIcon, LinearLayout.LayoutParams(iconPx, iconPx))

        val brandTitle = TextView(context).apply {
            text = context.getString(R.string.carlink_box_app_name)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compactHeight || widthDp < 400f) 15f else 18f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(context.dpPx(10), 0, context.dpPx(10), 0)
        }
        brandRow.addView(brandTitle, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val settingsSize = context.dpPx(48)
        val settingsBtn = FrameLayout(context).apply {
            background = glassCircleDrawable(context, palette)
            contentDescription = context.getString(R.string.carlink_home_settings)
            isClickable = true
            isFocusable = true
            setOnClickListener { callbacks.onOpenSettings() }
            addView(GearIconView(context, palette.textPrimary), LayoutParams(
                context.dpPx(20), context.dpPx(20), Gravity.CENTER))
        }

        topBar.addView(brandRow, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        topBar.addView(settingsBtn, LinearLayout.LayoutParams(settingsSize, settingsSize))
        rootCol.addView(topBar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // 2. Hero stage: LinkDial + status/headline/CTA
        val dialSizeDp = when {
            !wide -> min(widthDp * 0.56f, heightDp * 0.25f).coerceIn(120f, 220f)
            compactHeight -> min(heightDp * 0.48f, widthDp * 0.28f).coerceIn(140f, 190f)
            else -> min(heightDp * 0.50f, widthDp * 0.30f).coerceIn(176f, 260f)
        }
        val dialPx = context.dpPx(dialSizeDp.toInt())
        dialView = LinkDialView(context).apply {
            this.palette = this@CarLinkHomeLayout.palette
            // Display only, as in modern CarLink: connecting is the button's job.
            isClickable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        // Status eyebrow pill
        eyebrowDot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.primary)
            }
        }
        eyebrowText = TextView(context).apply {
            text = context.getString(R.string.carlink_home_eyebrow_ready)
            setTextColor(palette.onPrimaryContainer)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compactHeight) 12f else 13f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            setPadding(context.dpPx(6), 0, context.dpPx(6), 0)
        }
        val eyebrowPill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = context.dpF(999f)
                setColor(palette.primaryContainer)
                setStroke(maxOf(1, context.dpPx(1)), withAlpha(palette.primary, 0.35f))
            }
            setPadding(context.dpPx(12), context.dpPx(5), context.dpPx(12), context.dpPx(5))
            val dotPx = context.dpPx(7)
            addView(eyebrowDot, LinearLayout.LayoutParams(dotPx, dotPx))
            addView(eyebrowText)
        }

        headlineView = TextView(context).apply {
            gravity = if (wide) Gravity.START else Gravity.CENTER_HORIZONTAL // in line with the dial and buttons
            text = context.getString(R.string.carlink_home_ready_title)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compactHeight) 20f else 26f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, context.dpPx(if (compactHeight) 8 else 14), 0, context.dpPx(6))
        }

        subtitleView = TextView(context).apply {
            gravity = if (wide) Gravity.START else Gravity.CENTER_HORIZONTAL // in line with the dial and buttons
            text = context.getString(R.string.carlink_home_ready_body)
            setTextColor(palette.textSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compactHeight) 13f else 15f)
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, 0, 0, context.dpPx(if (compactHeight) 12 else 20))
        }

        primaryButton = TextView(context).apply {
            text = context.getString(R.string.carlink_home_connect)
            setTextColor(palette.onPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compactHeight) 14f else 16f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = ionPillDrawable(context, palette)
            val hPad = context.dpPx(if (compactHeight) 28 else 40)
            val vPad = context.dpPx(if (compactHeight) 10 else 14)
            setPadding(hPad, vPad, hPad, vPad)
            isClickable = true
            isFocusable = true
            setOnClickListener { callbacks.onPrimaryConnect() }
        }

        secondaryButton = TextView(context).apply {
            text = context.getString(R.string.connect_with_usb)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compactHeight) 13f else 14f)
            gravity = Gravity.CENTER
            background = glassCardDrawable(context, palette, radiusDp = 999f)
            val hPad = context.dpPx(if (compactHeight) 18 else 24)
            val vPad = context.dpPx(if (compactHeight) 10 else 14)
            setPadding(hPad, vPad, hPad, vPad)
            minHeight = context.dpPx(48)
            isClickable = true
            isFocusable = true
            setOnClickListener { callbacks.onUsbConnect() }
        }

        selfButton = TextView(context).apply {
            text = context.getString(R.string.carlink_home_aa_on_screen)
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compactHeight) 13f else 14f)
            gravity = Gravity.CENTER
            background = glassCardDrawable(context, palette, radiusDp = 999f)
            val hPad = context.dpPx(if (compactHeight) 18 else 24)
            val vPad = context.dpPx(if (compactHeight) 8 else 12)
            setPadding(hPad, vPad, hPad, vPad)
            minHeight = context.dpPx(48)
            isClickable = true
            isFocusable = true
            visibility = View.GONE
            setOnClickListener { callbacks.onStartSelf() }
        }
        setButtonIcon(selfButton, palette.textPrimary, R.drawable.carlink_ic_android)

        val ctaRow = ButtonRow(context, context.dpPx(12), if (wide) Gravity.START else Gravity.CENTER_HORIZONTAL).apply {
            addView(primaryButton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(secondaryButton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        val textCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (wide) Gravity.CENTER_VERTICAL or Gravity.START else Gravity.CENTER_HORIZONTAL
            addView(eyebrowPill, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(headlineView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(subtitleView, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(ctaRow, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(selfButton, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dpPx(if (compactHeight) 8 else 12)
            })
        }

        val dialHolder = FrameLayout(context).apply {
            addView(dialView, LayoutParams(dialPx, dialPx, Gravity.CENTER))
        }

        val heroContainer = LinearLayout(context).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            if (wide) {
                // Modern landscape: the dial is on the right in every language; the text keeps its own direction.
                textCol.layoutDirection = resources.configuration.layoutDirection
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.56f))
                addView(View(context), LinearLayout.LayoutParams(context.dpPx(16), 1))
                addView(dialHolder, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.44f))
            } else {
                addView(dialHolder, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(View(context), LinearLayout.LayoutParams(1, context.dpPx(14)))
                addView(textCol, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        }

        rootCol.addView(heroContainer, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = context.dpPx(if (compactHeight) 4 else 12)
            bottomMargin = context.dpPx(if (compactHeight) 8 else 16)
        })

        // 3. Bottom 3-cell glass dock: Phone | Network | USB Boxes (AutoKit & AI Box)
        val dock = LinearLayout(context).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            background = glassCardDrawable(context, palette, radiusDp = 20f)
            val padV = context.dpPx(if (compactHeight) 8 else 14)
            val padH = context.dpPx(8)
            setPadding(padH, padV, padH, padV)
        }

        // Dock order follows the modern home: Bluetooth | Network | Phone.
        val (btCell, btVal) = buildDockCell(
            title = context.getString(R.string.carlink_home_chip_bluetooth),
            value = context.getString(R.string.carlink_home_bt_chip_off),
            compact = compactHeight,
            icon = R.drawable.carlink_ic_bluetooth,
            onClick = { callbacks.onOpenBluetooth() },
        )
        bluetoothCellValue = btVal
        bluetoothIcon = btCell.getChildAt(0) as ImageView

        val (networkCell, netVal) = buildDockCell(
            title = context.getString(R.string.carlink_home_chip_network),
            value = "Wi-Fi Direct",
            compact = compactHeight,
            icon = R.drawable.carlink_ic_p2p,
            onClick = { callbacks.onOpenNetwork() },
        )
        networkCellValue = netVal
        networkIcon = networkCell.getChildAt(0) as ImageView

        boxDot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.success)
            }
            visibility = View.GONE
        }
        val (phoneCell, phoneVal) = buildDockCell(
            title = context.getString(R.string.carlink_home_chip_phone),
            value = context.getString(R.string.carlink_home_no_phones),
            compact = compactHeight,
            icon = R.drawable.carlink_ic_smartphone,
            dot = boxDot,
            onClick = { callbacks.onSelectPhoneOrMode() },
        )
        phoneCellValue = phoneVal

        for ((i, cell) in listOf(btCell, networkCell, phoneCell).withIndex()) {
            if (wide) {
                if (i > 0) dock.addView(dockDivider(compactHeight))
                dock.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            } else {
                // Three across leave no room for a value on a phone held upright: one under the other.
                if (i > 0) dock.addView(View(context).apply { setBackgroundColor(palette.hairline) },
                    LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxOf(1, context.dpPx(1))).apply {
                        topMargin = context.dpPx(6)
                        bottomMargin = context.dpPx(6)
                    })
                dock.addView(cell, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }
        }

        rootCol.addView(dock, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        // Fills the screen, and scrolls where a low screen or a large font needs more than it has.
        addView(ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(rootCol, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        keepClearOfSystemBars()
    }

    fun render(state: State) {
        val attempt = state.attempt
        val running = state.connected || state.connecting
        offersPairing = !running && attempt == null && state.phoneName == null && !state.engineChosen
        // Same order as modern CarLink's Home modes: permissions, then Bluetooth off, then a plugged-in box.
        val idle = !running && !state.waitingForPhone && attempt == null
        mainAction = when {
            !idle -> MainAction.SESSION
            state.permissionsNeeded -> MainAction.PERMISSION
            state.bluetoothOn == false -> MainAction.BLUETOOTH_OFF
            state.boxAttachedName != null -> MainAction.BOX
            offersPairing -> MainAction.PAIR
            else -> MainAction.CONNECT
        }
        val accentColor = when {
            state.connected -> palette.success
            attempt?.problem != null -> palette.error
            attempt?.notAnswering == true -> palette.warning
            else -> palette.primary
        }
        (eyebrowDot.background as? GradientDrawable)?.setColor(accentColor)
        eyebrowText.text = when {
            state.connected -> context.getString(R.string.carlink_home_eyebrow_connected)
            mainAction == MainAction.PERMISSION -> context.getString(R.string.carlink_home_eyebrow_setup)
            mainAction == MainAction.BLUETOOTH_OFF -> context.getString(R.string.carlink_home_eyebrow_problem)
            attempt?.problem != null -> context.getString(R.string.carlink_home_eyebrow_problem)
            attempt?.notAnswering == true -> context.getString(R.string.carlink_home_eyebrow_not_answering)
            state.connecting || state.waitingForPhone -> context.getString(R.string.carlink_home_eyebrow_connecting)
            else -> context.getString(R.string.carlink_home_eyebrow_ready)
        }
        headlineView.text = when {
            state.title != null && !idle -> state.title
            mainAction == MainAction.PERMISSION -> context.getString(R.string.carlink_home_permission_title)
            mainAction == MainAction.BLUETOOTH_OFF -> context.getString(R.string.carlink_home_bt_off_title)
            mainAction == MainAction.BOX -> context.getString(if (AutoKitLink.pairAgain) R.string.carlink_box_pair_again_title else R.string.carlink_box_ready_title)
            state.connected -> context.getString(R.string.carlink_home_connected_title, state.engineLabel)
            attempt?.problem != null && attempt.action != null -> context.getString(R.string.carlink_home_error_engine_title)
            attempt?.notAnswering == true && attempt.problem == null -> context.getString(
                if (attempt.wireless && attempt.iphone) R.string.carlink_home_not_answering_title_iphone else R.string.carlink_home_not_answering_title)
            state.connecting || state.waitingForPhone -> context.getString(R.string.carlink_home_connecting_title, state.engineLabel)
            state.phoneName != null -> context.getString(R.string.carlink_home_ready_phone_title, state.phoneName)
            else -> context.getString(R.string.carlink_home_ready_title)
        }
        subtitleView.maxLines = if (attempt == null) 4 else 12 // the advice must be readable to its end; the screen scrolls
        subtitleView.text = when {
            state.body != null && !idle -> state.body
            attempt != null -> attemptText(state, attempt)
            mainAction == MainAction.PERMISSION -> context.getString(R.string.carlink_home_permission_body)
            mainAction == MainAction.BLUETOOTH_OFF -> context.getString(R.string.carlink_home_bt_off_body)
            mainAction == MainAction.BOX -> context.getString(if (AutoKitLink.pairAgain) R.string.carlink_box_pair_again_body else R.string.carlink_box_ready_body, state.boxAttachedName)
            state.connected -> listOfNotNull(state.phoneName, state.networkLabel).joinToString(" · ")
            state.waitingForPhone -> context.getString(R.string.carlink_home_connecting_connect_bluetooth,
                context.getString(R.string.carlink_home_error_pairing_lost_phone))
            state.connecting -> context.getString(R.string.carlink_home_connecting_body,
                state.phoneName ?: context.getString(R.string.carlink_home_error_pairing_lost_phone))
            state.phoneName != null -> context.getString(R.string.carlink_home_ready_phone_body, state.engineLabel, state.networkLabel)
            state.engineChosen -> state.engineLabel + " · " + state.networkLabel
            else -> context.getString(R.string.carlink_home_ready_body)
        }
        // Nothing to return to yet: only Cancel, as in modern CarLink.
        primaryButton.visibility = if (state.waitingForPhone || attempt != null && attempt.action == null) View.GONE else View.VISIBLE
        primaryButton.text = when (mainAction) {
            MainAction.PERMISSION -> context.getString(R.string.carlink_home_permission_action)
            MainAction.BLUETOOTH_OFF -> context.getString(R.string.carlink_home_bt_off_action)
            MainAction.BOX -> context.getString(R.string.carlink_box_connect)
            MainAction.PAIR -> context.getString(R.string.carlink_home_pair_action)
            MainAction.CONNECT -> context.getString(R.string.carlink_home_connect)
            MainAction.SESSION -> if (attempt != null) attempt.action else context.getString(R.string.carlink_home_return, state.engineLabel)
        }
        setButtonIcon(primaryButton, palette.onPrimary, when (mainAction) {
            MainAction.PERMISSION -> R.drawable.carlink_ic_check
            MainAction.BLUETOOTH_OFF, MainAction.PAIR -> R.drawable.carlink_ic_bluetooth
            MainAction.BOX -> R.drawable.carlink_ic_box
            MainAction.CONNECT -> R.drawable.carlink_ic_link
            MainAction.SESSION -> if (attempt != null) R.drawable.carlink_ic_refresh else R.drawable.carlink_ic_play_arrow_filled
        })
        // Modern CarLink has one button here; a cable normally starts by itself.
        selfButton.visibility = if (state.offersSelf && mainAction != MainAction.BOX) View.VISIBLE else View.GONE
        secondaryButton.visibility = if (running || state.waitingForPhone || state.phoneOnCable) View.VISIBLE else View.GONE
        setButtonIcon(secondaryButton, palette.textPrimary, when {
            state.connected -> R.drawable.carlink_ic_link_off
            state.connecting || state.waitingForPhone -> R.drawable.carlink_ic_close
            else -> R.drawable.carlink_ic_usb
        })
        secondaryButton.text = context.getString(when {
            state.connected -> R.string.carlink_home_disconnect
            state.connecting || state.waitingForPhone -> R.string.carlink_home_cancel
            else -> R.string.connect_with_usb
        })
        networkCellValue.text = state.networkLabel
        if (shownNetworkIcon != state.networkIcon) {
            shownNetworkIcon = state.networkIcon
            networkIcon.setImageDrawable(context.carLinkIconDrawable(state.networkIcon, palette.primary))
        }
        boxDot.visibility = if (state.boxAttachedName != null || state.connected) View.VISIBLE else View.GONE
        phoneCellValue.text = state.phoneName ?: state.boxAttachedName
            ?: (if (state.engineChosen) state.engineLabel else null) ?: context.getString(R.string.carlink_home_no_phones)
        // The tile turns green while Bluetooth is on, as in modern CarLink.
        bluetoothIcon.setColorFilter(if (state.bluetoothOn == true) palette.success else palette.primary, PorterDuff.Mode.SRC_IN)
        bluetoothCellValue.text = context.getString(when (state.bluetoothOn) {
            true -> R.string.carlink_home_bt_chip_on
            false -> R.string.carlink_home_bt_chip_off
            null -> R.string.carlink_home_bt_chip_unsupported
        })
        followLanguageDirection()
        dialView.reading = LinkDialView.Reading(
            color = accentColor,
            progress = if (state.connected || attempt?.problem != null) 1f else state.dialProgress,
            segments = if ((state.connecting || state.waitingForPhone) && attempt?.problem == null) 4 else 0,
            active = attempt?.step ?: if (state.connecting) 1 else if (state.waitingForPhone) 0 else -1,
            dimmed = attempt?.problem != null,
            armed = !state.connected && !state.connecting && !state.waitingForPhone,
            label = if (attempt == null || attempt.problem != null) state.engineLabel else context.getString((if (attempt.box) BOX_STEP_NAMES else STEP_NAMES)[attempt.step]),
            still = state.still || attempt?.notAnswering == true,
        )
    }

    private fun attemptText(state: State, attempt: Attempt): CharSequence {
        val phone = state.phoneName ?: context.getString(R.string.carlink_home_error_pairing_lost_phone)
        val main = attempt.problem ?: attempt.message ?: context.getString(when {
            !attempt.notAnswering -> R.string.carlink_home_connecting_body
            attempt.wireless && !attempt.iphone -> R.string.carlink_home_not_answering_body_android
            attempt.wireless -> R.string.carlink_home_not_answering_body_iphone
            else -> R.string.carlink_home_not_answering_body_usb
        }, phone)
        // "Not answering" already says what the hint would.
        return listOfNotNull(main, attempt.hint.takeIf { !attempt.notAnswering }, attempt.technical)
            .filter { it.isNotBlank() }.joinToString("\n\n")
    }

    private fun setButtonIcon(button: TextView, color: Int, icon: Int) {
        if (button.tag == icon) return
        button.tag = icon
        val size = context.dpPx(20)
        val drawable = context.carLinkIconDrawable(icon, color)?.apply { setBounds(0, 0, size, size) }
        button.setCompoundDrawablesRelative(drawable, null, null, null)
        button.compoundDrawablePadding = context.dpPx(8)
    }

    private fun buildDockCell(
        title: String,
        value: String,
        compact: Boolean,
        icon: Int,
        dot: View? = null,
        onClick: () -> Unit,
    ): Pair<LinearLayout, TextView> {
        // Modern status cell: icon tile, then label and value, then a chevron.
        val cell = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val h = context.dpPx(if (compact) 6 else 10)
            setPadding(h, context.dpPx(2), h, context.dpPx(2))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val tile = context.dpPx(if (compact) 30 else 38)
        cell.addView(ImageView(context).apply {
            setImageDrawable(AppCompatResources.getDrawable(context, icon)?.mutate()?.apply {
                setColorFilter(palette.primary, android.graphics.PorterDuff.Mode.SRC_IN)
            })
            scaleType = ImageView.ScaleType.FIT_CENTER
            val p = context.dpPx(if (compact) 6 else 8)
            setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                cornerRadius = context.dpF(12f)
                setColor(palette.glassInner)
            }
        }, LinearLayout.LayoutParams(tile, tile).apply { marginEnd = context.dpPx(if (compact) 8 else 12) })
        val texts = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            val h = context.dpPx(4)
            setPadding(h, context.dpPx(2), h, context.dpPx(2))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(context).apply {
            text = title
            setTextColor(palette.textTertiary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 11f else 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
        }
        titleRow.addView(titleTv)
        if (dot != null) {
            val dp6 = context.dpPx(6)
            titleRow.addView(View(context), LinearLayout.LayoutParams(context.dpPx(6), 1))
            titleRow.addView(dot, LinearLayout.LayoutParams(dp6, dp6))
        }
        val valTv = TextView(context).apply {
            text = value
            setTextColor(palette.textPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 13f else 15f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(0, context.dpPx(2), 0, 0)
        }
        texts.addView(titleRow)
        texts.addView(valTv)
        cell.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val chev = context.dpPx(if (compact) 14 else 18)
        cell.addView(ImageView(context).apply {
            setImageDrawable(AppCompatResources.getDrawable(context, R.drawable.carlink_ic_chevron_right)?.mutate()?.apply {
                setColorFilter(palette.textTertiary, android.graphics.PorterDuff.Mode.SRC_IN)
            })
            if (resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) scaleX = -1f
        }, LinearLayout.LayoutParams(chev, chev))
        return cell to valTv
    }

    private fun dockDivider(compact: Boolean): View = View(context).apply {
        setBackgroundColor(palette.hairline)
        layoutParams = LinearLayout.LayoutParams(maxOf(1, context.dpPx(1)), context.dpPx(if (compact) 28 else 36))
    }

    private companion object {
        val STEP_NAMES = listOf(R.string.carlink_home_step_reaching, R.string.carlink_home_step_answered,
            R.string.carlink_home_step_linking, R.string.carlink_home_step_picture)
        val BOX_STEP_NAMES = listOf(R.string.carlink_box_step_reaching, R.string.carlink_box_step_answered,
            R.string.carlink_home_step_linking, R.string.carlink_home_step_picture)
    }

    private class GearIconView(context: Context, color: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = min(width, height) * 0.32f
            paint.strokeWidth = context.dpF(1.8f)
            canvas.drawCircle(cx, cy, r * 0.52f, paint)
            canvas.drawCircle(cx, cy, r, paint)
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val dx = kotlin.math.cos(a).toFloat()
                val dy = kotlin.math.sin(a).toFloat()
                canvas.drawLine(cx + dx * r * 1.05f, cy + dy * r * 1.05f, cx + dx * r * 1.38f, cy + dy * r * 1.38f, paint)
            }
        }
    }
}
