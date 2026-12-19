package com.fernwallet.transaction

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Test

/** The editor shows what was typed while it was loading, never the value it started loading with. */
class LookUpLatestTest {
    @Test
    fun `input that arrives during the lookup is what gets shown`() = runTest {
        var amount = 0.0 // the editor's transaction, which typing updates
        val lookupStarted = CompletableDeferred<Unit>()
        val lookupMayFinish = CompletableDeferred<Unit>()
        val looked = mutableListOf<Double>()

        val shown = async {
            lookUpLatest(initial = amount, latest = { amount }) { value ->
                looked += value
                lookupStarted.complete(Unit)
                lookupMayFinish.await()
                "account of $value"
            }
        }
        lookupStarted.await()
        amount = 12.3 // typed while the editor looks up the account
        lookupMayFinish.complete(Unit)

        // Before: the amount was taken from the transaction the lookup started with, so 12.3 became 0.0.
        shown.await() shouldBe (12.3 to "account of 12.3")
        looked shouldBe listOf(0.0, 12.3)
    }

    @Test
    fun `nothing typed, one lookup`() = runTest {
        var lookups = 0
        val result = lookUpLatest(initial = 5, latest = { 5 }) {
            lookups++
            yield()
            "x$it"
        }
        result shouldBe (5 to "x5")
        lookups shouldBe 1
    }

    @Test
    fun `a transaction cleared meanwhile keeps what was looked up, instead of throwing`() = runTest {
        lookUpLatest<Int, String>(initial = 5, latest = { null }) { "x$it" } shouldBe (5 to "x5")
    }
}
