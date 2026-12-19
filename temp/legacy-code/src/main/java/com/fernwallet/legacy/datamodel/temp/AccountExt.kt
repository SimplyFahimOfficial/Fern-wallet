package com.fernwallet.legacy.datamodel.temp

import com.fernwallet.data.repository.mapper.appearance
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.repository.mapper.accountTypeFromEntity
import com.fernwallet.legacy.datamodel.Account

fun AccountEntity.toLegacyDomain(): Account = Account(
    name = name,
    currency = currency,
    color = color,
    icon = icon,
    orderNum = orderNum,
    includeInBalance = includeInBalance,
    type = accountTypeFromEntity(type),
    appearance = appearance(),
    isSynced = isSynced,
    isDeleted = isDeleted,
    id = id
)
