package com.carlink.legacy.autokit

/**
 * CarLink 10184: when the microphone's sound goes to the box. The maker's AutoKit app sends it only
 * between the box's record start (command 1) and stop (command 2); CarLink sent it all the session,
 * also while an iPhone is identified over Bluetooth, where the iPhone drops at phase 13 (car logs
 * 2026-12-22, 10181-10183). Android Auto (phone type 5) keeps CarLink's way, proven in the car
 * for calls and the assistant; before a phone is known and for an iPhone, only while recording.
 */
class AutoKitMicGate {
    @Volatile var recording = false
        private set

    fun recordStart() { recording = true }
    fun recordStop() { recording = false }
    fun reset() { recording = false }

    fun sends(phoneType: Int?): Boolean = phoneType == ANDROID_AUTO || recording

    companion object {
        const val ANDROID_AUTO = 5
    }
}
