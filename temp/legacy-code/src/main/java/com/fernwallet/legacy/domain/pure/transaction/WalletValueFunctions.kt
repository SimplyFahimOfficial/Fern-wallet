package com.fernwallet.wallet.domain.pure.transaction

import arrow.core.toOption
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Expense
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.Transfer
import com.fernwallet.data.temp.migration.getAccountId
import com.fernwallet.frp.SideEffect
import com.fernwallet.legacy.datamodel.Account
import com.fernwallet.wallet.domain.pure.exchange.ExchangeData
import com.fernwallet.wallet.domain.pure.exchange.ExchangeEffect
import com.fernwallet.wallet.domain.pure.exchange.LegacyExchangeTrns
import com.fernwallet.wallet.domain.pure.exchange.exchangeInBaseCurrency
import java.math.BigDecimal

object WalletValueFunctions {
    data class Argument(
        val accounts: List<Account>,
        val baseCurrency: String,

        @SideEffect
        val exchange: ExchangeEffect
    )

    suspend fun income(
        transaction: Transaction,
        arg: Argument
    ): BigDecimal = with(transaction) {
        when (this) {
            is Income -> exchangeInBaseCurrency(
                transaction = this,
                accounts = arg.accounts,
                baseCurrency = arg.baseCurrency,
                exchange = arg.exchange
            )

            else -> BigDecimal.ZERO
        }
    }

    suspend fun transferIncome(
        transaction: Transaction,
        arg: Argument
    ): BigDecimal = with(transaction) {
        val condition = arg.accounts.any { it.id == (this as? Transfer)?.toAccount?.value }
        if (!condition) {
            return BigDecimal.ZERO
        }

        when (this) {
            // What arrived (toValue), in the currency of the account it arrived in. Converting the amount that
            // left, in the sender's currency, gave a wrong figure for a transfer with a fee, a custom rate or a
            // sender outside the selection. The legacy twin below has always done it this way ("Do not remove copy()").
            is Transfer -> arg.exchange(
                ExchangeData(
                    baseCurrency = arg.baseCurrency,
                    fromCurrency = (arg.accounts.find { it.id == toAccount.value }?.currency ?: arg.baseCurrency)
                        .toOption(),
                    toCurrency = arg.baseCurrency,
                ),
                toValue.amount.value.toBigDecimal(),
            ).getOrNull() ?: BigDecimal.ZERO // no usable rate: left out; the screen shows the notice (FIN-03)

            else -> BigDecimal.ZERO
        }
    }

    suspend fun expense(
        transaction: Transaction,
        arg: Argument
    ): BigDecimal = with(transaction) {
        when (this) {
            is Expense -> exchangeInBaseCurrency(
                transaction = this,
                accounts = arg.accounts,
                baseCurrency = arg.baseCurrency,
                exchange = arg.exchange
            )

            else -> BigDecimal.ZERO
        }
    }

    suspend fun transferExpenses(
        transaction: Transaction,
        arg: Argument
    ): BigDecimal = with(transaction) {
        val condition = arg.accounts.any { it.id == this.getAccountId() }
        if (!condition) {
            return BigDecimal.ZERO
        }
        when (this) {
            is Transfer -> exchangeInBaseCurrency(
                transaction = this,
                accounts = arg.accounts,
                baseCurrency = arg.baseCurrency,
                exchange = arg.exchange
            )

            else -> BigDecimal.ZERO
        }
    }
}

@Deprecated("Uses legacy Transaction")
object WalletValueFunctionsLegacy {
    data class Argument(
        val accounts: List<Account>,
        val baseCurrency: String,

        @SideEffect
        val exchange: ExchangeEffect
    )

    suspend fun income(
        transaction: com.fernwallet.base.legacy.Transaction,
        arg: Argument
    ): BigDecimal = with(transaction) {
        when (type) {
            TransactionType.INCOME -> LegacyExchangeTrns.exchangeInBaseCurrency(
                transaction = this,
                accounts = arg.accounts,
                baseCurrency = arg.baseCurrency,
                exchange = arg.exchange
            )

            else -> BigDecimal.ZERO
        }
    }

    suspend fun transferIncome(
        transaction: com.fernwallet.base.legacy.Transaction,
        arg: Argument
    ): BigDecimal = with(transaction) {
        val condition = arg.accounts.any { it.id == this.toAccountId }
        when {
            type == TransactionType.TRANSFER && condition ->
                LegacyExchangeTrns.exchangeInBaseCurrency(
                    transaction = this.copy(
                        amount = this.toAmount,
                        accountId = this.toAccountId ?: this.accountId
                    ), // Do not remove copy()
                    accounts = arg.accounts,
                    baseCurrency = arg.baseCurrency,
                    exchange = arg.exchange
                )

            else -> BigDecimal.ZERO
        }
    }

    suspend fun expense(
        transaction: com.fernwallet.base.legacy.Transaction,
        arg: Argument
    ): BigDecimal = with(transaction) {
        when (type) {
            TransactionType.EXPENSE -> LegacyExchangeTrns.exchangeInBaseCurrency(
                transaction = this,
                accounts = arg.accounts,
                baseCurrency = arg.baseCurrency,
                exchange = arg.exchange
            )

            else -> BigDecimal.ZERO
        }
    }

    suspend fun transferExpenses(
        transaction: com.fernwallet.base.legacy.Transaction,
        arg: Argument
    ): BigDecimal = with(transaction) {
        val condition = arg.accounts.any { it.id == this.accountId }
        when {
            type == TransactionType.TRANSFER && condition -> LegacyExchangeTrns.exchangeInBaseCurrency(
                transaction = this,
                accounts = arg.accounts,
                baseCurrency = arg.baseCurrency,
                exchange = arg.exchange
            )

            else -> BigDecimal.ZERO
        }
    }
}
