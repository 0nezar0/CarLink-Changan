package com.carlink.core.entry

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.carlink.core.core.PhoneKind
import com.carlink.core.detect.PhoneClassifier
import com.carlink.core.diagnostics.EventLog
import com.shilapi.xcertplay.transport.IphoneUsbMatcher
import com.shilapi.xcertplay.transport.IphoneCarPlayConfiguration
import java.util.Locale

/** Isolated CarLink AI Box trial: metadata only. Never opens or claims a USB interface. */
object AiBoxUsbTrace {
    /** The box counts as an iPhone only while the driver's AI Box switch is on. */
    fun classify(context: Context, device: UsbDevice): PhoneKind =
        if (com.shilapi.xcertplay.airplay.AiBoxVideoProfile.aiBoxEnabled(context) && IphoneUsbMatcher.isExperimentalAiBox(device)) PhoneKind.IPHONE
        else PhoneClassifier.classifyUsb(UsbRouterActivity.describe(device))

    fun record(context: Context, device: UsbDevice, event: String, kind: PhoneKind) {
        snapshot(context, device, event, kind).forEach { EventLog.add("AIBox-USB", it) }
    }

    fun inventory(context: Context): String = runCatching {
        val devices = context.getSystemService(UsbManager::class.java)?.deviceList?.values.orEmpty()
        (listOf("AI Box USB inventory at export: count=${devices.size}") +
            devices.flatMap { snapshot(context, it, "export", classify(context, it)) }).joinToString("\n")
    }.getOrElse { "AI Box USB inventory unavailable: ${it.javaClass.simpleName}" }

    private fun snapshot(context: Context, device: UsbDevice, event: String, kind: PhoneKind): List<String> =
        runCatching {
            val id = "%04x:%04x".format(Locale.US, device.vendorId, device.productId)
            val manufacturer = runCatching { device.manufacturerName }.getOrNull().orEmpty()
            val product = runCatching { device.productName }.getOrNull().orEmpty()
            val brandHint = listOf("carlinkit", "carlin kit", "tbox", "t-box", "autokit").firstOrNull {
                "$manufacturer $product".contains(it, ignoreCase = true)
            } ?: "none"
            val permission = context.getSystemService(UsbManager::class.java)?.hasPermission(device)
            buildList {
                add("event=$event vidpid=$id aiBoxSwitch=${com.shilapi.xcertplay.airplay.AiBoxVideoProfile.aiBoxEnabled(context)} autoKitSwitch=${com.shilapi.xcertplay.airplay.AiBoxVideoProfile.autoKitEnabled(context)} kind=$kind boxHint=$brandHint compatibleCarPlay=${IphoneUsbMatcher.isExperimentalAiBox(device)} permission=$permission deviceClass=${device.deviceClass}/${device.deviceSubclass}/${device.deviceProtocol} usbVersion=${device.version} configs=${device.configurationCount}")
                // Do not record serial numbers or user-editable phone/device names.
                for (index in 0 until device.configurationCount) {
                    val cfg = device.getConfiguration(index)
                    val mux = IphoneCarPlayConfiguration.usbMuxInterface(cfg)
                    val muxBulk = mux?.let { IphoneCarPlayConfiguration.usbMuxEndpoints(it) != null } == true
                    add("$id config=${cfg.id} maxPowerMa=${cfg.maxPower} selfPowered=${cfg.isSelfPowered} remoteWakeup=${cfg.isRemoteWakeup} interfaces=${cfg.interfaceCount} carPlayMode=${IphoneCarPlayConfiguration.isCarPlayMode(cfg)} usbMuxBulk=$muxBulk")
                    for (i in 0 until cfg.interfaceCount) {
                        val f = cfg.getInterface(i)
                        add("$id config=${cfg.id} interface=${f.id} alt=${f.alternateSetting} class=${f.interfaceClass}/${f.interfaceSubclass}/${f.interfaceProtocol} endpoints=${f.endpointCount}")
                        for (e in 0 until f.endpointCount) {
                            val ep = f.getEndpoint(e)
                            add("$id config=${cfg.id} interface=${f.id} endpoint=0x${ep.address.toString(16)} direction=${if(ep.direction == 128) "IN" else "OUT"} type=${ep.type} packet=${ep.maxPacketSize} interval=${ep.interval} attributes=${ep.attributes}")
                        }
                    }
                }
            }
        }.getOrElse { listOf("USB snapshot failed event=$event error=${it.javaClass.simpleName}") }
}
