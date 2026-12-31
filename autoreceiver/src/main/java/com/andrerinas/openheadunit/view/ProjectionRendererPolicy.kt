package com.andrerinas.openheadunit.view

/** Preserve explicit choices. */
object ProjectionRendererPolicy {
    fun resolve(storedMode: Int?, model: String): Int {
        if (storedMode in 0..2) return storedMode!!
        return 1
    }
}
