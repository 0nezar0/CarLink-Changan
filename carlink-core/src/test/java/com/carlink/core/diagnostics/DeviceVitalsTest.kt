package com.carlink.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class DeviceVitalsTest {
    private fun tree(build: (File) -> Unit): File = createTempDirectory("vitals").toFile().also(build)

    private fun File.put(path: String, text: String) {
        File(this, path).apply { parentFile.mkdirs(); writeText(text) }
    }

    // Synthetic Allwinner-like tree: two cores, the kernel holding them under the top speed.
    private val unit = tree { root ->
        root.put("sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq", "816000\n")
        root.put("sys/devices/system/cpu/cpu0/cpufreq/scaling_max_freq", "816000\n")
        root.put("sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq", "1104000\n")
        root.put("sys/devices/system/cpu/cpu1/cpufreq/scaling_cur_freq", "720000\n")
        root.put("sys/devices/system/cpu/cpufreq/policy0/scaling_cur_freq", "1\n") // not a cpuN folder: ignored
        root.put("sys/class/thermal/thermal_zone0/type", "cpu_thermal_zone\n")
        root.put("sys/class/thermal/thermal_zone0/temp", "71500\n")
        root.put("sys/class/thermal/thermal_zone1/type", "gpu\n")
        root.put("sys/class/thermal/thermal_zone1/temp", "64\n")
        root.put("sys/class/thermal/thermal_zone2/temp", "-273000\n") // a dead sensor: dropped
        root.put("proc/meminfo", "MemTotal:        2047000 kB\nMemFree:          100000 kB\nMemAvailable:     626688 kB\nCached: 1 kB\n")
        root.put("proc/stat", "cpu  1000 0 500 8000 500 0 0 0 0 0\ncpu0 1 2 3 4\n")
        root.put("proc/self/stat", "1234 (com.carlink (app)) S 1 2 3 4 5 6 7 8 9 10 300 100 0 0 20\n")
    }

    @Test fun readsSpeedCeilingTemperaturesMemoryAndJiffies() {
        val r = DeviceVitals.read(unit)
        assertEquals(816, r.cpuMhz)
        assertEquals(816, r.cpuCeilingMhz)
        assertEquals(1104, r.cpuTopMhz)
        assertEquals(listOf(DeviceVitals.Zone("cpu_thermal_zone", 71.5), DeviceVitals.Zone("gpu", 64.0)), r.zones)
        assertEquals(612, r.memFreeMb)
        assertEquals(10_000L, r.totalJiffies)
        assertEquals(8_500L, r.idleJiffies)
        assertEquals(400L, r.ownJiffies)
    }

    @Test fun describesTheHeldBackCpuAndTheLoadSinceTheLastReading() {
        val before = DeviceVitals.Reading(totalJiffies = 9_000, idleJiffies = 8_100, ownJiffies = 100)
        val line = DeviceVitals.describe(DeviceVitals.read(unit), before)
        assertEquals("CPU 816 MHz (ceiling 816 of 1104), busy 60%, CarLink 30%; temps cpu_thermal_zone 72°C, gpu 64°C; 612 MB free", line)
    }

    @Test fun theFirstLineHasNoLoadAndHiddenFilesAreLeftOut() {
        val bare = tree { it.put("proc/meminfo", "MemFree: 204800 kB\nCached: 102400 kB\n") }
        val r = DeviceVitals.read(bare)
        assertNull(r.cpuMhz)
        assertEquals(300, r.memFreeMb) // an old kernel without MemAvailable
        assertEquals("300 MB free", DeviceVitals.describe(r, null))
        assertEquals("nothing readable", DeviceVitals.describe(DeviceVitals.read(tree { }), null))
    }

    @Test fun aCounterThatWentBackwardsGivesNoLoad() {
        val later = DeviceVitals.Reading(totalJiffies = 100, idleJiffies = 50, ownJiffies = 10)
        val earlier = DeviceVitals.Reading(totalJiffies = 200, idleJiffies = 50, ownJiffies = 5)
        assertEquals(null to null, DeviceVitals.busyPercent(earlier, later))
    }

    @Test fun temperatureUnits() {
        assertEquals(58.0, DeviceVitals.celsius(58_000)!!, 0.0)
        assertEquals(58.0, DeviceVitals.celsius(58)!!, 0.0)
        assertNull(DeviceVitals.celsius(250_000))
    }
}
