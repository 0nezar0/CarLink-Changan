package com.carlink.legacy.connection

import com.andrerinas.openheadunit.utils.AppLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class EngineLogTest {
    private val before = AppLog.LOGGER

    @After fun restore() { AppLog.LOGGER = before }

    /** In a release build protobuf throws while printing a message; that once stopped every Android Auto picture. */
    @Test
    fun aValueThatCannotBePrintedDoesNotEndTheConnection() {
        val lines = ArrayList<String>()
        AppLog.LOGGER = object : AppLog.Logger {
            override fun println(priority: Int, tag: String, msg: String) { lines += msg }
        }
        val broken = object { override fun toString(): String = throw RuntimeException("missing method \"getStatus\"") }
        AppLog.i("Config response: %s", broken)
        AppLog.i("next %d", 1)
        assertTrue(lines.toString(), lines.any { "Config response: %s" in it })
        assertEquals(1, lines.count { "next 1" in it })
    }
}
