package com.fernwallet.data.db.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.fernwallet.base.kotlinxserilzation.KSerializerInstant
import com.fernwallet.base.kotlinxserilzation.KSerializerUUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.*

@Suppress("DataClassDefaultValues")
@Keep
@Serializable
@Entity(tableName = "budgets")
data class BudgetEntity(
    @SerialName("name")
    val name: String,
    @SerialName("amount")
    val amount: Double,

    @SerialName("categoryIdsSerialized")
    val categoryIdsSerialized: String?,
    @SerialName("accountIdsSerialized")
    val accountIdsSerialized: String?,

    @Deprecated("Obsolete field used for cloud sync. Can't be deleted because of backwards compatibility")
    @SerialName("isSynced")
    val isSynced: Boolean = false,
    @Deprecated("Obsolete field used for cloud sync. Can't be deleted because of backwards compatibility")
    @SerialName("isDeleted")
    val isDeleted: Boolean = false,

    @SerialName("orderId")
    val orderId: Double,

    /**
     * How long a budget lasts: "MONTH" (following the start day of the month setting), "WEEK" or "YEAR" (NEW-08). Older
     * databases and backups have none and read as "MONTH", which is what a budget always was. A value this version
     * doesn't know is read as "MONTH" too.
     */
    @SerialName("period")
    @ColumnInfo(defaultValue = BudgetPeriodMonth)
    val period: String = BudgetPeriodMonth,
    /** When the budget was made: its history starts there. Null for budgets from before it was recorded (DB 134). */
    @SerialName("createdAt")
    @Serializable(with = KSerializerInstant::class)
    val createdAt: Instant? = null,
    @PrimaryKey
    @SerialName("id")
    @Serializable(with = KSerializerUUID::class)
    val id: UUID = UUID.randomUUID()
)

const val BudgetPeriodMonth = "MONTH"
