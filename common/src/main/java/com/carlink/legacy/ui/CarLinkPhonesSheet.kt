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
import com.carlink.legacy.connection.PhoneLink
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
            val kind = when {
                iphone != null -> PhoneKind.IPHONE
                android != null -> PhoneKind.ANDROID
                else -> PhoneLink.kindOf(c, device) ?: continue
            }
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

/** Home's phone sheet, laid out like modern CarLink's: one group of rows split by hairlines, a delete button on each phone. */
internal fun phonesSheet(
    c: Context,
    phones: List<SavedPhone>,
    onPhone: (SavedPhone) -> Unit,
    onForget: (SavedPhone) -> Unit,
    onAdd: () -> Unit,
): CarLinkSheet {
    val palette = CarLinkPalette.of(c)
    val sheet = CarLinkSheet(c, c.getString(R.string.carlink_home_phones_title), c.getString(R.string.carlink_home_phones_hint))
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
