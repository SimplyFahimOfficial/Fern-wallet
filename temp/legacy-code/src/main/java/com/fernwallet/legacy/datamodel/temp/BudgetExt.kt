package com.fernwallet.legacy.datamodel.temp

import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.legacy.datamodel.Budget
import java.util.UUID
import timber.log.Timber

fun BudgetEntity.toLegacyDomain(): Budget = Budget(
    name = name,
    amount = amount,
    categoryIdsSerialized = categoryIdsSerialized,
    accountIdsSerialized = accountIdsSerialized,
    isSynced = isSynced,
    isDeleted = isDeleted,
    orderId = orderId,
    period = period,
    createdAt = createdAt,
    id = id
)

fun serialize(ids: List<UUID>): String {
    return ids.joinToString(separator = ",")
}

fun budgetType(categoriesCount: Int): String {
    return when (categoriesCount) {
        0 -> "Total Budget"
        1 -> "Category Budget"
        else -> "Multi-Category ($categoriesCount) Budget"
    }
}

fun BudgetEntity.parseCategoryIds(): List<UUID> {
    return parseIdsString(categoryIdsSerialized)
}

fun BudgetEntity.parseAccountIds(): List<UUID> {
    return parseIdsString(accountIdsSerialized)
}

private fun parseIdsString(idsString: String?): List<UUID> {
    return try {
        if (idsString == null) return emptyList()

        idsString
            .split(",")
            .map { UUID.fromString(it) }
    } catch (e: Exception) {
        Timber.e(e)
        emptyList()
    }
}

fun BudgetEntity.validate(): Boolean {
    return name.isNotEmpty() && amount > 0.0
}
