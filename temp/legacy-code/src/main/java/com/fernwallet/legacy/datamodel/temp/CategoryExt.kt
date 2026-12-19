package com.fernwallet.legacy.datamodel.temp

import com.fernwallet.data.db.entity.CategoryEntity
import com.fernwallet.legacy.datamodel.Category

fun CategoryEntity.toLegacyDomain(): Category = Category(
    name = name,
    color = color,
    icon = icon,
    orderNum = orderNum,
    isSynced = isSynced,
    isDeleted = isDeleted,
    id = id
)
