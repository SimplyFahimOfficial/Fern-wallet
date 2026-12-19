package com.fernwallet.reports

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

class LoadGateTest {
    @Test
    fun `older request ending does not clear the newer overlay`() {
        val gate = LoadGate()
        val old = gate.begin()
        val new = gate.begin()
        gate.end(old)
        gate.loading shouldBe true
        gate.isCurrent(old) shouldBe false
        gate.ifCurrent(old) { error("superseded request must not publish") } shouldBe false
        gate.end(new)
        gate.loading shouldBe false
    }

    @Test
    fun `cancelled newest request clears the overlay`() {
        val gate = LoadGate()
        val t = gate.begin()
        runCatching { runBlocking { gate.track(t) { throw kotlinx.coroutines.CancellationException() } } }
        gate.loading shouldBe false
    }

    @Test
    fun `failed newest request clears the overlay, a failed old one does not`() {
        val gate = LoadGate()
        val old = gate.begin()
        val new = gate.begin()
        runCatching { runBlocking { gate.track(old) { error("boom") } } }
        gate.loading shouldBe true
        runCatching { runBlocking { gate.track(new) { error("boom") } } }
        gate.loading shouldBe false
    }

    @Test
    fun `request with nothing to load ends its overlay`() {
        val gate = LoadGate()
        gate.end(gate.begin())
        gate.loading shouldBe false
    }

    @Test
    fun `export gate is independent of the report gate`() {
        val report = LoadGate()
        val export = LoadGate()
        val r = report.begin()
        val e = export.begin()
        report.end(r)
        report.loading shouldBe false
        export.loading shouldBe true
        val r2 = report.begin()
        export.end(e)
        export.loading shouldBe false
        report.loading shouldBe true
        report.end(r2)
    }

    @Test
    fun `concurrent requests leave exactly the newest owning the overlay`() {
        repeat(200) {
            val gate = LoadGate()
            val start = CountDownLatch(1)
            val tokens = List(8) { gate.begin() }
            val threads = tokens.map { t ->
                thread {
                    start.await()
                    gate.end(t)
                }
            }
            start.countDown()
            threads.forEach { it.join() }
            gate.loading shouldBe false
        }
    }
}
