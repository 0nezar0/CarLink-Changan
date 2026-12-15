package com.shilapi.xcertplay.network

// CarLink: new file (see docs/VENDOR_CHANGES.md).

/**
 * CarLink: how long the existing-group check (`requestGroupInfo` before any group is created) waits
 * for Wi-Fi Direct's answer, and what a missing answer means.
 *
 * Upstream waits 500 ms and treats no answer as fatal ("Wi-Fi Direct did not respond"). On the CS75 Plus
 * 2023 (Android 9) every logged CarPlay Wi-Fi Direct attempt (v2.0.1, 2026-12-04) failed there about
 * 440 ms after the preflight, before any create. On Android 9 and older (the legacy channel API) the
 * check waits [LEGACY_WAIT_MILLIS] instead, and a missing answer counts as "no existing group", so the
 * bring-up goes on to createGroup. Android 10 and later keep upstream's 500 ms and fatal timeout.
 *
 * A possible fix only: it helps if the service answers late, or answers createGroup but not the
 * existing-group query. If the service never answers anything, createGroup fails in its turn.
 */
internal object P2pExistingGroupWait {
    const val UPSTREAM_WAIT_MILLIS = 500L

    /**
     * 3 s: six times upstream's wait, the same order as the 2 s the legacy channel calls already allow
     * (WifiP2pLegacyChannels), and small against the 20 s CarPlay gives a Wi-Fi Direct start.
     */
    const val LEGACY_WAIT_MILLIS = 3_000L

    /** Android 9 (API 28) and older use legacy channels (WifiP2pGroupManager: `SDK_INT < Q`). */
    fun isLegacy(sdk: Int): Boolean = sdk < 29

    fun waitMillis(sdk: Int): Long = if (isLegacy(sdk)) LEGACY_WAIT_MILLIS else UPSTREAM_WAIT_MILLIS

    /** True when a missing answer means "no existing group" instead of a failed start. */
    fun continuesAfterTimeout(sdk: Int): Boolean = isLegacy(sdk)

    const val TIMEOUT_LOG = "Wi-Fi P2P existingGroup=timeout, continuing to create"
}
