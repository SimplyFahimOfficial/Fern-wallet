package com.fernwallet.legacy.domain.action.exchange

import com.fernwallet.data.db.dao.fake.FakeAccountDao
import com.fernwallet.data.db.dao.fake.FakeExchangeRatesDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.AccountTypeAsset
import com.fernwallet.data.db.entity.AccountTypeCreditCard
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.Test

class MissingRateCurrenciesTest {
    private val rates = mapOf("EUR" to 0.92, "INR" to 0.0, "BTC" to Double.NaN)

    @Test
    fun `lists currencies without a usable rate from the base, once, sorted`() = runTest {
        missingRateCurrencies("USD", listOf("eur", "INR", "BTC", "JPY", "JPY", null, "USD", " ")) { base, c ->
            rates[c].takeIf { base == "USD" }
        } shouldBe listOf("BTC", "INR", "JPY")
    }

    @Test
    fun `nothing is missing when every account is in the base currency or has a rate`() = runTest {
        missingRateCurrencies("USD", listOf(null, "USD", "EUR")) { _, c -> rates[c] } shouldBe emptyList()
    }
}

class MissingExchangeRatesActTest {
    private fun account(
        currency: String,
        inBalance: Boolean = true,
        type: String = AccountTypeAsset,
        deleted: Boolean = false,
    ) = AccountEntity(
        name = currency + type,
        currency = currency,
        color = 0,
        includeInBalance = inBalance,
        type = type,
        isDeleted = deleted,
    )

    @Test
    fun `only accounts that feed the totals are reported`() = runTest {
        val accounts = FakeAccountDao().apply {
            save(account("EUR"))
            save(account("JPY", inBalance = false)) // excluded: in no total
            save(account("CHF", inBalance = false, type = AccountTypeCreditCard)) // its spending still counts
            save(account("BTC", deleted = true))
        }

        val act = MissingExchangeRatesAct(accounts, FakeExchangeRatesDao())
        act("USD") shouldBe listOf("CHF", "EUR")
        // Accounts shows a total with the excluded accounts too, so its notice names them (not deleted ones).
        act("USD", withExcluded = true) shouldBe listOf("CHF", "EUR", "JPY")
    }
}
