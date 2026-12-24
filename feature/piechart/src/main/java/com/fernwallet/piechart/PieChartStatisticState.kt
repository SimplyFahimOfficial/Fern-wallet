package com.fernwallet.piechart

import androidx.compose.runtime.Immutable
import com.fernwallet.base.legacy.Transaction
import com.fernwallet.base.model.TransactionType
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.wallet.ui.theme.modal.ChoosePeriodModalData
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.util.UUID

@Immutable
data class PieChartStatisticState(
    val transactionType: TransactionType,
    val period: TimePeriod,
    val baseCurrency: String,
    val totalAmount: Double,
    val categoryAmounts: ImmutableList<CategoryAmount>,
    val selectedCategory: SelectedCategory?,
    val accountIdFilterList: ImmutableList<UUID>,
    val showCloseButtonOnly: Boolean,
    val filterExcluded: Boolean,
    val transactions: ImmutableList<Transaction>,
    val choosePeriodModal: ChoosePeriodModalData?,
    /** False until the first calculation finished, so an empty list isn't shown as "nothing here" while loading. */
    val loaded: Boolean,
    /** Account currencies without an exchange rate: their amounts are left out of the chart (FIN-03). */
    val missingRates: ImmutableList<String> = persistentListOf(),
)
