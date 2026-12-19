package com.fernwallet.legacy.datamodel.temp

import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.legacy.datamodel.Settings

fun SettingsEntity.toLegacyDomain(): Settings = Settings(
    theme = theme,
    baseCurrency = currency,
    bufferAmount = bufferAmount.toBigDecimal(),
    name = name,
    id = id
)
