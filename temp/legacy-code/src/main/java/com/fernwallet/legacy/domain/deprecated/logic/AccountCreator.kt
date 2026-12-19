package com.fernwallet.legacy.domain.deprecated.logic

import com.fernwallet.legacy.LogoutLogic
import androidx.compose.ui.graphics.toArgb
import arrow.core.raise.either
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.primitive.AssetCode
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.legacy.utils.ioThread
import com.fernwallet.wallet.domain.deprecated.logic.WalletAccountLogic
import com.fernwallet.wallet.domain.deprecated.logic.model.CreateAccountData
import com.fernwallet.wallet.domain.pure.util.nextOrderNum
import java.util.UUID
import javax.inject.Inject
import com.fernwallet.legacy.datamodel.Account as LegacyAccount

class AccountCreator @Inject constructor(
    private val accountLogic: WalletAccountLogic,
    private val accountDao: AccountDao,
    private val accountRepository: AccountRepository,
    private val currencyRepository: CurrencyRepository,
    private val logoutLogic: LogoutLogic,
) {

    suspend fun createAccount(
        data: CreateAccountData,
        since: Int = LogoutLogic.wipeCount.get(), // taken when the user's action started
        onRefreshUI: suspend () -> Unit
    ) {
        // Writes requested before "Delete all data" ran are dropped: they'd restore erased data.
        ioThread {
            val account = either {
                Account(
                    id = AccountId(value = UUID.randomUUID()),
                    name = NotBlankTrimmedString.from(data.name).bind(),
                    asset = AssetCode.from(data.currency).bind(),
                    color = ColorInt(data.color.toArgb()),
                    icon = data.icon?.let(IconAsset::from)?.getOrNull(),
                    includeInBalance = data.includeBalance,
                    orderNum = accountDao.findMaxOrderNum().nextOrderNum(),
                    appearance = data.appearance,
                )
            }.getOrNull() ?: return@ioThread
            logoutLogic.unlessWiping(since) { create(account, data) }
        }

        onRefreshUI()
    }

    private suspend fun create(account: Account, data: CreateAccountData) {
        accountRepository.save(account)

        val legacyAccount = LegacyAccount(
            name = data.name,
            currency = data.currency,
            color = data.color.toArgb(),
            icon = data.icon,
            includeInBalance = data.includeBalance,
            orderNum = accountDao.findMaxOrderNum().nextOrderNum(),
            isSynced = false,
            id = account.id.value
        )
        accountLogic.adjustBalance(
            account = legacyAccount,
            actualBalance = 0.0,
            newBalance = data.balance
        )
    }

    suspend fun editAccount(
        legacyAccount: LegacyAccount,
        newBalance: Double,
        since: Int = LogoutLogic.wipeCount.get(),
        onRefreshUI: suspend () -> Unit
    ) {
        val updatedLegacyAccount = legacyAccount.copy(
            isSynced = false
        )
        ioThread {
            val account = legacyAccount.toDomainAccount(currencyRepository).getOrNull()
                ?: return@ioThread
            logoutLogic.unlessWiping(since) {
                accountRepository.save(account)

                accountLogic.adjustBalance(
                    account = updatedLegacyAccount,
                    actualBalance = accountLogic.calculateAccountBalance(updatedLegacyAccount),
                    newBalance = newBalance
                )
            }
        }

        onRefreshUI()
    }
}
