package com.fernwallet.legacy.domain.deprecated.logic.loantrasactions

import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.LoanRecordType
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.LoanRecordDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.write.WriteLoanRecordDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.LoanRecordEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.wallet.domain.deprecated.logic.currency.ExchangeRatesLogic
import com.fernwallet.wallet.domain.deprecated.logic.loantrasactions.LTLoanMapper
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import java.util.UUID

/**
 * FIN-03: when a loan changes to another currency, every stored conversion was into the old one, so each record is
 * converted again (a record in a third currency used to keep its old conversion). One without a rate refuses the
 * change before anything is written.
 */
class LoanCurrencyChangeTest {
    private val usd = AccountEntity(name = "Dollars", currency = "USD", color = 0)
    private val eur = AccountEntity(name = "Euros", currency = "EUR", color = 0)
    private val gbp = AccountEntity(name = "Pounds", currency = "GBP", color = 0)
    private val inr = AccountEntity(name = "Rupees", currency = "INR", color = 0)
    private val otherDollars = AccountEntity(name = "More dollars", currency = "USD", color = 0)

    private val saved = slot<List<LoanRecordEntity>>()
    private val writer = mockk<WriteLoanRecordDao>(relaxed = true) {
        coEvery { saveMany(capture(saved)) } returns Unit
    }

    // Base USD. One USD is 0.9 EUR and 0.8 GBP; INR has no rate.
    private val rates = object : ExchangeRatesDao {
        override fun findAll(): Flow<List<ExchangeRateEntity>> = flowOf(emptyList())
        override suspend fun findAllRates(): List<ExchangeRateEntity> = emptyList()
        override suspend fun findByBaseCurrencyAndCurrency(baseCurrency: String, currency: String) =
            when (currency) {
                "EUR" -> ExchangeRateEntity(baseCurrency, currency, 0.9)
                "GBP" -> ExchangeRateEntity(baseCurrency, currency, 0.8)
                else -> null
            }
    }

    private fun mapper(records: List<LoanRecordEntity>) = LTLoanMapper(
        LoanTransactionsCore(
            categoryRepository = mockk(relaxed = true),
            transactionDao = mockk(relaxed = true),
            fernContext = mockk(relaxed = true),
            loanRecordDao = mockk<LoanRecordDao> { coEvery { findAllByLoanId(any()) } returns records },
            loanDao = mockk(relaxed = true),
            settingsDao = mockk<SettingsDao> {
                coEvery { findFirst() } returns
                    SettingsEntity(theme = Theme.AUTO, currency = "USD", bufferAmount = 0.0, name = "")
            },
            accountsDao = mockk<AccountDao> {
                coEvery { findAll(any()) } returns listOf(usd, eur, gbp, inr, otherDollars)
            },
            exchangeRatesLogic = ExchangeRatesLogic(rates),
            transactionRepo = mockk(relaxed = true),
            transactionMapper = mockk(relaxed = true),
            writeLoanRecordDao = writer,
            writeLoanDao = mockk(relaxed = true),
            timeProvider = mockk(relaxed = true),
        )
    )

    private fun record(account: AccountEntity, amount: Double, converted: Double?, loan: UUID) =
        LoanRecordEntity(
            loanId = loan,
            amount = amount,
            dateTime = Instant.EPOCH,
            accountId = account.id,
            convertedAmount = converted,
            loanRecordType = LoanRecordType.DECREASE,
        )

    @Test
    fun `a record in a third currency is converted into the new loan currency`() = runTest {
        val loan = UUID.randomUUID()
        // 40 GBP, stored as 50 USD for the old USD loan. The loan becomes a EUR loan: 40 GBP is 45 EUR.
        val records = listOf(record(gbp, 40.0, 50.0, loan), record(usd, 10.0, null, loan))

        mapper(records).recalculateLoanRecords(oldLoanAccountId = usd.id, newLoanAccountId = eur.id, loanId = loan)

        val byAccount = saved.captured.associateBy { it.accountId }
        byAccount.getValue(gbp.id).convertedAmount!! shouldBe (45.0 plusOrMinus 1e-9)
        // 10 USD was in the old loan currency (no conversion); in a EUR loan it needs one: 9 EUR.
        byAccount.getValue(usd.id).convertedAmount!! shouldBe (9.0 plusOrMinus 1e-9)
    }

    @Test
    fun `a record without a rate refuses the change and nothing is written`() = runTest {
        val loan = UUID.randomUUID()
        val records = listOf(record(gbp, 40.0, 50.0, loan), record(inr, 100.0, 1.2, loan))

        val error = shouldThrow<MissingLoanRateException> {
            mapper(records).recalculateLoanRecords(oldLoanAccountId = usd.id, newLoanAccountId = eur.id, loanId = loan)
        }

        error.from shouldBe "INR"
        error.to shouldBe "EUR"
        coVerify(exactly = 0) { writer.saveMany(any()) }
    }

    @Test
    fun `a change within one currency leaves the stored conversions alone`() = runTest {
        val loan = UUID.randomUUID()
        mapper(listOf(record(gbp, 40.0, 50.0, loan)))
            .recalculateLoanRecords(oldLoanAccountId = usd.id, newLoanAccountId = otherDollars.id, loanId = loan)

        coVerify(exactly = 0) { writer.saveMany(any()) }
    }
}
