package com.fernwallet.home

import androidx.compose.runtime.Immutable
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.legacy.TransactionHistoryItem
import com.fernwallet.home.customerjourney.CustomerJourneyCardModel
import com.fernwallet.legacy.data.AppBaseData
import com.fernwallet.legacy.data.BufferInfo
import com.fernwallet.legacy.data.LegacyDueSection
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.wallet.domain.pure.data.IncomeExpensePair
import kotlinx.collections.immutable.ImmutableList
import java.math.BigDecimal

@Immutable
data class HomeState(
    val theme: Theme,
    val name: String,

    val period: TimePeriod,
    val baseData: AppBaseData,

    val history: ImmutableList<TransactionHistoryItem>,
    val stats: IncomeExpensePair,

    val balance: BigDecimal,

    val buffer: BufferInfo,

    val upcoming: LegacyDueSection,
    val overdue: LegacyDueSection,

    val customerJourneyCards: ImmutableList<CustomerJourneyCardModel>,
    val hideBalance: Boolean,
    val hideIncome: Boolean,
    val expanded: Boolean,
    /** The savings goal is reached and this goal amount hasn't been celebrated yet. */
    val celebrateSavingsGoal: Boolean,
    /** Which Help & Support / Support My Work cards the more menu shows. */
    val supportCards: SupportCardsUi,
    /** The first reload has finished (an empty period is a loaded Home too). */
    val isLoaded: Boolean,
    /** Account currencies the totals can't convert: no exchange rate (FIN-03). */
    val missingRates: ImmutableList<String>,
)
