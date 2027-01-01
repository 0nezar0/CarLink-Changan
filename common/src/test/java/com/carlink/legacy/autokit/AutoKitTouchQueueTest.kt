package com.carlink.legacy.autokit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue

class AutoKitTouchQueueTest {
    @Test
    fun dropPendingMovesRemovesMovesAndPreservesControlEvents() {
        val log = mutableListOf<String>()
        val pending = LinkedBlockingQueue<Runnable>()
        pending.add(Runnable { log.add("down") })
        pending.add(AutoKitTouchQueue.moveTask(Runnable { log.add("move-1") }))
        pending.add(AutoKitTouchQueue.moveTask(Runnable { log.add("move-2") }))
        pending.add(Runnable { log.add("up") })

        AutoKitTouchQueue.dropPendingMoves(pending)
        pending.forEach { it.run() }

        assertEquals(listOf("down", "up"), log)
    }

    @Test
    fun shutdownRejectsFurtherTasks() {
        val q = AutoKitTouchQueue()
        q.shutdown()
        assertFalse(q.submitMove(Runnable {}))
        assertFalse(q.submitControl(Runnable {}))
    }
}
