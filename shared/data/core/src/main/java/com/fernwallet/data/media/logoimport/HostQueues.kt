package com.fernwallet.data.media.logoimport

import java.util.concurrent.ConcurrentHashMap

/**
 * Tasks that wait for the user's consent, one queue per host. Every change is a single atomic map operation on one
 * host's entry over an immutable list, so tasks added, removed and the removal of a queue that just became empty can
 * run on any threads without losing a task or leaving an empty queue behind. A task is identified by [keyOf].
 */
internal class HostQueues<T : Any>(private val keyOf: (T) -> String) {
    private val queues = ConcurrentHashMap<String, List<T>>()

    /** Hosts that have at least one task waiting. */
    val hosts: Set<String> get() = queues.keys.toSet()

    /** A snapshot of the tasks waiting for [host]. */
    operator fun get(host: String): List<T> = queues[host].orEmpty()

    /** Queues [task] for [host] unless a task with the same key already waits there. */
    fun add(host: String, task: T) {
        queues.compute(host) { _, queue ->
            when {
                queue == null -> listOf(task)
                queue.any { keyOf(it) == keyOf(task) } -> queue
                else -> queue + task
            }
        }
    }

    /** Removes every task with [key], and each queue that this leaves empty. */
    fun remove(key: String) {
        queues.keys.forEach { host ->
            queues.computeIfPresent(host) { _, queue -> queue.filter { keyOf(it) != key }.ifEmpty { null } }
        }
    }

    fun clear() {
        queues.clear()
    }
}
