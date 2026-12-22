package com.fernwallet.data.media.logoimport

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class HostQueuesTest {
    private val queues = HostQueues<String> { it }

    @Test
    fun `a task is queued once per host, in order`() {
        queues.add("a.example", "one")
        queues.add("a.example", "two")
        queues.add("a.example", "one")

        queues["a.example"] shouldContainExactly listOf("one", "two")
        queues["b.example"] shouldBe emptyList()
    }

    @Test
    fun `removing a task removes it everywhere, and a queue that empties is gone`() {
        queues.add("a.example", "one")
        queues.add("a.example", "two")
        queues.add("b.example", "one")

        queues.remove("one")

        queues["a.example"] shouldContainExactly listOf("two")
        queues.hosts shouldBe setOf("a.example") // b.example emptied and is no longer listed

        queues.remove("two")
        queues.hosts shouldBe emptySet()
    }

    @Test
    fun `a host whose queue was emptied takes new tasks`() {
        queues.add("a.example", "one")
        queues.remove("one")
        queues.add("a.example", "two")

        queues["a.example"] shouldContainExactly listOf("two")
        queues.hosts shouldBe setOf("a.example")
    }

    @Test
    fun `clear forgets every host`() {
        queues.add("a.example", "one")
        queues.clear()

        queues.hosts shouldBe emptySet()
    }

    /**
     * One thread keeps adding and removing a task of a host, so that host's queue is repeatedly emptied and dropped,
     * while another adds tasks that stay. Every round the barrier lines both up; with a separate lookup, add and
     * empty-queue cleanup a task added in that window lands in a dropped queue and is lost.
     */
    @Test
    fun `tasks added while another task is removed and its queue emptied are never lost`() {
        val pool = Executors.newFixedThreadPool(2)
        try {
            repeat(Rounds) { round ->
                val queues = HostQueues<String> { it }
                val start = CyclicBarrier(2)
                val kept = (0 until Kept).map { "keep-$round-$it" }
                val churn = pool.submit {
                    start.await()
                    repeat(Churn) {
                        queues.add("a.example", "tmp")
                        queues.remove("tmp")
                    }
                }
                val adder = pool.submit {
                    start.await()
                    kept.forEach { queues.add("a.example", it) }
                }
                churn.get(TimeoutSeconds, TimeUnit.SECONDS)
                adder.get(TimeoutSeconds, TimeUnit.SECONDS)

                queues["a.example"] shouldContainExactlyInAnyOrder kept
            }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun `removals on many threads neither fail nor drop tasks that stay`() {
        val pool = Executors.newFixedThreadPool(Threads)
        try {
            repeat(Rounds) { round ->
                val queues = HostQueues<String> { it }
                (0 until Kept).forEach { queues.add("a.example", "keep-$it") }
                val start = CyclicBarrier(Threads)
                val jobs = (0 until Threads).map { thread ->
                    pool.submit {
                        start.await()
                        repeat(Churn) { i ->
                            val key = "t$thread-$round-$i"
                            queues.add("a.example", key)
                            queues.remove(key)
                        }
                    }
                }
                // An index error inside a concurrent remove would surface here.
                jobs.forEach { it.get(TimeoutSeconds, TimeUnit.SECONDS) }

                queues["a.example"] shouldContainExactlyInAnyOrder (0 until Kept).map { "keep-$it" }
            }
        } finally {
            pool.shutdownNow()
        }
    }

    private companion object {
        const val Rounds = 300
        const val Kept = 20
        const val Churn = 200
        const val Threads = 4
        const val TimeoutSeconds = 30L
    }
}
