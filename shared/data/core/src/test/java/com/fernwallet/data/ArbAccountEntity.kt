package com.fernwallet.data

import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.model.testing.colorInt
import com.fernwallet.data.model.testing.iconAsset
import com.fernwallet.data.model.testing.maybe
import com.fernwallet.data.model.testing.notBlankTrimmedString
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.of
import io.kotest.property.arbitrary.removeEdgecases
import io.kotest.property.arbitrary.string
import io.kotest.property.arbitrary.uuid

fun Arb.Companion.invalidAccountEntity(): Arb<AccountEntity> = arbitrary {
    val validEntity = validAccountEntity().bind()
    // A blank name is only a label (it reads as "Unnamed account"); a deleted row is what's refused.
    validEntity.copy(
        name = Arb.of("", " ", "  ", "Cash").bind(),
        isDeleted = true,
    )
}

fun Arb.Companion.validAccountEntity(): Arb<AccountEntity> = arbitrary {
    AccountEntity(
        name = Arb.notBlankTrimmedString().bind().value,
        currency = Arb.maybe(Arb.string()).bind(),
        color = Arb.colorInt().bind().value,
        icon = Arb.iconAsset().bind().id,
        orderNum = Arb.double().removeEdgecases().bind(),
        includeInBalance = Arb.boolean().bind(),
        isSynced = Arb.boolean().bind(),
        isDeleted = false,
        id = Arb.uuid().bind()
    )
}