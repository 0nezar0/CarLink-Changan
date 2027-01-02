package com.andrerinas.openheadunit.connection

/**
 * CarLink: immutable, runtime-only override for one confirmed AI Box USB connection. It never
 * writes engine preferences, even if the connection fails or this process dies. A late cleanup
 * from a different connection cannot clear the current accessory's settings.
 */
object AiBoxAaSessionSettings {
    data class Values(
        val mediaOffset: Int? = null,
        val navigationOffset: Int? = null,
        val mediaBoostDb: Int? = null,
        val navigationBoostDb: Int? = null,
        val micGainDb: Int? = null,
        val micSource: Int? = null,
        val micEchoCanceler: Boolean? = null,
        val micNoiseSuppressor: Boolean? = null,
        val micAutoGain: Boolean? = null,
        val nightMode: Int? = null,
    )

    private data class Active(val connection: Any, val values: Values, val isCurrent: () -> Boolean)
    @Volatile private var active: Active? = null

    val current: Values? get() = active?.takeIf { it.isCurrent() }?.values

    @Synchronized fun attach(connection: Any, values: Values, isCurrent: () -> Boolean): Boolean {
        if (!isCurrent()) return false
        active = Active(connection, values, isCurrent)
        return true
    }

    @Synchronized fun detach(connection: Any?) {
        if (connection != null && active?.connection === connection) active = null
    }
}
