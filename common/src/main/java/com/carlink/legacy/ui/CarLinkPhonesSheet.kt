package com.carlink.legacy.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.carlink.legacy.connection.LegacySessionSettings
import com.carlink.legacy.connection.LegacyWirelessPath
import com.carlink.legacy.connection.PhoneLink
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.DiPlayPreferences
import com.shilapi.xcertplay.compat.BluetoothCompat
import com.shilapi.xcertplay.host.R
import com.shilapi.xcertplay.isBluetoothDeviceConnected
import com.shilapi.xcertplay.mirroring.PhoneKind

/** One phone in Home's phone sheet. [address] is null for an Android phone remembered only by its name. */
internal class SavedPhone(
    val name: String,
    val kind: PhoneKind?,
    val address: String?,
    val connected: Boolean,
    val android: LegacySettingsPrefs.AndroidPhone? = null,
)

/**
 * The phones Home's phone sheet lists, as modern CarLink lists them: the phones paired with this
 * screen's Bluetooth that are phones, and the phones that connected here before. Connected ones come
 * first, then by name.
 */
internal object SavedPhones {
    @SuppressLint("MissingPermission")
    fun list(c: Context): List<SavedPhone> {
        val iphones = DiPlayPreferences.knownPhones(c)
        val androids = LegacySettingsPrefs.androidPhones(c)
        val bonded = runCatching { BluetoothCompat.getAdapter(c)?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        val out = ArrayList<SavedPhone>()
        val seen = HashSet<String>()
        for (device in bonded) {
            val address = runCatching { device.address }.getOrNull()?.uppercase() ?: continue
            val iphone = iphones.firstOrNull { it.address.equals(address, true) }
            val android = androids.firstOrNull { it.address.equals(address, true) }
            // A phone whose kind nothing shows is listed too, and asked about when it is tapped.
            val kind = PhoneLink.kindOf(c, device)
            if (kind == null && !PhoneLink.isPhone(device)) continue
            val name = iphone?.displayName() ?: android?.name ?: PhoneLink.nameOf(device) ?: address
            seen += address
            out += SavedPhone(name, kind, address, runCatching { c.isBluetoothDeviceConnected(device) }.getOrDefault(false),
                android ?: LegacySettingsPrefs.AndroidPhone(address, name).takeIf { kind == PhoneKind.ANDROID })
        }
        for (phone in iphones) {
            val address = phone.address.uppercase()
            if (seen.add(address)) out += SavedPhone(phone.displayName(), PhoneKind.IPHONE, address, false)
        }
        for (phone in androids) {
            val address = phone.address?.uppercase()
            if (address != null && !seen.add(address)) continue
            if (address == null && out.any { it.kind == PhoneKind.ANDROID && it.name == phone.name }) continue
            out += SavedPhone(phone.name ?: c.getString(R.string.carlink_home_kind_android), PhoneKind.ANDROID, address, false, phone)
        }
        return out.sortedWith(compareByDescending<SavedPhone> { it.connected }.thenBy { it.name.lowercase() })
    }
}

/**
 * How a phone in Home's phone sheet can connect now, as modern CarLink's phone sheet says it: the running
 * session's way for the phone that is connected, "Plugged in (USB)" for a phone of a kind that is on the
 * cable, and "Wireless" otherwise.
 */
internal enum class PhoneLinkLine { CONNECTED_CABLE, CONNECTED_WIRELESS, PLUGGED, WIRELESS }

internal object PhoneLinkLines {
    fun of(
        phone: SavedPhone,
        sessionKind: PhoneKind?,
        sessionPhoneName: String?,
        sessionUsb: Boolean,
        pluggedKinds: Set<PhoneKind>,
        /** Phones of the session's kind in the list: with no saved name, a lone one is the connected phone. */
        sameKindCount: Int = 1,
    ): PhoneLinkLine {
        val kind = phone.kind
        val current = sessionKind != null && kind == sessionKind && if (sessionPhoneName == null) sameKindCount == 1
            else sessionPhoneName.equals(phone.name, ignoreCase = true)
        // A wired session's own phone is the plugged-in one of its kind.
        val plugged = kind != null && kind in pluggedKinds && !(sessionKind != null && sessionUsb && kind == sessionKind)
        return when {
            current && sessionUsb -> PhoneLinkLine.CONNECTED_CABLE
            current -> PhoneLinkLine.CONNECTED_WIRELESS
            plugged -> PhoneLinkLine.PLUGGED
            else -> PhoneLinkLine.WIRELESS
        }
    }

    /** The engine of the session that runs now, or null when none does. */
    fun sessionKind(c: Context): PhoneKind? = when {
        com.shilapi.xcertplay.CarPlayBackgroundSession.active -> PhoneKind.IPHONE
        com.andrerinas.openheadunit.App.androidModeEnabled && runCatching {
            com.andrerinas.openheadunit.App.provide(c).commManager.connectionState.value is
                com.andrerinas.openheadunit.connection.CommManager.ConnectionState.TransportStarted
        }.getOrDefault(false) -> PhoneKind.ANDROID
        else -> null
    }

    fun pluggedKinds(c: Context): Set<PhoneKind> = listOf(PhoneKind.IPHONE, PhoneKind.ANDROID)
        .filter { com.carlink.legacy.connection.CarLinkConnector.attachedPhone(c, it) != null }.toSet()
}

/** Home's phone sheet, laid out like modern CarLink's: one group of rows split by hairlines, a delete button on each phone. */
internal fun phonesSheet(
    c: Context,
    phones: List<SavedPhone>,
    onPhone: (SavedPhone) -> Unit,
    onForget: (SavedPhone) -> Unit,
    onAdd: () -> Unit,
): CarLinkSheet {
    val palette = CarLinkPalette.of(c)
    val sessionKind = PhoneLinkLines.sessionKind(c)
    val sessionPhoneName = when (sessionKind) {
        PhoneKind.IPHONE -> if (DiPlayPreferences.phoneAddress(c) == null) null else DiPlayPreferences.phoneName(c)
        PhoneKind.ANDROID -> LegacySettingsPrefs.androidPhoneName(c)
        else -> null
    }
    val sessionUsb = sessionKind != null && !(if (sessionKind == PhoneKind.ANDROID) LegacySettingsPrefs.lastAndroidAutoWireless(c)
        else AirPlayPersistence.loadWirelessEnabled(c))
    val pluggedKinds = PhoneLinkLines.pluggedKinds(c)
    val sheet = CarLinkSheet(c, c.getString(R.string.carlink_home_phones_title), c.getString(R.string.carlink_home_phones_hint)).moderate()
    val group = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = glassCardDrawable(c, palette, radiusDp = 20f, fill = palette.glassInner)
    }
    fun divider() {
        if (group.childCount == 0) return
        group.addView(View(c).apply { setBackgroundColor(palette.hairline) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, c.dpPx(1))).apply {
                marginStart = c.dpPx(16 + 40 + 16)
                marginEnd = c.dpPx(16)
            })
    }
    fun tile(icon: Int, tint: Int) = FrameLayout(c).apply {
        background = GradientDrawable().apply {
            cornerRadius = c.dpF(12f)
            setColor(palette.glassInner)
        }
        addView(c.carLinkIcon(icon, tint), FrameLayout.LayoutParams(c.dpPx(22), c.dpPx(22), Gravity.CENTER))
    }
    fun text(value: String, size: Float, color: Int, bold: Boolean) = TextView(c).apply {
        this.text = value
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        if (bold) typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.START
    }
    for (phone in phones) {
        divider()
        val row = LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(c.dpPx(16), c.dpPx(10), c.dpPx(8), c.dpPx(10))
            minimumHeight = c.dpPx(64)
            isClickable = true
            isFocusable = true
            setOnClickListener { sheet.close(); onPhone(phone) }
        }
        val icon = when (phone.kind) {
            PhoneKind.IPHONE -> R.drawable.carlink_ic_phone_iphone
            PhoneKind.ANDROID -> R.drawable.carlink_ic_android
            else -> R.drawable.carlink_ic_smartphone
        }
        row.addView(tile(icon, if (phone.connected) palette.success else palette.textPrimary),
            LinearLayout.LayoutParams(c.dpPx(40), c.dpPx(40)).apply { marginEnd = c.dpPx(16) })
        val texts = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(phone.name, 16f, palette.textPrimary, true).apply { maxLines = 1 })
        texts.addView(text(when (phone.kind) {
            PhoneKind.IPHONE -> "CarPlay"
            PhoneKind.ANDROID -> "Android Auto"
            else -> c.getString(R.string.carlink_home_kind_title)
        }, 13f, palette.textSecondary, false))
        val line = PhoneLinkLines.of(phone, sessionKind, sessionPhoneName, sessionUsb, pluggedKinds,
            phones.count { it.kind == phone.kind })
        val path = LegacySessionSettings.startedPath(c)
        val pathName = c.getString(when (path) {
            LegacyWirelessPath.WIFI_DIRECT -> R.string.carlink_home_net_direct
            LegacyWirelessPath.CAR_HOTSPOT -> R.string.carlink_home_net_hotspot
            LegacyWirelessPath.SAME_WIFI -> R.string.carlink_settings_method_same_wifi
        })
        val (lineIcon, lineText, lineColor) = when (line) {
            PhoneLinkLine.CONNECTED_CABLE -> Triple(R.drawable.carlink_ic_usb, c.getString(R.string.carlink_transport_with_path,
                c.getString(R.string.carlink_home_eyebrow_connected), c.getString(R.string.carlink_transport_cable)), palette.success)
            PhoneLinkLine.CONNECTED_WIRELESS -> Triple(pathIcon(path), c.getString(R.string.carlink_transport_with_path,
                c.getString(R.string.carlink_home_eyebrow_connected),
                c.getString(R.string.carlink_transport_with_path, c.getString(R.string.carlink_transport_wireless), pathName)), palette.success)
            PhoneLinkLine.PLUGGED -> Triple(R.drawable.carlink_ic_usb, c.getString(R.string.carlink_transport_plugged_in), palette.primary)
            PhoneLinkLine.WIRELESS -> Triple(R.drawable.carlink_ic_wifi, c.getString(R.string.carlink_transport_wireless), palette.textSecondary)
        }
        texts.addView(LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, c.dpPx(2), 0, 0)
            addView(c.carLinkIcon(lineIcon, lineColor), LinearLayout.LayoutParams(c.dpPx(16), c.dpPx(16)).apply { marginEnd = c.dpPx(6) })
            addView(text(lineText, 13f, lineColor, false))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val forget = c.getString(R.string.carlink_home_forget_title, phone.name)
        row.addView(FrameLayout(c).apply {
            contentDescription = forget
            isClickable = true
            isFocusable = true
            setOnClickListener { sheet.close(); onForget(phone) }
            addView(c.carLinkIcon(R.drawable.carlink_ic_delete, palette.textSecondary),
                FrameLayout.LayoutParams(c.dpPx(22), c.dpPx(22), Gravity.CENTER))
        }, LinearLayout.LayoutParams(c.dpPx(48), c.dpPx(48)).apply { marginStart = c.dpPx(8) })
        group.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    divider()
    group.addView(LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(c.dpPx(16), c.dpPx(10), c.dpPx(16), c.dpPx(10))
        minimumHeight = c.dpPx(64)
        isClickable = true
        isFocusable = true
        contentDescription = c.getString(R.string.carlink_home_add_phone)
        setOnClickListener { sheet.close(); onAdd() }
        addView(tile(R.drawable.carlink_ic_add, palette.primary),
            LinearLayout.LayoutParams(c.dpPx(40), c.dpPx(40)).apply { marginEnd = c.dpPx(16) })
        addView(text(c.getString(R.string.carlink_home_add_phone), 16f, palette.primary, true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    sheet.content(group)
    return sheet
}

private fun pathIcon(path: LegacyWirelessPath) = when (path) {
    LegacyWirelessPath.WIFI_DIRECT -> R.drawable.carlink_ic_p2p
    LegacyWirelessPath.CAR_HOTSPOT -> R.drawable.carlink_ic_wifi_tethering
    LegacyWirelessPath.SAME_WIFI -> R.drawable.carlink_ic_wifi
}
