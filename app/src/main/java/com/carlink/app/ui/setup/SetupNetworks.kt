package com.carlink.app.ui.setup

import com.carlink.core.settings.WifiDetails
import com.carlink.core.settings.isValid

/** The setup's steps shown on this stereo, in order: [SetupStep.NETWORK] only where wireless can start. */
fun setupSteps(wirelessUnavailable: Boolean): List<SetupStep> =
    SetupStep.entries.filter { it != SetupStep.NETWORK || !wirelessUnavailable }

/** The step after [step]; [SetupStep.DONE] after the last. */
fun nextSetupStep(step: SetupStep, wirelessUnavailable: Boolean): SetupStep {
    val steps = setupSteps(wirelessUnavailable)
    val index = steps.indexOf(step)
    if (index < 0) return steps.firstOrNull { it.ordinal > step.ordinal } ?: SetupStep.DONE
    return steps.getOrElse(index + 1) { SetupStep.DONE }
}

/** The step before [step]; null before the first. */
fun previousSetupStep(step: SetupStep, wirelessUnavailable: Boolean): SetupStep? {
    val steps = setupSteps(wirelessUnavailable)
    val index = steps.indexOf(step)
    if (index < 0) return steps.lastOrNull { it.ordinal < step.ordinal }
    return steps.getOrNull(index - 1)
}

/** One section of the networks step: both fields empty (skipped), valid, or not valid yet. */
enum class NetworkSection { EMPTY, VALID, INVALID }

fun networkSection(details: WifiDetails): NetworkSection = when {
    details.ssid.isEmpty() && details.password.isEmpty() -> NetworkSection.EMPTY
    details.isValid() -> NetworkSection.VALID
    else -> NetworkSection.INVALID
}

/**
 * What Continue on the networks step saves. A section is saved only when it holds valid details; an
 * empty section saves nothing and keeps what was saved before. An invalid section is not saved and
 * keeps the step open ([blocked]) so its message is seen.
 */
data class SetupNetworksSave(val carHotspot: WifiDetails?, val sameWifi: WifiDetails?, val carInvalid: Boolean, val sameInvalid: Boolean) {
    val blocked: Boolean get() = carInvalid || sameInvalid
}

fun setupNetworksContinue(carHotspot: WifiDetails, sameWifi: WifiDetails): SetupNetworksSave {
    val car = networkSection(carHotspot)
    val same = networkSection(sameWifi)
    return SetupNetworksSave(
        carHotspot = carHotspot.takeIf { car == NetworkSection.VALID },
        sameWifi = sameWifi.takeIf { same == NetworkSection.VALID },
        carInvalid = car == NetworkSection.INVALID,
        sameInvalid = same == NetworkSection.INVALID,
    )
}

/**
 * Saves [save] the ways Settings keeps these details, without writing to the car: the car hotspot only
 * through [updateSettings] (never the hotspot write Settings › Connection does), Same Wi-Fi through
 * [saveSameWifi].
 */
fun applySetupNetworks(
    save: SetupNetworksSave,
    updateSettings: (carHotspot: WifiDetails) -> Unit,
    saveSameWifi: (ssid: String, password: String) -> Unit,
) {
    if (save.blocked) return
    save.carHotspot?.let(updateSettings)
    save.sameWifi?.let { saveSameWifi(it.ssid, it.password) }
}

/** The car hotspot section starts from the saved details, else from what the car reports (may be null). */
fun prefillCarHotspot(saved: WifiDetails, fromCar: WifiDetails?): WifiDetails =
    if (saved.ssid.isNotEmpty() || saved.password.isNotEmpty()) saved else fromCar ?: saved

/** The Same Wi-Fi section starts from the saved details, else from the network joined now. */
fun prefillSameWifi(saved: WifiDetails, joined: String?): WifiDetails =
    if (saved.ssid.isNotEmpty() || saved.password.isNotEmpty() || joined.isNullOrEmpty()) saved else saved.copy(ssid = joined)
