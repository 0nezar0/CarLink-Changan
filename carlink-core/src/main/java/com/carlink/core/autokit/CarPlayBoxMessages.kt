// Adapted from Open Headunit (AGPL-3.0), upstream commit 2b223f12fedef6498996c09b33b2d2bf1cc87739.
// See docs/AUTOKIT_TRIAL.md and docs/licenses/Open-Headunit-AGPL-3.0.txt.
package com.carlink.core.autokit

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Message types, builders and parsers for the box protocol. Every builder returns a whole frame. */
object CarPlayBoxMessages {

    const val VIEW_AREA_FILE = "/etc/RiddleBoxData/HU_VIEWAREA_INFO" // CarLink 10185
    const val SAFE_AREA_FILE = "/etc/RiddleBoxData/HU_SAFEAREA_INFO" // CarLink 10185
    const val TYPE_OPEN = 0x01
    const val TYPE_PLUGGED = 0x02
    const val TYPE_PHASE = 0x03
    const val TYPE_UNPLUGGED = 0x04
    const val TYPE_TOUCH = 0x05
    const val TYPE_VIDEO = 0x06
    const val TYPE_AUDIO = 0x07
    const val TYPE_COMMAND = 0x08
    /** The box's Bluetooth name, sent once after it starts: UTF-8, NUL-ended, 16 bytes at most. */
    const val TYPE_BOX_BT_NAME = 0x0D
    const val TYPE_MULTI_TOUCH = 0x17
    /** CarLink 10182: the CarPlay logo the box shows (the maker's app sends 1, the box's own). */
    const val TYPE_CARPLAY_LOGO = 0x09
    /** CarLink 10182: the car maker's id and a second value, both 0 in the maker's app by default. */
    const val TYPE_MANUFACTURER_INFO = 0x14
    const val TYPE_BOX_SETTINGS = 0x19
    const val TYPE_SEND_FILE = 0x99
    const val TYPE_HEARTBEAT = 0xAA
    const val TYPE_SOFTWARE_VERSION = 0xCC
    /** CarLink 10191: HUDComand_A_Reboot (CPC200-CCPA usb_protocol, binary verified): the box saves its log and restarts, no payload. */
    const val TYPE_BOX_REBOOT = 0xCD

    const val CMD_WIFI_CONNECT = 1002
    const val CMD_MIC_CAR = 7
    const val CMD_KEYFRAME = 12
    /** Audio over USB. Command 22 stays unsent: with it AutoKit's reader drops every audio frame. */
    const val CMD_AUDIO_OVER_USB = 23

    const val AUDIO_TYPE_MIC = 3
    const val DECODE_TYPE_MIC = 5
    const val PHONE_WORK_MODE_CARPLAY = 2
    const val VIDEO_HEADER_SIZE = 20
    const val MEDIA_DELAY_MS = 300
    /** node-carplay's /tmp/hand_drive_mode value for a left-hand drive car. */
    const val HAND_DRIVE_LEFT = 0
    const val AUDIO_HEADER_SIZE = 12
    const val CARPLAY_LOGO_BOX = 1
    /** CarLink 10182: the maker's app's defaults: night mode 2 (automatic), charge mode 0, Wi-Fi 5 GHz. */
    const val NIGHT_MODE_AUTO = 2
    const val CHARGE_MODE_DEFAULT = 0
    const val CMD_WIFI_5G = 25
    /** The name the maker's app puts in the box's CarPlay setup before the box has told its own. */
    const val DEFAULT_BOX_NAME = "Auto Box"
    const val AIRPLAY_CONF = "/etc/airplay.conf"
    private const val OEM_ICON_FILE = "/etc/oem_icon.png" // The existing CarPlay OEM icon, not an arbitrary path.

    private fun le(size: Int): ByteBuffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)

    fun open(width: Int, height: Int, fps: Int, format: Int, packetMax: Int, boxVersion: Int): ByteArray {
        val b = le(28)
        b.putInt(width).putInt(height).putInt(fps).putInt(format).putInt(packetMax)
            .putInt(boxVersion).putInt(PHONE_WORK_MODE_CARPLAY)
        return CarPlayBoxFrameCodec.encode(TYPE_OPEN, b.array())
    }

    /**
     * Request the real AA viewport and enable the dongle's existing wireless reconnect mode.
     * CarLink 10181: also the box's clock ([syncTimeSeconds], seconds since 1970) and media delay,
     * as node-carplay sends them in the same message (the box has no clock of its own); an iPhone
     * that worked with the maker's app dropped at the picture stage with CarLink.
     */
    fun wirelessProfile(displayW: Int, displayH: Int, syncTimeSeconds: Long? = null, physicalMm: Pair<Int, Int>? = null): ByteArray {
        val (w, h) = openSize(displayW.coerceIn(16, 4096), displayH.coerceIn(16, 4096))
        val clock = if (syncTimeSeconds != null) ""","mediaDelay":$MEDIA_DELAY_MS,"syncTime":$syncTimeSeconds""" else ""
        // CarLink 10186: CarPlay size, the screen's physical size in mm (0 x 0 = the box's default)
        val size = if (physicalMm != null) ""","screenPhysicalW":${physicalMm.first},"screenPhysicalH":${physicalMm.second}""" else ""
        val json = """{"androidAutoSizeW":$w,"androidAutoSizeH":$h,"autoConn":1$clock$size}"""
        return CarPlayBoxFrameCodec.encode(TYPE_BOX_SETTINGS, json.toByteArray(Charsets.UTF_8))
    }

    fun heartbeat(): ByteArray = CarPlayBoxFrameCodec.encode(TYPE_HEARTBEAT)
    fun reboot(): ByteArray = CarPlayBoxFrameCodec.encode(TYPE_BOX_REBOOT) // CarLink 10191

    fun command(n: Int): ByteArray =
        CarPlayBoxFrameCodec.encode(TYPE_COMMAND, le(4).putInt(n).array())

    fun sendFile(path: String, content: ByteArray): ByteArray {
        val name = path.toByteArray(Charsets.UTF_8) + 0
        val b = le(4 + name.size + 4 + content.size)
        b.putInt(name.size).put(name).putInt(content.size).put(content)
        return CarPlayBoxFrameCodec.encode(TYPE_SEND_FILE, b.array())
    }

    fun sendFileInt(path: String, value: Int): ByteArray = sendFile(path, le(4).putInt(value).array())

    /**
     * CarLink 10185: the CarPlay view area, [width, height, width, height, originX, originY], full screen.
     * The box hands it to the iPhone; phase 13 is the iPhone refusing the view and safe areas
     * (CPC200-CCPA documentation; lvalen91/carlink writes both every session).
     */
    fun viewArea(width: Int, height: Int): ByteArray =
        sendFile(VIEW_AREA_FILE, le(24).putInt(width).putInt(height).putInt(width).putInt(height).putInt(0).putInt(0).array())

    /** CarLink 10185: the safe area, [width, height, originX, originY, drawOutside], the whole view; the box never resets it itself. */
    fun safeArea(width: Int, height: Int): ByteArray =
        sendFile(SAFE_AREA_FILE, le(20).putInt(width).putInt(height).putInt(0).putInt(0).putInt(0).array())

    fun carPlayLogo(type: Int): ByteArray = CarPlayBoxFrameCodec.encode(TYPE_CARPLAY_LOGO, le(4).putInt(type).array())

    /** The maker's optional OEM PNG upload, after logo type 1 and before airplay.conf. */
    internal fun carPlayLogoPng(png: ByteArray): ByteArray = sendFile(OEM_ICON_FILE, png)

    fun manufacturerInfo(maker: Int, model: Int): ByteArray =
        CarPlayBoxFrameCodec.encode(TYPE_MANUFACTURER_INFO, le(8).putInt(maker).putInt(model).array())

    /**
     * CarLink 10182: the box's CarPlay setup, as the maker's app writes it at every connection
     * (the iPhone drops while it identifies the box over Bluetooth, before Wi-Fi, with CarLink):
     * the box's own Bluetooth [boxName] (unchanged, so the phones' pairing stays) and the maker's
     * model line. With no selected picture the maker's default icon setup is unchanged.
     */
    fun airplayConf(boxName: String?): ByteArray {
        val name = boxName?.takeIf { it.isNotBlank() && '\n' !in it } ?: DEFAULT_BOX_NAME
        val text = "oemIconVisible = 1\nname = $name\nmodel = Magic-Car-Link-1.00\noemIconPath = /etc/oem_icon.png\n"
        return sendFile(AIRPLAY_CONF, text.toByteArray(Charsets.UTF_8))
    }

    fun touch(action: Int, x: Int, y: Int, flags: Int): ByteArray =
        CarPlayBoxFrameCodec.encode(TYPE_TOUCH, le(16).putInt(action).putInt(x).putInt(y).putInt(flags).array())

    /** CarLink 10178: [decodeType] is the format the box asked for (AutoKitMicFormat). */
    fun micAudio(pcm: ByteArray, length: Int = pcm.size, decodeType: Int = DECODE_TYPE_MIC): ByteArray {
        val b = le(AUDIO_HEADER_SIZE + length)
        b.putInt(decodeType).putFloat(0.0f).putInt(AUDIO_TYPE_MIC).put(pcm, 0, length)
        return CarPlayBoxFrameCodec.encode(TYPE_AUDIO, b.array())
    }

    class VideoHeader(val width: Int, val height: Int, val flags: Int) {
        /** The word a touch frame echoes: low half from flag bits 2 and 3, high half from bit 0. */
        val touchFlags: Int
            get() {
                val low = when ((flags ushr 2) and 3) {
                    1 -> 1
                    2 -> 4
                    else -> 2
                }
                return low or ((flags and 1) shl 16)
            }
    }

    fun parseVideo(payload: ByteArray): VideoHeader? {
        if (payload.size < VIDEO_HEADER_SIZE) return null
        val b = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        return VideoHeader(b.getInt(0), b.getInt(4), b.getInt(8))
    }

    class AudioHeader(val decodeType: Int, val volume: Float, val audioType: Int, val command: Int?)

    fun parseAudio(payload: ByteArray): AudioHeader? {
        if (payload.size < AUDIO_HEADER_SIZE) return null
        val b = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val command = if (payload.size == AUDIO_HEADER_SIZE + 1) payload[AUDIO_HEADER_SIZE].toInt() and 0xFF else null
        return AudioHeader(b.getInt(0), b.getFloat(4), b.getInt(8), command)
    }

    /** The phone type word of a Plugged frame, or null when the payload is too short. */
    fun parsePluggedPhoneType(payload: ByteArray): Int? {
        if (payload.size < 4) return null
        return ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).getInt(0)
    }

    fun parseCommand(payload: ByteArray): Int? {
        if (payload.size < 4) return null
        return ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).getInt(0)
    }

    fun parseSoftwareVersion(payload: ByteArray): String =
        String(payload, Charsets.UTF_8).trimEnd('\u0000').trim()

    /** The box's Bluetooth name, or null when it is empty or longer than the box allows. */
    fun parseBoxName(payload: ByteArray): String? {
        if (payload.size > 16) return null
        return String(payload, Charsets.UTF_8).trimEnd('\u0000').trim().ifEmpty { null }
    }

    /** The display rounded down to even values, which the box's encoder needs. */
    fun openSize(displayW: Int, displayH: Int): Pair<Int, Int> =
        Pair(maxOf(2, displayW and 1.inv()), maxOf(2, displayH and 1.inv()))
}
