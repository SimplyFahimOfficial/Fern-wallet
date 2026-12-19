package com.fernwallet.data.db.entity

import androidx.annotation.Keep
import androidx.room.Entity
import com.fernwallet.base.kotlinxserilzation.KSerializerInstant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

@Suppress("DataClassDefaultValues") // older JSON and callers have no updatedAt
@Keep
@Serializable
@Entity(tableName = "exchange_rates", primaryKeys = ["baseCurrency", "currency"])
data class ExchangeRateEntity(
    @SerialName("baseCurrency")
    val baseCurrency: String,
    @SerialName("currency")
    val currency: String,
    @SerialName("rate")
    val rate: Double,
    @SerialName("manualOverride")
    val manualOverride: Boolean = false,
    /** When the user last saved this rate. Null for rates stored before it was recorded (DB 133). */
    @SerialName("updatedAt")
    @Serializable(with = KSerializerInstant::class)
    val updatedAt: Instant? = null,
)
