package com.carlink.legacy.ui

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.mirroring.PhoneKind

enum class SetupStep { WELCOME, PERMISSIONS, NETWORK, CAR, SIZE, PAIR, DONE }

/** How an item is allowed: Android's own question, or a system screen of its own. */
enum class SetupGrant { RUNTIME, OVERLAY, BATTERY, VPN }

enum class SetupItem(val icon: Int, val title: Int, val detail: Int, val grant: SetupGrant, val note: Int? = null) {
    BLUETOOTH(R.drawable.carlink_ic_bluetooth, R.string.carlink_setup_perm_bluetooth, R.string.carlink_setup_perm_bluetooth_detail, SetupGrant.RUNTIME),
    NEARBY_WIFI(R.drawable.carlink_ic_p2p, R.string.carlink_setup_perm_wifi, R.string.carlink_setup_perm_wifi_detail, SetupGrant.RUNTIME),
    LOCATION(R.drawable.carlink_ic_location_on, R.string.carlink_setup_perm_location, R.string.carlink_setup_perm_location_detail, SetupGrant.RUNTIME),
    MICROPHONE(R.drawable.carlink_ic_mic, R.string.carlink_setup_perm_microphone, R.string.carlink_setup_perm_microphone_detail, SetupGrant.RUNTIME),
    NOTIFICATIONS(R.drawable.carlink_ic_notifications, R.string.carlink_setup_perm_notifications, R.string.carlink_setup_perm_notifications_detail, SetupGrant.RUNTIME),
    OVERLAY(R.drawable.carlink_ic_layers, R.string.carlink_setup_perm_overlay, R.string.carlink_setup_perm_overlay_detail, SetupGrant.OVERLAY, R.string.carlink_setup_permission_recommended),
    VPN(R.drawable.carlink_ic_cable, R.string.carlink_setup_perm_vpn, R.string.carlink_setup_perm_vpn_detail, SetupGrant.VPN, R.string.carlink_setup_permission_recommended),
    BATTERY(R.drawable.carlink_ic_battery_charging_full, R.string.carlink_setup_perm_battery, R.string.carlink_setup_perm_battery_detail, SetupGrant.BATTERY, R.string.carlink_setup_permission_optional),
}

data class SetupPermission(val item: SetupItem, val names: List<String>, val granted: Boolean)
data class SetupPhone(val address: String, val name: String, val kind: PhoneKind?)

data class SetupState(
    val step: SetupStep = SetupStep.WELCOME,
    val permissions: List<SetupPermission> = emptyList(),
    val brand: String = LegacySettingsPrefs.BRAND_CHANGAN,
    val size: String = LegacySettingsPrefs.SIZE_MEDIUM,
    val hotspot: String? = null,
    val sameWifi: String? = null,
    val bluetoothOn: Boolean = true,
    /** This screen's Bluetooth name, which the driver looks for on the phone. */
    val carName: String? = null,
    val visible: Boolean = false,
    /** A phone is pairing now; empty when it gave no name. */
    val pairing: String? = null,
    val known: List<SetupPhone> = emptyList(),
    val cable: Boolean = false,
    val phoneName: String? = null,
)

/**
 * The first-time setup of official CarLink Box, step by step, with Android Views: welcome, everything to
 * allow, the networks, the car, the size, pairing a phone, done. It only draws; [CarLinkSetup] decides.
 */
class CarLinkSetupLayout(context: Context, private val palette: CarLinkPalette, private val callbacks: Callbacks) : FrameLayout(context) {
    interface Callbacks {
        fun next()
        fun back()
        fun exit()
        fun allowAll()
        fun allow(item: SetupItem)
        fun editNetwork(sameWifi: Boolean)
        fun brand(brand: String)
        fun size(size: String)
        fun turnOnBluetooth()
        fun makeVisible()
        fun cable(on: Boolean)
        fun connect(phone: SetupPhone)
    }

    private val widthDp = resources.displayMetrics.let { it.widthPixels / it.density }
    private val heightDp = resources.displayMetrics.let { it.heightPixels / it.density }
    private val wide = widthDp > heightDp && widthDp >= 720f
    private val low = heightDp <= 520f
    private val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var shown: SetupState? = null
    private var panes = emptyList<ScrollView>()

    init {
        textDirection = View.TEXT_DIRECTION_LOCALE
        background = CarLinkAtmosphereDrawable(palette = palette,
            lightBiasX = if (resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) 0.28f else 0.72f,
            lightBiasY = 0.4f, plain = LegacySettingsPrefs.liteRendering(context))
        val h = dp(if (widthDp < 400) 16 else if (low) 20 else 32)
        column.setPadding(h, dp(if (low) 10 else 18), h, dp(if (low) 10 else 18))
        addView(column, LayoutParams(-1, -1))
        keepClearOfSystemBars()
    }

    fun render(state: SetupState) {
        if (state == shown) return
        // Something changed on the same page: it stays where the driver scrolled it.
        val scrolled = if (shown?.step == state.step) panes.map { it.scrollY } else emptyList()
        shown = state
        column.removeAllViews()
        column.addView(topBar(state.step), LinearLayout.LayoutParams(-1, -2))
        if (wide) {
            val left = pane { words(it, state) }
            val right = pane { panel(it, state) }
            panes = listOf(left, right)
            column.addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(left, LinearLayout.LayoutParams(0, -1, 0.46f).apply { marginEnd = dp(28) })
                addView(right, LinearLayout.LayoutParams(0, -1, 0.54f))
            }, LinearLayout.LayoutParams(-1, 0, 1f))
        } else {
            val one = pane { words(it, state); gap(it, 18); panel(it, state) }
            panes = listOf(one)
            column.addView(one, LinearLayout.LayoutParams(-1, 0, 1f))
        }
        column.addView(bottomBar(state), LinearLayout.LayoutParams(-1, -2))
        followLanguageDirection()
        val now = panes
        if (scrolled.size == now.size) post { now.forEachIndexed { i, p -> p.scrollTo(0, scrolled[i]) } }
    }

    private fun dp(v: Int) = context.dpPx(v)
    private fun s(id: Int, vararg args: Any) = context.getString(id, *args)

    private fun pane(fill: (LinearLayout) -> Unit) = ScrollView(context).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
            fill(this)
        }, LayoutParams(-1, -2))
    }

    private fun gap(to: LinearLayout, height: Int) = to.addView(View(context), LinearLayout.LayoutParams(1, dp(height)))

    private fun text(value: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        text = value
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
    }

    private fun topBar(step: SetupStep) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_carplay) }, LinearLayout.LayoutParams(dp(30), dp(30)))
        if (widthDp >= 560) addView(text(s(R.string.carlink_setup_title), 16f, palette.textPrimary, true).apply { setPadding(dp(12), 0, dp(12), 0) },
            LinearLayout.LayoutParams(0, -2, 1f))
        else addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        val count = SetupStep.values().size
        val label = s(R.string.carlink_setup_step_of, step.ordinal + 1, count)
        if (widthDp >= 560) addView(text(label, 13f, palette.textSecondary).apply { setPadding(dp(8), 0, dp(12), 0) })
        addView(LinearLayout(context).apply {
            contentDescription = label
            for (i in 0 until count) addView(View(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = context.dpF(99f)
                    setColor(if (i < step.ordinal) palette.success else if (i == step.ordinal) palette.primary else withAlpha(palette.textTertiary, 0.4f))
                }
            }, LinearLayout.LayoutParams(dp(if (widthDp >= 560) 24 else 14), dp(5)).apply { marginEnd = dp(5) })
        })
        addView(FrameLayout(context).apply {
            background = glassCircleDrawable(context, palette)
            contentDescription = s(R.string.carlink_setup_close)
            isClickable = true
            isFocusable = true
            setOnClickListener { callbacks.exit() }
            addView(context.carLinkIcon(R.drawable.carlink_ic_close, palette.textPrimary), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(12) })
    }

    private fun button(title: Int, icon: Int, main: Boolean, onClick: () -> Unit) = TextView(context).apply {
        text = s(title)
        gravity = Gravity.CENTER
        val color = if (main) palette.onPrimary else palette.textPrimary
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, if (low) 14f else 16f)
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        background = if (main) ionPillDrawable(context, palette) else glassCardDrawable(context, palette, radiusDp = 999f)
        setPadding(dp(if (low) 18 else 26), dp(10), dp(if (low) 18 else 26), dp(10))
        minHeight = dp(48)
        val size = dp(20)
        setCompoundDrawablesRelative(context.carLinkIconDrawable(icon, color)?.apply { setBounds(0, 0, size, size) }, null, null, null)
        compoundDrawablePadding = dp(8)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun row(vararg views: View) = ButtonRow(context, dp(12), Gravity.START).apply {
        for (v in views) addView(v, LinearLayout.LayoutParams(-2, -2))
    }

    private fun bottomBar(state: SetupState) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(8), 0, 0)
        if (state.step != SetupStep.WELCOME && state.step != SetupStep.DONE)
            addView(button(R.string.carlink_setup_back, R.drawable.carlink_ic_arrow_back, false, callbacks::back))
        addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        val forward = R.drawable.carlink_ic_arrow_forward
        addView(when (state.step) {
            SetupStep.WELCOME -> button(R.string.carlink_setup_welcome_start, forward, true, callbacks::next)
            // One lit button: while something needed is missing, "Allow all" is the lit one.
            SetupStep.PERMISSIONS -> button(R.string.carlink_setup_continue, forward, needed(state) == 0, callbacks::next)
            SetupStep.PAIR -> button(R.string.carlink_setup_pair_skip, forward, false, callbacks::next)
            SetupStep.DONE -> button(R.string.carlink_setup_done_action, R.drawable.carlink_ic_home, true, callbacks::exit)
            else -> button(R.string.carlink_setup_continue, forward, true, callbacks::next)
        })
    }

    private fun needed(state: SetupState) = state.permissions.count { !it.granted && it.item != SetupItem.BATTERY }

    private fun words(to: LinearLayout, state: SetupState) {
        val (eyebrow, title, body) = when (state.step) {
            SetupStep.WELCOME -> Triple(s(R.string.carlink_setup_welcome_eyebrow), s(R.string.carlink_setup_welcome_title), s(R.string.carlink_setup_welcome_body))
            SetupStep.PERMISSIONS -> Triple(s(R.string.carlink_setup_permissions_eyebrow), s(R.string.carlink_setup_permissions_title), s(R.string.carlink_setup_permissions_body))
            SetupStep.NETWORK -> Triple(s(R.string.carlink_setup_network_eyebrow), s(R.string.carlink_setup_network_title), s(R.string.carlink_setup_network_body))
            SetupStep.CAR -> Triple(s(R.string.carlink_setup_car_eyebrow), s(R.string.carlink_setup_car_title), s(R.string.carlink_setup_car_body))
            SetupStep.SIZE -> Triple(s(R.string.carlink_setup_size_eyebrow), s(R.string.carlink_setup_size_title), s(R.string.carlink_setup_size_body))
            SetupStep.PAIR -> {
                val eyebrow = s(R.string.carlink_setup_pair_eyebrow)
                when {
                    state.cable -> Triple(eyebrow, s(R.string.carlink_setup_pair_cable_title), s(R.string.carlink_setup_pair_cable_body))
                    !state.bluetoothOn -> Triple(eyebrow, s(R.string.carlink_setup_pair_bt_off_title), s(R.string.carlink_setup_pair_bt_off_body))
                    state.pairing != null -> Triple(eyebrow, if (state.pairing.isEmpty()) s(R.string.carlink_setup_pair_pairing_title_unnamed)
                        else s(R.string.carlink_setup_pair_pairing_title, state.pairing), s(R.string.carlink_setup_pair_pairing_body))
                    else -> Triple(eyebrow, state.carName?.let { s(R.string.carlink_setup_pair_waiting_title, it) }
                        ?: s(R.string.carlink_setup_pair_waiting_title_unnamed), s(R.string.carlink_setup_pair_waiting_body))
                }
            }
            SetupStep.DONE -> Triple(s(R.string.carlink_setup_done_eyebrow), s(R.string.carlink_setup_done_title),
                state.phoneName?.let { s(R.string.carlink_setup_done_body_phone, it) } ?: s(R.string.carlink_setup_done_body_none))
        }
        to.addView(text(eyebrow, 13f, if (state.step == SetupStep.DONE) palette.success else palette.primary, true))
        to.addView(text(title, if (low) 22f else 30f, palette.textPrimary, true).apply { setPadding(0, dp(if (low) 6 else 14), 0, dp(8)) })
        to.addView(text(body, if (low) 14f else 16f, palette.textSecondary))
        if (state.step == SetupStep.PERMISSIONS) {
            gap(to, if (low) 10 else 20)
            val missing = state.permissions.count { !it.granted }
            to.addView(text(if (needed(state) == 0) s(R.string.carlink_setup_permissions_done) else s(R.string.carlink_setup_permissions_missing, missing),
                15f, if (needed(state) == 0) palette.success else palette.warning, true))
            if (missing > 0) {
                gap(to, 10)
                to.addView(row(button(R.string.carlink_setup_permissions_all, R.drawable.carlink_ic_check, needed(state) > 0, callbacks::allowAll)))
            }
        }
        if (state.step == SetupStep.PAIR) {
            gap(to, if (low) 10 else 20)
            val other = if (state.cable) button(R.string.carlink_setup_pair_wireless, R.drawable.carlink_ic_bluetooth, false) { callbacks.cable(false) }
                else button(R.string.carlink_setup_pair_cable, R.drawable.carlink_ic_usb, false) { callbacks.cable(true) }
            to.addView(if (!state.cable && !state.bluetoothOn)
                row(button(R.string.carlink_setup_pair_bt_on, R.drawable.carlink_ic_bluetooth, true, callbacks::turnOnBluetooth), other) else row(other))
        }
    }

    private fun card() = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = glassCardDrawable(context, palette, radiusDp = 20f)
        setPadding(dp(16), dp(6), dp(16), dp(6))
    }

    /** One line: icon, title, what it is for, and its state or button at the end. */
    private fun line(card: LinearLayout, icon: Int, title: String, detail: String?, end: String? = null, endColor: Int = palette.primary,
                     selected: Boolean = false, onClick: (() -> Unit)? = null) {
        if (card.childCount > 0) card.addView(View(context).apply { setBackgroundColor(palette.hairline) }, LinearLayout.LayoutParams(-1, maxOf(1, dp(1))))
        card.addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            minimumHeight = dp(56)
            addView(context.carLinkIcon(icon, if (selected) palette.primary else palette.textSecondary), LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(14) })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, 16f, palette.textPrimary, true))
                if (!detail.isNullOrEmpty()) addView(text(detail, 13f, palette.textSecondary).apply { setPadding(0, dp(2), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (end != null) addView(text(end, 13f, endColor, true).apply { setPadding(dp(12), 0, 0, 0) })
            if (selected) addView(context.carLinkIcon(R.drawable.carlink_ic_check_circle_filled, palette.primary), LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(12) })
            if (onClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun panel(to: LinearLayout, state: SetupState) {
        val card = card()
        when (state.step) {
            SetupStep.WELCOME -> {
                line(card, R.drawable.carlink_ic_lock, s(R.string.carlink_setup_plan_access), s(R.string.carlink_setup_plan_access_detail))
                line(card, R.drawable.carlink_ic_directions_car, s(R.string.carlink_setup_plan_car), s(R.string.carlink_setup_plan_car_detail))
                line(card, R.drawable.carlink_ic_smartphone, s(R.string.carlink_setup_plan_pair), s(R.string.carlink_setup_plan_pair_detail))
            }
            SetupStep.PERMISSIONS -> for (p in state.permissions) line(card, p.item.icon, s(p.item.title),
                listOfNotNull(p.item.note?.takeIf { !p.granted }?.let { s(it) }, s(p.item.detail)).joinToString(" · "),
                s(if (p.granted) R.string.carlink_setup_permission_allowed else R.string.carlink_setup_permission_allow),
                if (p.granted) palette.success else palette.primary) { if (!p.granted) callbacks.allow(p.item) }
            SetupStep.NETWORK -> {
                line(card, R.drawable.carlink_ic_wifi_tethering, s(R.string.carlink_setup_network_car_hotspot), s(R.string.carlink_setup_network_car_hotspot_hint),
                    state.hotspot?.let(::ltrValue) ?: s(R.string.carlink_settings_not_set), if (state.hotspot != null) palette.success else palette.primary) { callbacks.editNetwork(false) }
                line(card, R.drawable.carlink_ic_wifi, s(R.string.carlink_setup_network_same_wifi), s(R.string.carlink_setup_network_same_wifi_hint),
                    state.sameWifi?.let(::ltrValue) ?: s(R.string.carlink_settings_not_set), if (state.sameWifi != null) palette.success else palette.primary) { callbacks.editNetwork(true) }
            }
            SetupStep.CAR -> for ((brand, name) in BRANDS) line(card, R.drawable.carlink_ic_directions_car, name?.let { s(it) } ?: "BYD", null,
                selected = state.brand == brand) { callbacks.brand(brand) }
            SetupStep.SIZE -> for ((size, names) in SIZES) line(card, R.drawable.carlink_ic_aspect_ratio, s(names.first), s(names.second),
                selected = state.size == size) { callbacks.size(size) }
            SetupStep.PAIR -> {
                if (state.cable) line(card, R.drawable.carlink_ic_usb, s(R.string.carlink_setup_pair_cable_waiting), s(R.string.carlink_setup_pair_cable_prompts))
                else {
                    val on = state.bluetoothOn
                    line(card, if (on) R.drawable.carlink_ic_bluetooth_searching else R.drawable.carlink_ic_bluetooth_disabled,
                        state.carName ?: s(R.string.carlink_setup_pair_name_unknown), s(R.string.carlink_setup_pair_name_label))
                    if (on) line(card, R.drawable.carlink_ic_smartphone,
                        s(if (state.visible) R.string.carlink_setup_pair_visible else R.string.carlink_setup_pair_not_visible), null,
                        if (state.visible) null else s(R.string.carlink_setup_pair_make_visible)) { if (!state.visible) callbacks.makeVisible() }
                }
            }
            SetupStep.DONE -> {
                line(card, R.drawable.carlink_ic_smartphone, s(R.string.carlink_setup_done_phone), state.phoneName ?: s(R.string.carlink_setup_done_phone_none))
                line(card, R.drawable.carlink_ic_directions_car, s(R.string.carlink_setup_done_car), BRANDS.first { it.first == state.brand }.second?.let { s(it) } ?: "BYD")
                val missing = state.permissions.count { !it.granted }
                line(card, R.drawable.carlink_ic_lock, s(R.string.carlink_setup_done_access),
                    if (missing == 0) s(R.string.carlink_setup_done_access_all) else s(R.string.carlink_setup_done_access_missing, missing))
            }
        }
        to.addView(card, LinearLayout.LayoutParams(-1, -2))
        if (state.step == SetupStep.PAIR && !state.cable && state.known.isNotEmpty()) {
            gap(to, 14)
            to.addView(text(s(R.string.carlink_setup_pair_known), 13f, palette.textSecondary, true).apply { setPadding(dp(4), 0, dp(4), dp(8)) })
            val phones = card()
            for (phone in state.known) line(phones, when (phone.kind) {
                PhoneKind.IPHONE -> R.drawable.carlink_ic_phone_iphone
                PhoneKind.ANDROID -> R.drawable.carlink_ic_phone_android
                else -> R.drawable.carlink_ic_smartphone
            }, phone.name, null, s(R.string.carlink_home_connect)) { callbacks.connect(phone) }
            to.addView(phones, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private companion object {
        val BRANDS = listOf(
            LegacySettingsPrefs.BRAND_CHANGAN to R.string.carlink_settings_car_brand_changan,
            LegacySettingsPrefs.BRAND_BYD to null,
            LegacySettingsPrefs.BRAND_OTHER to R.string.carlink_legacy_brand_other,
        )
        val SIZES = listOf(
            LegacySettingsPrefs.SIZE_SMALL to (R.string.carlink_settings_size_small to R.string.carlink_settings_size_small_detail),
            LegacySettingsPrefs.SIZE_MEDIUM to (R.string.carlink_settings_size_medium to R.string.carlink_settings_size_medium_detail),
            LegacySettingsPrefs.SIZE_LARGE to (R.string.carlink_settings_size_large to R.string.carlink_settings_size_large_detail),
            LegacySettingsPrefs.SIZE_EXTRA_LARGE to (R.string.carlink_settings_size_extra_large to R.string.carlink_settings_size_extra_large_detail),
        )
    }
}
