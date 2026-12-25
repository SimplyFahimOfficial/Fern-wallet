@file:Suppress("MagicNumber")

package com.fernwallet.domain.insights

import com.fernwallet.base.model.LoanRecordType
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.LoanDao
import com.fernwallet.data.db.dao.read.LoanRecordDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.entity.AccountTypeCreditCard
import com.fernwallet.data.insights.FlowRow
import com.fernwallet.data.insights.InsightsRepository
import com.fernwallet.data.model.LoanType
import com.fernwallet.data.repository.CreditCardRepository
import java.math.BigDecimal
import java.time.Duration
import javax.inject.Inject

/** How far back the trends go. */
enum class InsightsSpan(val months: Int?) { SixMonths(6), TwelveMonths(12), AllHistory(null) }

/** Everything the insights screen and the Reports card show, in [baseCurrency]. */
data class InsightsResult(
    val baseCurrency: String,
    val series: TrendSeries,
    val categories: CategoryComparison,
    /** Net worth today (the last point) with the unpaid planned transactions due in the next 30 days applied. */
    val netWorthAfterPlanned: BigDecimal,
    val plannedImpact: BigDecimal,
    val missingRates: List<String>,
    /** Currencies of loan records saved without a conversion; their loans are left out (see [TrendSeries]). */
    @Suppress("DataClassDefaultValues")
    val unconvertedLoanRecords: List<String> = emptyList(),
)

/**
 * Loads the trends from the ledger's tables with a handful of grouped statements (see `InsightsSql`) and builds
 * them with [InsightsCalculator]. Nothing here loads the transaction history: it reads one row per period,
 * account and kind. All reads are in one database transaction, so they agree with each other.
 */
class InsightsUseCase @Inject constructor(
    private val insights: InsightsRepository,
    private val accountDao: AccountDao,
    private val settingsDao: SettingsDao,
    private val creditCards: CreditCardRepository,
    private val loanDao: LoanDao,
    private val loanRecordDao: LoanRecordDao,
    private val exchangeRatesDao: ExchangeRatesDao,
    private val transactionRunner: DbTransactionRunner,
    private val timeProvider: TimeProvider,
) {
    suspend fun load(span: InsightsSpan, startDayOfMonth: Int, fallbackBaseCurrency: String): InsightsResult {
        val now = timeProvider.utcNow()
        val zone = timeProvider.getZoneId()
        return transactionRunner.run {
            val base = settingsDao.findFirstOrNull()?.currency?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                ?: fallbackBaseCurrency.trim().uppercase()
            val buckets = InsightPeriods.buckets(
                now = now,
                zone = zone,
                startDay = startDayOfMonth,
                months = span.months,
                first = if (span.months == null) insights.firstTransactionAt() else null,
            )
            val cards = creditCards.findAll().associateBy { it.accountId.value }
            val accounts = accountDao.findAll().map { entity ->
                val card = cards[entity.id]?.takeIf { entity.type == AccountTypeCreditCard }
                InsightAccount(
                    id = entity.id,
                    currency = entity.currency?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: base,
                    isCreditCard = entity.type == AccountTypeCreditCard,
                    includeInBalance = entity.includeInBalance,
                    cardOpening = card?.openingOutstanding,
                    cardOpeningAt = card?.openingDate?.atStartOfDay(zone)?.toInstant(),
                )
            }
            val rates = RateTable(
                base,
                exchangeRatesDao.findAllRates().filter { it.baseCurrency.equals(base, ignoreCase = true) }
                    .associate { it.currency to it.rate },
            )
            val loans = loans(base, zone, accounts)
            val flows = insights.flows(buckets, asOf = now)
            val series = InsightsCalculator.series(buckets, accounts, flows, loans, rates)
            val comparisonBuckets = buckets.takeLast(InsightsCalculator.Previous + 1).let { recent ->
                // The comparison needs the previous three periods even when the chart shows fewer.
                if (recent.size == InsightsCalculator.Previous + 1) {
                    recent
                } else {
                    InsightPeriods.buckets(
                    now,
                        zone,
                        startDayOfMonth,
                        InsightsCalculator.Previous + 1,
                        null,
                )
                }
            }
            val categories = InsightsCalculator.categoryComparison(
                buckets = comparisonBuckets,
                accounts = accounts,
                rows = insights.categoryFlows(comparisonBuckets, asOf = now),
                rates = rates,
                firstTransactionAt = insights.firstTransactionAt(),
            )
            val planned: List<FlowRow> = insights.planned(now.plus(Duration.ofDays(PlannedDays)))
            val impact = InsightsCalculator.plannedImpact(planned, accounts, rates)
            val net = series.points.last().netWorth
            InsightsResult(
                baseCurrency = base,
                series = series,
                categories = categories,
                netWorthAfterPlanned = net + impact,
                plannedImpact = impact,
                missingRates = (series.missingRates + categories.missingRates).distinct().sorted(),
                unconvertedLoanRecords = series.unconvertedLoanRecords,
            )
        }
    }

    private suspend fun loans(base: String, zone: java.time.ZoneId, accounts: List<InsightAccount>): List<InsightLoan> {
        val currencyOf = accounts.associate { it.id to it.currency }
        val records = loanRecordDao.findAll().groupBy { it.loanId }
        return loanDao.findAll().map { loan ->
            val currency = loan.accountId?.let(currencyOf::get) ?: base
            // Interest is paid, not principal: it never changes what is owed.
            val principalRecords = records[loan.id].orEmpty().filterNot { it.interest }
            val unconverted = principalRecords
                .filter { it.convertedAmount == null }
                // A record whose account is gone is in the base currency, as everywhere in the app (the account
                // can't be asked): without a stored conversion it is left out, never counted at its face value.
                .map { record -> record.accountId?.let(currencyOf::get) ?: base }
                .filter { it != currency }
                .distinct()
            InsightLoan(
                id = loan.id,
                borrowed = loan.type == LoanType.BORROW,
                currency = currency,
                // The loan's own date is local time; it is when the user says the loan was taken.
                startedAt = loan.dateTime?.atZone(zone)?.toInstant(),
                principal = loan.amount.toBigDecimal(),
                changes = principalRecords.map {
                    val amount = (it.convertedAmount ?: it.amount).toBigDecimal()
                    LoanChange(
                        at = it.dateTime,
                        delta = if (it.loanRecordType == LoanRecordType.INCREASE) amount else amount.negate(),
                    )
                },
                unconverted = unconverted,
            )
        }
    }

    private companion object {
        const val PlannedDays = 30L
    }
}
