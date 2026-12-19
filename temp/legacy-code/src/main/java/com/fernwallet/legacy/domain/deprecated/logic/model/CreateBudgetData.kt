@file:Suppress("DataClassDefaultValues")

package com.fernwallet.wallet.domain.deprecated.logic.model

data class CreateBudgetData(
    val name: String,
    val amount: Double,
    val categoryIdsSerialized: String,
    val accountIdsSerialized: String,
    /** MONTH, WEEK or YEAR. */
    val period: String = "MONTH",
)
