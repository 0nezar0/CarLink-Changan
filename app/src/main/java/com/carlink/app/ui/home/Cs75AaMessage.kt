package com.carlink.app.ui.home

import com.carlink.core.connection.HeadUnitQuirks
import com.carlink.core.core.Engine
import com.carlink.core.core.LinkProblem
import com.carlink.core.core.LinkState
import com.carlink.core.core.Transport

/**
 * Wireless Android Auto failed with PHONE_DID_NOT_ANSWER on the CS75 Plus 2023. There the
 * "unlock it and check that its Bluetooth is on" advice is wrong: the head unit's Bluetooth stack
 * closes the Android Auto listener right after it is registered (probe boots 337 and 341), and
 * Android Auto connects only through the phone's head unit server. Text only; the reason stays
 * PHONE_DID_NOT_ANSWER.
 */
internal fun cs75AaServerOnly(
    engine: Engine?,
    transport: Transport?,
    problem: LinkProblem?,
    fingerprintMatches: Boolean = HeadUnitQuirks.aaNativeBluetoothRefused(),
): Boolean = fingerprintMatches && engine == Engine.ANDROID_AUTO && transport == Transport.WIRELESS &&
    problem == LinkProblem.PHONE_DID_NOT_ANSWER

internal fun cs75AaServerOnly(link: LinkState): Boolean = cs75AaServerOnly(link.engine, link.transport, link.problem)
