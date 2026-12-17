package com.andrerinas.openheadunit.connection

import java.io.IOException
import java.net.SocketTimeoutException
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AaRfcommListenerProbeTest {
    private val random = UUID.fromString("b421c4a9-f74f-4688-8662-7fa56c12be0a")
    private val aa = UUID.fromString("4de17a00-52cb-11e6-bdf4-0800200c9a66")

    @Test fun runsInOrderWithOneRandomUuidAndClosesBeforeTheNextOpen() {
        val trace = mutableListOf<String>()
        val results = mutableListOf<AaRfcommListenerProbe.Result>()
        var time = 0L
        AaRfcommListenerProbe.run(aa, random, { time }, { true }, {}, { _, result -> results.add(result) }) { uuid, secure ->
            trace.add("open:${uuid == random}:$secure")
            object : AaRfcommListenerProbe.Socket {
                override fun acceptAndClosePeer(timeoutMs: Int) {
                    if (uuid == aa) {
                        time += 4
                        throw IOException("read ret: -1")
                    }
                    time += timeoutMs
                    throw SocketTimeoutException("window elapsed")
                }
                override fun channel() = if (uuid == aa) -1 else 6
                override fun close() { trace.add("close") }
            }
        }
        assertEquals(listOf("open:true:true", "close", "open:true:false", "close", "open:false:false", "close", "open:false:true", "close"), trace)
        assertEquals(listOf("OPEN_AT_DEADLINE", "OPEN_AT_DEADLINE", "ACCEPT_FAILED", "ACCEPT_FAILED"), results.map { it.outcome.name })
        assertEquals(4L, results.last().acceptMs)
        assertEquals(listOf(6, 6, -1, -1), results.map { it.channel })
        assertTrue(results.last().summary().contains(" channel=-1 error=("))
        assertTrue(AaRfcommListenerProbe.Result(AaRfcommListenerProbe.Outcome.SKIPPED).summary().endsWith("channel=unreadable"))
    }

    @Test fun waitsOneSecondAfterEveryCloseIncludingBeforeThePrimaryBind() {
        var time = 0L
        val trace = mutableListOf<String>()
        AaRfcommListenerProbe.run(
            aaUuid = aa,
            randomUuid = random,
            now = { time },
            canOpen = { true },
            waitAfterClose = { time += it },
            observed = { _, _ -> },
        ) { _, _ ->
            trace.add("open@$time")
            object : AaRfcommListenerProbe.Socket {
                override fun acceptAndClosePeer(timeoutMs: Int) { time += timeoutMs }
                override fun close() { trace.add("close@$time") }
            }
        }
        trace.add("primary@$time")
        assertEquals(
            listOf("open@0", "close@250", "open@1250", "close@1500", "open@2500", "close@2750", "open@3750", "close@4000", "primary@5000"),
            trace,
        )
    }

    @Test fun localUuidVisibilityDoesNotTreatAnUnchangedListAsEvidenceOfAbsence() {
        assertEquals("uuid holder before-open aaListed=no count=0 uuids=[]",
            RfcommHolderDiagnostics.uuidLine("before-open", aa, emptyList()))
        assertEquals("uuid holder after-drop aaListed=unreadable count=0 uuids=[]",
            RfcommHolderDiagnostics.uuidLine("after-drop", aa, null))
        assertEquals("uuid holder after-drop aaListed=yes count=1 uuids=[$aa]",
            RfcommHolderDiagnostics.uuidLine("after-drop", aa, listOf(aa.toString())))
        assertEquals("app-registration-not-observed", RfcommHolderDiagnostics.visibility(emptyList(), emptyList(), random))
        assertEquals("reflects-app-registration",
            RfcommHolderDiagnostics.visibility(emptyList(), listOf(random.toString()), random))
    }

    @Test fun android9NativeTimeoutIsNotConfusedWithImmediateAcceptFailure() {
        val eagain = IOException("Resource temporarily unavailable")
        assertTrue(AaRfcommListenerProbe.isAcceptDeadline(eagain, 250))
        assertFalse(AaRfcommListenerProbe.isAcceptDeadline(eagain, 3))
        assertFalse(AaRfcommListenerProbe.isAcceptDeadline(
            IOException("read failed, socket might closed or timeout, read ret: -1"), 250,
        ))
    }

    @Test fun failedClosePreventsBothSubsequentBinds() {
        var opens = 0
        val outcomes = mutableListOf<AaRfcommListenerProbe.Outcome>()
        AaRfcommListenerProbe.run(aa, random, { 0L }, { true }, {}, { _, result -> outcomes.add(result.outcome) }) { _, _ ->
            opens++
            object : AaRfcommListenerProbe.Socket {
                override fun acceptAndClosePeer(timeoutMs: Int) { throw IOException("accept") }
                override fun close() { throw IOException("close") }
            }
        }
        assertEquals(1, opens)
        assertEquals(listOf("ACCEPT_FAILED", "SKIPPED", "SKIPPED", "SKIPPED"), outcomes.map { it.name })
    }

    @Test fun doesNotBindWhileThePrimaryListenerIsAlreadyPresent() {
        val outcomes = mutableListOf<AaRfcommListenerProbe.Outcome>()
        AaRfcommListenerProbe.run(aa, random, { 0L }, { false }, {}, { _, result -> outcomes.add(result.outcome) }) { _, _ ->
            error("must not open")
        }
        assertEquals(List(4) { "SKIPPED" }, outcomes.map { it.name })
    }
}
