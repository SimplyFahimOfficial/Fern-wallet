package com.fernwallet.legacy.domain.deprecated.logic.loantrasactions

import com.fernwallet.base.legacy.Theme
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.wallet.domain.deprecated.logic.currency.ExchangeRatesLogic
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** FIN-03 for loans: a record that cannot be converted is an error, never a null that is later counted 1:1. */
class LoanTransactionsCoreRateTest {
    private val settings = mockk<SettingsDao> {
        coEvery { findFirst() } returns SettingsEntity(
            theme = Theme.AUTO,
            currency = "USD",
            bufferAmount = 0.0,
            name = "",
        )
    }

    // One EUR is 1 / 0.9 USD. INR has no rate.
    private val rates = object : ExchangeRatesDao {
        override fun findAll(): Flow<List<ExchangeRateEntity>> = flowOf(emptyList())
        override suspend fun findAllRates(): List<ExchangeRateEntity> = emptyList()
        override suspend fun findByBaseCurrencyAndCurrency(baseCurrency: String, currency: String) =
            if (currency == "EUR") ExchangeRateEntity(baseCurrency, currency, 0.9) else null
    }

    private val core = LoanTransactionsCore(
        categoryRepository = mockk(relaxed = true),
        transactionDao = mockk(relaxed = true),
        fernContext = mockk(relaxed = true),
        loanRecordDao = mockk(relaxed = true),
        loanDao = mockk(relaxed = true),
        settingsDao = settings,
        accountsDao = mockk(relaxed = true),
        exchangeRatesLogic = ExchangeRatesLogic(rates),
        transactionRepo = mockk(relaxed = true),
        transactionMapper = mockk(relaxed = true),
        writeLoanRecordDao = mockk(relaxed = true),
        writeLoanDao = mockk(relaxed = true),
        timeProvider = mockk(relaxed = true),
    )

    private val dollars = Account(name = "Dollars", color = 0, currency = "USD")
    private val euros = Account(name = "Euros", color = 0, currency = "EUR")
    private val rupees = Account(name = "Rupees", color = 0, currency = "INR")
    private val accounts = listOf(dollars, euros, rupees)

    private suspend fun convert(recordAccount: Account, amount: Double = 90.0) = core.computeConvertedAmount(
        oldLoanRecordAccountId = null,
        oldLonRecordConvertedAmount = null,
        oldLoanRecordAmount = 0.0,
        newLoanRecordAccountID = recordAccount.id,
        newLoanRecordAmount = amount,
        loanAccountId = dollars.id,
        accounts = accounts,
    )

    @Test
    fun `a record in the loan currency stores no conversion`() = runTest {
        convert(dollars) shouldBe null
    }

    @Test
    fun `a record in another currency is converted with the saved rate`() = runTest {
        convert(euros)!! shouldBe (100.0 plusOrMinus 1e-9)
    }

    @Test
    fun `a record whose currency has no rate is refused and names the pair`() = runTest {
        val error = shouldThrow<MissingLoanRateException> { convert(rupees) }

        error.from shouldBe "INR"
        error.to shouldBe "USD"
    }
}
