package com.fernwallet.legacy.datamodel

import com.fernwallet.data.repository.mapper.AccountMapper
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.repository.mapper.withAppearance
import androidx.compose.runtime.Immutable
import arrow.core.Either
import arrow.core.raise.either
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.AccountType
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.repository.CurrencyRepository
import java.util.UUID
import com.fernwallet.data.model.Account as DomainAccount

@Deprecated("Legacy data model. Will be deleted")
@Immutable
@Suppress("DataClassDefaultValues") // type defaults to ASSET so existing accounts stay unchanged
data class Account(
    val name: String,
    val color: Int,
    val currency: String? = null,
    val icon: String? = null,
    val orderNum: Double = 0.0,
    val includeInBalance: Boolean = true,
    val type: AccountType = AccountType.ASSET,
    val appearance: AccountAppearance = AccountAppearance.Default,

    val isSynced: Boolean = false,
    val isDeleted: Boolean = false,

    val id: UUID = UUID.randomUUID()
) {
    fun toEntity(): AccountEntity = AccountEntity(
        name = name,
        currency = currency,
        color = color,
        icon = icon,
        orderNum = orderNum,
        includeInBalance = includeInBalance,
        type = type.name,
        isSynced = isSynced,
        isDeleted = isDeleted,
        id = id
    ).withAppearance(appearance)

    @Suppress("DataClassFunctions")
    suspend fun toDomainAccount(
        currencyRepository: CurrencyRepository
    ): Either<String, DomainAccount> {
        return either {
            Account(
                id = AccountId(id),
                // Same rule as AccountMapper: a blank stored name only loses its label.
                name = NotBlankTrimmedString.from(name).getOrNull() ?: AccountMapper.UnnamedAccount,
                asset = currency?.let(AssetCode::from)?.bind()
                    ?: currencyRepository.getBaseCurrency(),
                color = ColorInt(color),
                icon = icon?.let(IconAsset::from)?.getOrNull(),
                includeInBalance = includeInBalance,
                orderNum = orderNum,
                type = type,
                appearance = appearance,
            )
        }
    }
}
