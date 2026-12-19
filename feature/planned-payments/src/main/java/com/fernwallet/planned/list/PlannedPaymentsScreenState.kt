package com.fernwallet.planned.list

import com.fernwallet.data.model.Category
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.legacy.datamodel.PlannedPaymentRule
import com.fernwallet.wallet.domain.deprecated.logic.RecurringSummary
import kotlinx.collections.immutable.ImmutableList
import javax.annotation.concurrent.Immutable

@Immutable
data class PlannedPaymentsScreenState(
    val currency: String,
    val categories: ImmutableList<Category>,
    val accounts: ImmutableList<Account>,
    val oneTimePlannedPayment: ImmutableList<PlannedPaymentRule>,
    val oneTimeIncome: Double,
    val oneTimeExpenses: Double,
    val recurringPlannedPayment: ImmutableList<PlannedPaymentRule>,
    val recurringIncome: Double,
    val recurringExpenses: Double,
    val isOneTimePaymentsExpanded: Boolean,
    val isRecurringPaymentsExpanded: Boolean,
    /** Currencies without a usable rate, left out of these totals (FIN-03). */
    val missingRates: ImmutableList<String>,
    val summary: RecurringSummary?,
)
