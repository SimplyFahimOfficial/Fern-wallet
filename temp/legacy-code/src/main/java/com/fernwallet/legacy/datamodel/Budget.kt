@file:Suppress("DataClassDefaultValues")

package com.fernwallet.legacy.datamodel

import androidx.compose.runtime.Immutable
import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.data.db.entity.BudgetPeriodMonth
import java.time.Instant
import java.util.UUID
import timber.log.Timber

@Deprecated("Legacy data model. Will be deleted")
@Immutable
data class Budget(
    val name: String,
    val amount: Double,

    val categoryIdsSerialized: String?,
    val accountIdsSerialized: String?,

    val isSynced: Boolean = false,
    val isDeleted: Boolean = false,

    val orderId: Double,
    /** A [com.fernwallet.data.db.entity.BudgetEntity.period] name: MONTH, WEEK or YEAR. */
    val period: String = BudgetPeriodMonth,
    val createdAt: Instant? = null,
    val id: UUID = UUID.randomUUID()
) {
    fun toEntity(): BudgetEntity = BudgetEntity(
        name = name,
        amount = amount,
        categoryIdsSerialized = categoryIdsSerialized,
        accountIdsSerialized = accountIdsSerialized,
        isSynced = isSynced,
        isDeleted = isDeleted,
        orderId = orderId,
        period = period,
        createdAt = createdAt,
        id = id,
    )

    companion object {
        fun serialize(ids: List<UUID>): String {
            return ids.joinToString(separator = ",")
        }
    }

    fun parseCategoryIds(): List<UUID> {
        return parseIdsString(categoryIdsSerialized)
    }

    fun parseAccountIds(): List<UUID> {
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

    fun validate(): Boolean {
        return name.isNotEmpty() && amount > 0.0
    }
}
