package com.carlink.legacy.autokit

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Offloads AutoKit touch and key USB writes off the UI thread and coalesces pending
 * move events so a finger drag never blocks vsync or floods the USB OUT pipe.
 * API 19 compatible (avoids Collection.removeIf from API 24).
 */
class AutoKitTouchQueue(capacity: Int = 32) {
    private class PendingMove(private val task: Runnable) : Runnable by task

    private val queue = LinkedBlockingQueue<Runnable>(capacity)
    private val executor = ThreadPoolExecutor(
        1, 1, 0L, TimeUnit.MILLISECONDS, queue
    ) { r -> Thread(r, "autokit-input").apply { isDaemon = true } }

    fun submitMove(task: Runnable): Boolean {
        if (executor.isShutdown) return false
        dropPendingMoves(queue)
        return runCatching { executor.execute(PendingMove(task)); true }.getOrDefault(false)
    }

    fun submitControl(task: Runnable): Boolean {
        if (executor.isShutdown) return false
        dropPendingMoves(queue)
        return runCatching { executor.execute(task); true }.getOrDefault(false)
    }

    fun shutdown() {
        executor.shutdownNow()
    }

    companion object {
        internal fun dropPendingMoves(pending: MutableCollection<Runnable>) {
            val it = pending.iterator()
            while (it.hasNext()) {
                if (it.next() is PendingMove) it.remove()
            }
        }

        internal fun moveTask(task: Runnable): Runnable = PendingMove(task)
    }
}
