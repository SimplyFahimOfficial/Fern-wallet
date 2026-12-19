package com.fernwallet.wallet

import android.content.Intent
import com.fernwallet.base.model.TransactionType
import com.fernwallet.wallet.RootViewModel.Companion.EXTRA_ADD_TRANSACTION_TYPE
import com.fernwallet.wallet.RootViewModel.Companion.requestedTransactionType
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.Test

/** SEC-05: the exported RootActivity reads its one extra defensively. */
class RequestedTransactionTypeTest {
    private fun intentWith(extra: String?) = mockk<Intent> {
        every { getStringExtra(EXTRA_ADD_TRANSACTION_TYPE) } returns extra
    }

    @Test
    fun `the names the shortcuts, widgets and tile send are read`() {
        TransactionType.entries.forEach { requestedTransactionType(intentWith(it.name)) shouldBe it }
    }

    @Test
    fun `anything else means no special start`() {
        requestedTransactionType(intentWith(null)) shouldBe null
        requestedTransactionType(intentWith("expense")) shouldBe null
        requestedTransactionType(intentWith("DROP TABLE")) shouldBe null
        requestedTransactionType(null) shouldBe null
    }

    @Test
    fun `extras that fail to unparcel don't crash the app`() {
        // What BadParcelableException or a ClassCastException from another app's extras look like here.
        val malformed = mockk<Intent> { every { getStringExtra(any()) } throws RuntimeException("bad parcel") }

        requestedTransactionType(malformed) shouldBe null
    }
}
