@file:Suppress("MagicNumber")

package com.fernwallet.domain.budget

import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.insights.InsightsRepository
import com.fernwallet.domain.insights.RateTable
import java.time.DayOfWeek
import java.util.UUID
import javax.inject.Inject

/** Where one budget stands now, and how its earlier periods ended (newest first). */
data class BudgetProgress(val current: BudgetResult, val history: List<BudgetResult>)

/**
 * The progress of every budget (NEW-08): for each period kind in use, one grouped query of the expenses of the
 * periods shown (see `InsightsSql.categoryFlows`), shared by every budget of that kind and cached until a write.
 * Before, each budget loaded the whole month's transactions again.
 */
class BudgetProgressUseCase @Inject constructor(
    private val insights: InsightsRepository,
    private val accountDao: AccountDao,
    private val settingsDao: SettingsDao,
    private val exchangeRatesDao: ExchangeRatesDao,
    private val transactionRunner: DbTransactionRunner,
    private val timeProvider: TimeProvider,
) {
    suspend fun load(
        budgets: List<BudgetDefinition>,
        baseCurrency: String,
        startDayOfMonth: Int,
        firstDayOfWeek: DayOfWeek,
    ): Map<UUID, BudgetProgress> = transactionRunner.run {
        if (budgets.isEmpty()) return@run emptyMap()
        val now = timeProvider.utcNow()
        val zone = timeProvider.getZoneId()
        val base = settingsDao.findFirstOrNull()?.currency?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
            ?: baseCurrency.trim().uppercase()
        val currencies = accountDao.findAll().associate { account ->
            account.id to (account.currency?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: base)
        }
        val rates = RateTable(
            base,
            exchangeRatesDao.findAllRates().filter { it.baseCurrency.equals(base, ignoreCase = true) }
                .associate { it.currency to it.rate },
        )
        val result = HashMap<UUID, BudgetProgress>()
        budgets.groupBy { it.period }.forEach { (period, group) ->
            val periods = BudgetPeriods.lastPeriods(
                period,
                now,
                previousPeriods(period),
                startDayOfMonth,
                firstDayOfWeek,
                zone
            )
            val rows = insights.categoryFlows(periods)
            for (budget in group) {
                result[budget.id] = BudgetProgress(
                    current = BudgetCalculator.result(budget, periods.last(), rows, currencies, rates),
                    history = BudgetCalculator.history(budget, periods, rows, currencies, rates),
                )
            }
        }
        result
    }

    companion object {
        /** How many finished periods the history shows. */
        fun previousPeriods(period: BudgetPeriod): Int = if (period == BudgetPeriod.YEAR) 3 else 6
    }
}
