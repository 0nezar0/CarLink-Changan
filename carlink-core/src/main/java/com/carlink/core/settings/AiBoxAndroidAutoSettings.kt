package com.carlink.core.settings

import android.content.Context
import android.util.AtomicFile
import com.andrerinas.openheadunit.connection.AiBoxAaSessionSettings
import com.carlink.core.connection.HeadUnitSignals
import java.io.File
import java.io.RandomAccessFile
import java.util.Properties

/** Box-only audio and day/night settings. An absent choice follows direct Android Auto.
 * Read in :aa after the actual USB accessory is confirmed. No direct engine preference is changed.
 * The atomic file and lock provide fresh values across processes on each new connection.
 */
object AiBoxAndroidAutoSettings {
    private const val LEGACY_PREFS = "carlink_aibox_aa"
    private const val MEDIA = "media_level_db"
    private const val NAV = "navigation_level_db"
    private const val MIC = "mic_gain_db"
    private const val SOURCE = "mic_source"
    private const val AEC = "mic_echo_canceler"
    private const val NS = "mic_noise_suppressor"
    private const val AGC = "mic_auto_gain"
    private const val NIGHT = "day_night"
    val MIC_SOURCES = 0..4
    val NIGHT_MODES = listOf(DayNight.AUTOMATIC, DayNight.DAY, DayNight.NIGHT)
    private val processLock = Any()

    data class Values(
        val mediaLevelDb: Int? = null,
        val navigationLevelDb: Int? = null,
        val micGainDb: Int? = null,
        val micSource: Int? = null,
        val micEchoCanceler: Boolean? = null,
        val micNoiseSuppressor: Boolean? = null,
        val micAutoGain: Boolean? = null,
        val nightMode: DayNight? = null,
    )

    private fun <T> locked(context: Context, fallback: T, operation: (AtomicFile) -> T): T = synchronized(processLock) {
        runCatching {
            val dir = context.applicationContext.filesDir
            RandomAccessFile(File(dir, "aibox-aa-audio.lock"), "rw").use {
                it.channel.lock().use { operation(AtomicFile(File(dir, "aibox-aa-audio"))) }
            }
        }.getOrDefault(fallback)
    }

    private fun read(context: Context, file: AtomicFile): Properties = Properties().apply {
        try {
            file.openRead().use { load(it) }
        } catch (_: java.io.FileNotFoundException) {
            // A previous trial may have explicit box choices. Do not migrate any size/DPI/resolution.
            // Only read the old store when the new one has never been written; a later reset stays reset.
            val old = context.applicationContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).all
            for (key in listOf(MEDIA, NAV, MIC, SOURCE, AEC, NS, AGC, NIGHT)) {
                old[key]?.let { setProperty(key, it.toString()) }
            }
        }
    }

    fun load(context: Context): Values = locked(context, Values()) { file ->
        val p = read(context, file)
        fun number(key: String, choices: Iterable<Int>) = p.getProperty(key)?.toIntOrNull()?.takeIf { it in choices }
        fun flag(key: String): Boolean? = p.getProperty(key)?.toBooleanStrictOrNull()
        Values(
            number(MEDIA, AudioLevels.PLAYBACK_DB), number(NAV, AudioLevels.NAVIGATION_DB),
            number(MIC, AudioLevels.MIC_DB), number(SOURCE, MIC_SOURCES),
            flag(AEC), flag(NS), flag(AGC),
            p.getProperty(NIGHT)?.let { name -> NIGHT_MODES.firstOrNull { it.name == name } },
        )
    }

    private fun save(context: Context, key: String, value: Any?): Boolean = locked(context, false) { file ->
        val p = read(context, file)
        if (value == null) p.remove(key) else p.setProperty(key, value.toString())
        val out = file.startWrite()
        try {
            p.store(out, null)
            file.finishWrite(out)
            true
        } catch (e: Exception) {
            file.failWrite(out)
            false
        }
    }

    fun saveMediaLevel(context: Context, db: Int?): Boolean =
        (db == null || db in AudioLevels.PLAYBACK_DB) && save(context, MEDIA, db)
    fun saveNavigationLevel(context: Context, db: Int?): Boolean =
        (db == null || db in AudioLevels.NAVIGATION_DB) && save(context, NAV, db)
    fun saveMicGain(context: Context, db: Int?): Boolean =
        (db == null || db in AudioLevels.MIC_DB) && save(context, MIC, db)
    fun saveMicSource(context: Context, source: Int?): Boolean =
        (source == null || source in MIC_SOURCES) && save(context, SOURCE, source)
    fun saveMicEchoCanceler(context: Context, on: Boolean?) = save(context, AEC, on)
    fun saveMicNoiseSuppressor(context: Context, on: Boolean?) = save(context, NS, on)
    fun saveMicAutoGain(context: Context, on: Boolean?) = save(context, AGC, on)
    fun saveNightMode(context: Context, mode: DayNight?): Boolean =
        (mode == null || mode in NIGHT_MODES) && save(context, NIGHT, mode?.name)

    /** All overrides are computed once for the confirmed accessory, using existing audio math. */
    fun sessionValues(values: Values, stereoLights: Boolean): AiBoxAaSessionSettings.Values =
        AiBoxAaSessionSettings.Values(
            mediaOffset = values.mediaLevelDb?.let { AudioLevels.aaOffsetPercent(it.coerceAtMost(0)) },
            navigationOffset = values.navigationLevelDb?.let { AudioLevels.aaOffsetPercent(it.coerceAtMost(0)) },
            mediaBoostDb = values.mediaLevelDb?.coerceAtLeast(0),
            navigationBoostDb = values.navigationLevelDb?.coerceAtLeast(0),
            micGainDb = values.micGainDb,
            micSource = values.micSource,
            micEchoCanceler = values.micEchoCanceler,
            micNoiseSuppressor = values.micNoiseSuppressor,
            micAutoGain = values.micAutoGain,
            nightMode = when (values.nightMode) {
                DayNight.AUTOMATIC -> if (stereoLights) 6 else 0
                DayNight.DAY -> 1
                DayNight.NIGHT -> 2
                else -> null
            },
        )

    fun sessionValues(context: Context): AiBoxAaSessionSettings.Values =
        sessionValues(load(context), stereoLights = runCatching { HeadUnitSignals.lightsNight(context) != null }.getOrDefault(false))
}
