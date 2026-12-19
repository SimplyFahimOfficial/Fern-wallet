package com.fernwallet.domain.creditcard

import com.fernwallet.base.time.INSTANT_MIN_SAFE
import com.fernwallet.base.time.TimeConverter
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.AccountType
import com.fernwallet.data.model.Expense
import com.fernwallet.data.model.Income
import com.fernwallet.data.model.Transaction
import com.fernwallet.data.model.Transfer
import com.fernwallet.data.model.creditcard.CreditCard
import com.fernwallet.data.model.creditcard.StatementOverride
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.data.repository.TransactionRepository
import javax.inject.Inject

/** A card account with its details and calculated billing state. */
data class CreditCardWithOverview(
    val account: Account,
    val card: CreditCard,
    val overview: CardOverview,
    val transactions: List<Transaction>,
)

class CreditCardOverviewUseCase @Inject constructor(
    private val accountRepository: AccountRepository,
    private val creditCardRepository: CreditCardRepository,
    private val transactionRepository: TransactionRepository,
    private val timeProvider: TimeProvider,
    private val timeConverter: TimeConverter,
) {
    suspend fun load(accountId: AccountId): CreditCardWithOverview? {
        val account = accountRepository.findById(accountId)?.takeIf { it.type == AccountType.CREDIT_CARD }
        val card = account?.let { creditCardRepository.findByAccountId(accountId) }
        return if (account != null && card != null) calculate(account, card) else null
    }

    suspend fun loadAll(): List<CreditCardWithOverview> =
        loadAll(accountRepository.findAll(), creditCardRepository.findAll(), history = null)

    /**
     * The cards of [accounts] and [cards] that a caller already read together with the settled
     * transactions up to now ([history], the ledger's), so the tiles agree with its totals and nothing
     * is queried again per card (a card's statement overrides are still read per card).
     */
    suspend fun loadAll(
        accounts: List<Account>,
        cards: List<CreditCard>,
        history: List<Transaction>?,
    ): List<CreditCardWithOverview> {
        val byAccount = cards.associateBy { it.accountId }
        return accounts
            .filter { it.type == AccountType.CREDIT_CARD }
            .mapNotNull { account -> byAccount[account.id]?.let { calculate(account, it, history = history) } }
    }

    /**
     * The statement as it would be calculated if [proposed] were saved, with every other saved
     * override unchanged, or null if it wouldn't be a closed statement then (or the card is gone).
     * An issuer date can change which cycles exist, so the only reliable check is to calculate.
     */
    suspend fun previewStatement(accountId: AccountId, proposed: StatementOverride): CardStatement? {
        val account = accountRepository.findById(accountId)?.takeIf { it.type == AccountType.CREDIT_CARD }
        val card = account?.let { creditCardRepository.findByAccountId(accountId) } ?: return null
        val preview = calculate(account, card) { saved ->
            saved.filterNot { it.nominalClosingDate == proposed.nominalClosingDate } + proposed
        }
        return preview.overview.statements.firstOrNull { it.nominalClosingDate == proposed.nominalClosingDate }
    }

    private suspend fun calculate(
        account: Account,
        card: CreditCard,
        history: List<Transaction>? = null,
        withOverrides: (List<StatementOverride>) -> List<StatementOverride> = { it },
    ): CreditCardWithOverview {
        // Same window as the account balance (CalcAccBalanceAct, Ledger): settled transactions up to now.
        val transactions = if (history != null) {
            history.filter { it.touches(account.id) }
        } else {
            val now = timeProvider.utcNow()
            transactionRepository.findAllByAccountAndBetween(account.id, INSTANT_MIN_SAFE, now) +
                transactionRepository.findAllToAccountAndBetween(account.id, INSTANT_MIN_SAFE, now)
        }.distinctBy { it.id }
            .sortedByDescending { it.time }
        val ledger = CardLedger.entries(account.id, transactions) { instant ->
            with(timeConverter) { instant.toLocalDate() }
        }
        val overrides = withOverrides(creditCardRepository.findStatementOverrides(account.id))
        val overview = CreditCardCalculator.overview(
            card = card,
            ledger = ledger,
            overrides = overrides,
            today = timeProvider.localDateNow(),
        )
        return CreditCardWithOverview(account, card, overview, transactions)
    }
}

private fun Transaction.touches(account: AccountId): Boolean = when (this) {
    is Income -> this.account == account
    is Expense -> this.account == account
    is Transfer -> fromAccount == account || toAccount == account
}
