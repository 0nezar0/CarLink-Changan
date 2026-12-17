package com.carlink.core.connection

/**
 * The driver's pause ("cut") lasts for the current car start only (owner decision, 2026-12-17).
 * A CS75 log (2026-12-17, boot 341) showed "phone Bluetooth connected; automatic start paused after
 * the driver stopped" after the driver had disconnected in the previous start (boot 340).
 *
 * The boot the pause was made in is kept with it. A different Settings.Global.BOOT_COUNT means a new
 * start. When the boot count cannot be read (-1), the time since boot is used instead: a smaller
 * value than the one kept with the pause means the device restarted. Every car start in our logs
 * raised the boot count (336, 337, 340, 341).
 */
internal object DriverPauseBoot {
    /** True when a pause stamped [pausedBoot]/[pausedElapsed] was made in an earlier start than [boot]/[elapsed]. */
    fun newBoot(pausedBoot: Int?, pausedElapsed: Long?, boot: Int, elapsed: Long): Boolean = when {
        // A pause stored by an older version carries no stamp: it keeps today's rules.
        pausedBoot == null -> false
        pausedBoot >= 0 && boot >= 0 -> pausedBoot != boot
        else -> pausedElapsed != null && elapsed < pausedElapsed
    }

    fun clearedLine(pausedBoot: Int?, boot: Int): String =
        "driver pause cleared: new boot (paused at boot=${pausedBoot ?: -1}, now boot=$boot)"
}
