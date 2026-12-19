package com.fernwallet.data.model.testing

import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.TransactionId
import java.util.UUID

object ModelFixtures {
    val AccountId = AccountId(UUID.randomUUID())
    val CategoryId = CategoryId(UUID.randomUUID())
    val TransactionId = TransactionId(UUID.randomUUID())
}
