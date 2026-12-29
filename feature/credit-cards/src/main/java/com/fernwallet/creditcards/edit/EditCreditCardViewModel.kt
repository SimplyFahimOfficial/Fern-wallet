package com.fernwallet.creditcards.edit

import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.time.INSTANT_MAX_SAFE
import com.fernwallet.base.time.INSTANT_MIN_SAFE
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.creditcards.ui.accountColor
import com.fernwallet.data.creditcard.CardCatalogue
import com.fernwallet.data.creditcard.CatalogueBank
import com.fernwallet.data.creditcard.CatalogueProduct
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.media.AccountMediaStore
import com.fernwallet.data.model.Account
import com.fernwallet.data.model.AccountAppearance
import com.fernwallet.data.model.AccountBackgroundStyle
import com.fernwallet.data.model.AccountId
import com.fernwallet.data.model.AccountType
import com.fernwallet.data.model.creditcard.CardAppearance
import com.fernwallet.data.model.creditcard.CardNetwork
import com.fernwallet.data.model.creditcard.DueDateRule
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.IconAsset
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.data.repository.AccountRepository
import com.fernwallet.data.repository.CreditCardRepository
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.TransactionRepository
import com.fernwallet.domain.creditcard.StatementOverrideRemapper
import com.fernwallet.navigation.CreditCardDetailsScreen
import com.fernwallet.navigation.EditCreditCardScreen
import com.fernwallet.navigation.Navigation
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.ui.design.CardDesigns
import com.fernwallet.ui.logo.LogoSpec
import com.fernwallet.wallet.domain.deprecated.logic.notification.CreditCardReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

@Immutable
data class EditCardState(
    val isEdit: Boolean,
    val loading: Boolean,
    val form: CardForm,
    val bankQuery: String,
    val bankResults: ImmutableList<CatalogueBank>,
    val selectedBank: CatalogueBank?,
    val productQuery: String,
    val productResults: ImmutableList<CatalogueProduct>,
    val selectedProduct: CatalogueProduct?,
    val bankHasProducts: Boolean,
    val errors: Map<CardFormField, CardFormError>,
    val hasTransactions: Boolean,
    val today: LocalDate,
    val catalogueVerifiedOn: String,
    /** True while the card is being written; the save button is disabled. */
    val saving: Boolean,
    /** The image imported in the icon picker, saved or not yet; null when there is none. */
    val importedImage: String?,
    /** An image could not be read; the screen says so once and acknowledges it. */
    val imageImportFailed: Boolean,
)

sealed interface EditCardEvent {
    data class BankQuery(val query: String) : EditCardEvent
    data class SelectBank(val bank: CatalogueBank) : EditCardEvent
    data class UseCustomBank(val name: String) : EditCardEvent
    data object ChangeBank : EditCardEvent
    data class ProductQuery(val query: String) : EditCardEvent
    data class SelectProduct(val product: CatalogueProduct) : EditCardEvent
    data object UseCustomProduct : EditCardEvent
    data object ChangeProduct : EditCardEvent
    data class Update(val transform: (CardForm) -> CardForm) : EditCardEvent

    /** A bank of the worldwide selector: the same catalogue bank where there is one, else a custom bank. */
    data class SelectListedBank(val bank: LogoSpec) : EditCardEvent

    /** An image chosen in the system Photo Picker for the card's icon. */
    data class ImportImage(val uri: Uri) : EditCardEvent

    /** An image the user confirmed in the one-time import from a website, for the card's icon. */
    class ImportDownloadedImage(val bytes: ByteArray) : EditCardEvent
    data object RemoveImage : EditCardEvent

    /** The picker closed: an image imported but not chosen is no longer offered. */
    data object SyncImage : EditCardEvent
    data object ImageFailureShown : EditCardEvent
    data object Save : EditCardEvent
}

@HiltViewModel
class EditCreditCardViewModel @Inject constructor(
    private val catalogue: CardCatalogue,
    private val accountRepository: AccountRepository,
    private val creditCardRepository: CreditCardRepository,
    private val currencyRepository: CurrencyRepository,
    private val transactionRepository: TransactionRepository,
    private val timeProvider: TimeProvider,
    private val navigation: Navigation,
    private val reminderScheduler: CreditCardReminderScheduler,
    private val transactionRunner: DbTransactionRunner,
    private val mediaStore: AccountMediaStore,
    private val savedState: SavedStateHandle,
) : ComposeViewModel<EditCardState, EditCardEvent>() {

    private var accountId: AccountId? = null
    private var existingAccount: Account? = null
    private var started = false
    private var draftJob: Job? = null

    // The id a new card gets, kept with the draft so that saving it again (after a restore) replaces it.
    private var newCardId: UUID = UUID.randomUUID()

    private var loading by mutableStateOf(true)
    private var form by mutableStateOf(CardForm())
    private var bankQuery by mutableStateOf("")
    private var productQuery by mutableStateOf("")
    private var errors by mutableStateOf<Map<CardFormField, CardFormError>>(emptyMap())
    private var hasTransactions by mutableStateOf(false)
    private var saving by mutableStateOf(false)
    private var imageImportFailed by mutableStateOf(false)

    // Images imported while the screen is open; the ones the saved card does not use are deleted when it closes.
    private val importedFiles = mutableListOf<String>()
    private var savedFiles: List<String> = emptyList()
    private var importedImage by mutableStateOf<String?>(null)

    // Each import, remove or sync takes a new number: an import that finishes later only offers its image if
    // nothing happened since, so a removed or replaced image doesn't come back.
    private var imageRequest = 0

    fun start(screen: EditCreditCardScreen) {
        if (started) return
        started = true
        viewModelScope.launch {
            val base = currencyRepository.getBaseCurrency().code
            val id = screen.accountId?.let(::AccountId)
            accountId = id
            if (id == null) {
                form = CardForm(currency = base, openingDate = timeProvider.localDateNow())
            } else {
                val account = accountRepository.findById(id)
                val card = creditCardRepository.findByAccountId(id)
                existingAccount = account
                if (account != null && card != null) {
                    // Incoming transfers (bill payments) and entered bank-statement figures are
                    // stored in the card's currency too.
                    hasTransactions = creditCardRepository.findStatementOverrides(id).isNotEmpty() ||
                        transactionRepository.findAllByAccountAndBetween(id, INSTANT_MIN_SAFE, INSTANT_MAX_SAFE)
                            .isNotEmpty() ||
                        transactionRepository.findAllToAccountAndBetween(id, INSTANT_MIN_SAFE, INSTANT_MAX_SAFE)
                            .isNotEmpty()
                    // Catalogue entries can be removed in an app update. A card pointing at one
                    // that's gone keeps its saved name as a custom entry instead of losing it.
                    val bankKnown = card.bankId != null && catalogue.bank(card.bankId) != null
                    val productKnown = bankKnown && card.productId != null && catalogue.product(card.productId) != null
                    form = CardForm(
                        bankId = card.bankId.takeIf { bankKnown },
                        customBankName = card.customBankName
                            ?: card.bankId.takeIf { !bankKnown }?.let(::bankNameFromId).orEmpty(),
                        useCustomBank = !bankKnown,
                        productId = card.productId.takeIf { productKnown },
                        customProductName = if (productKnown) "" else card.productName.orEmpty(),
                        useCustomProduct = !productKnown && card.productName != null,
                        nickname = account.name.value,
                        currency = account.asset.code,
                        network = card.network,
                        lastFour = card.lastFour.orEmpty(),
                        creditLimit = card.creditLimit?.let(CardFormValidator::formatAmount).orEmpty(),
                        statementDay = card.statementDay,
                        dueRuleKind = when (card.dueDateRule) {
                            is DueDateRule.DaysAfterStatement -> DueRuleKind.DAYS_AFTER_STATEMENT
                            is DueDateRule.DayOfMonth -> DueRuleKind.DAY_OF_MONTH
                            null -> DueRuleKind.NONE
                        },
                        dueRuleValue = when (val rule = card.dueDateRule) {
                            is DueDateRule.DaysAfterStatement -> rule.days.toString()
                            is DueDateRule.DayOfMonth -> rule.day.toString()
                            null -> ""
                        },
                        openingOutstanding = card.openingOutstanding.abs().takeIf { it.signum() != 0 }
                            ?.let(CardFormValidator::formatAmount).orEmpty(),
                        openingIsCreditBalance = card.openingOutstanding.signum() < 0,
                        openingDate = card.openingDate,
                        appearance = card.appearance,
                        art = account.appearance,
                        icon = account.icon?.id,
                        // A logo, image or icon the card already has was somebody's choice: a bank must not replace it.
                        artManual = isArtChosen(account.appearance, account.icon?.id),
                        includeInBalance = account.includeInBalance,
                        remindersEnabled = card.remindersEnabled,
                        reminderDaysBefore = card.reminderDaysBefore,
                        status = card.status,
                    )
                }
            }
            restoreDraft(screen)
            importedImage = form.art.customLogoPath
            loading = false
        }
    }

    /**
     * What was typed into the form is kept in the entry's SavedStateHandle (ARCH-03), so a resize or
     * process death doesn't lose it. It applies only to a card that can still be added or edited.
     */
    private fun restoreDraft(screen: EditCreditCardScreen) {
        val usable = screen.accountId == null || existingAccount != null
        if (usable) cardFormFromBundle(savedState.get<Bundle>(CardFormDraftKey))?.let { form = it }
        if (screen.accountId == null) {
            savedState.get<String>(NewCardIdKey)?.let { text -> runCatching { UUID.fromString(text) }.getOrNull() }
                ?.let { newCardId = it }
            savedState[NewCardIdKey] = newCardId.toString()
        }
        draftJob = viewModelScope.launch {
            snapshotFlow { form }.collect { savedState[CardFormDraftKey] = it.toBundle() }
        }
    }

    /** Called once the card is written: a saved card must not come back as a draft. */
    private fun clearDraft() {
        draftJob?.cancel()
        savedState.remove<Bundle>(CardFormDraftKey)
        savedState.remove<String>(NewCardIdKey)
    }

    @Composable
    override fun uiState(): EditCardState {
        val selectedBank = if (form.useCustomBank) null else catalogue.bank(form.bankId)
        val selectedProduct = if (form.useCustomProduct) null else catalogue.product(form.productId)
        return EditCardState(
            isEdit = accountId != null,
            loading = loading,
            form = form,
            bankQuery = bankQuery,
            bankResults = if (selectedBank == null && !form.useCustomBank) {
                catalogue.searchBanks(bankQuery).take(MAX_RESULTS).toImmutableList()
            } else {
                persistentListOf()
            },
            selectedBank = selectedBank,
            productQuery = productQuery,
            productResults = if (selectedBank != null && selectedProduct == null && !form.useCustomProduct) {
                catalogue.searchProducts(selectedBank.id, productQuery).take(MAX_RESULTS).toImmutableList()
            } else {
                persistentListOf()
            },
            selectedProduct = selectedProduct,
            bankHasProducts = selectedBank?.let { catalogue.productsOf(it.id).isNotEmpty() } == true,
            errors = errors,
            hasTransactions = hasTransactions,
            today = timeProvider.localDateNow(),
            catalogueVerifiedOn = catalogue.verifiedOn,
            saving = saving,
            importedImage = importedImage,
            imageImportFailed = imageImportFailed,
        )
    }

    override fun onEvent(event: EditCardEvent) {
        when (event) {
            is EditCardEvent.BankQuery -> bankQuery = event.query
            is EditCardEvent.SelectBank -> {
                form = form.copy(
                    bankId = event.bank.id,
                    useCustomBank = false,
                    productId = null,
                    useCustomProduct = false,
                )
                bankQuery = ""
                errors = errors - CardFormField.BANK
            }
            is EditCardEvent.UseCustomBank -> {
                form = form.copy(
                    bankId = null,
                    useCustomBank = true,
                    customBankName = event.name,
                    productId = null,
                    useCustomProduct = true,
                )
                errors = errors - CardFormField.BANK
            }
            EditCardEvent.ChangeBank -> {
                form = form.copy(bankId = null, useCustomBank = false, customBankName = "", productId = null)
            }
            is EditCardEvent.ProductQuery -> productQuery = event.query
            is EditCardEvent.SelectProduct -> selectProduct(event.product)
            EditCardEvent.UseCustomProduct -> form = form.copy(productId = null, useCustomProduct = true)
            EditCardEvent.ChangeProduct -> form = form.copy(productId = null, useCustomProduct = false)
            is EditCardEvent.Update -> form = event.transform(form)
            is EditCardEvent.SelectListedBank -> selectListedBank(event.bank)
            is EditCardEvent.ImportImage -> importImage { mediaStore.importLogo(event.uri) }
            is EditCardEvent.ImportDownloadedImage -> importImage { mediaStore.importLogo(event.bytes) }
            EditCardEvent.RemoveImage -> {
                imageRequest++
                importedImage = null
            }
            EditCardEvent.SyncImage -> {
                imageRequest++
                importedImage = form.art.customLogoPath
            }
            EditCardEvent.ImageFailureShown -> imageImportFailed = false
            EditCardEvent.Save -> save()
        }
    }

    private fun selectListedBank(bank: LogoSpec) {
        // A bank of the card catalogue keeps its products; any other is a custom bank with the name it is listed by.
        // The explicit link between the two catalogues, never a name or an abbreviation (see BankLinks).
        val known = BankLinks.catalogueIdOf(bank.id)?.let(catalogue::bank)
        form = form.withListedBank(bank, known?.id)
        bankQuery = ""
        errors = errors - CardFormField.BANK
    }

    private fun importImage(import: suspend () -> String?) {
        val request = ++imageRequest
        viewModelScope.launch {
            val path = import()
            if (path == null) {
                imageImportFailed = true
            } else {
                importedFiles += path // deleted on close unless saved, even when no longer offered
                if (request == imageRequest) importedImage = path
            }
        }
    }

    private fun selectProduct(product: CatalogueProduct) {
        val networks = product.networks.mapNotNull { n -> CardNetwork.entries.firstOrNull { it.name == n } }
        form = form.copy(
            productId = product.id,
            useCustomProduct = false,
            network = networks.singleOrNull() ?: form.network,
            nickname = form.nickname.ifBlank { product.name },
        )
        productQuery = ""
    }

    /**
     * Mirrors what ProductSection shows: the typed name is used in custom mode and also when the
     * chosen bank has no catalogue products (the screen shows the free-text field in that case).
     */
    private fun productName(): String? {
        val catalogueProduct = if (form.useCustomProduct) null else catalogue.product(form.productId)
        val bank = if (form.useCustomBank) null else catalogue.bank(form.bankId)
        val customFieldVisible = form.useCustomProduct || form.useCustomBank ||
            (bank != null && catalogue.productsOf(bank.id).isEmpty())
        return catalogueProduct?.name ?: typedProductName(form.customProductName, customFieldVisible)
    }

    private fun save() {
        // In-flight guard: a second tap must not create a second card/account.
        if (saving) return
        saving = true
        viewModelScope.launch {
            var saved = false
            try {
                saved = saveCard()
            } finally {
                // Stay disabled after success: the screen is closing.
                if (!saved) saving = false
            }
        }
    }

    /** Returns true once the card was written. */
    private suspend fun saveCard(): Boolean {
        val id = accountId ?: AccountId(newCardId)
        val result = CardFormValidator.validate(
            form = form.copy(
                nickname = form.nickname.ifBlank {
                    defaultNickname(productName(), catalogue.bank(form.bankId)?.displayName ?: form.customBankName)
                }
            ),
            accountId = id,
            productName = productName(),
            today = timeProvider.localDateNow(),
        )
        return when (result) {
            is CardFormResult.Invalid -> {
                errors = result.errors
                false
            }
            is CardFormResult.Valid -> {
                errors = emptyMap()
                val existing = existingAccount
                val account = Account(
                    id = id,
                    name = NotBlankTrimmedString.unsafe(result.nickname),
                    // Changing the currency of a card with history would reinterpret its amounts.
                    asset = if (existing != null && hasTransactions) existing.asset else result.currency,
                    color = ColorInt(cardColor(result.card.appearance, form.art).toArgb()),
                    icon = form.icon?.let { IconAsset.from(it).getOrNull() },
                    includeInBalance = result.includeInBalance,
                    orderNum = existing?.orderNum ?: (accountRepository.findMaxOrderNum() + 1),
                    type = AccountType.CREDIT_CARD,
                    appearance = form.art,
                )
                // One transaction: the new schedule, its moved statement values and the account
                // are written together, so they can never be left out of step.
                transactionRunner.run {
                    moveSavedStatements(id, result.card.statementDay)
                    creditCardRepository.save(result.card)
                    accountRepository.save(account)
                }
                clearDraft()
                savedFiles = form.art.files
                deleteUnusedImports()
                // Idempotent (KEEP); covers cards added before the app was restarted after onboarding.
                reminderScheduler.schedule()
                reminderScheduler.refreshNow()
                navigation.back()
                if (existing == null) navigation.navigateTo(CreditCardDetailsScreen(id.value))
                true
            }
        }
    }

    /** The account colour the card is known by elsewhere: its design's, else its look's. */
    private fun cardColor(appearance: CardAppearance, art: AccountAppearance): Color =
        (CardDesigns.find(art.backgroundDesign)?.colors?.last()?.let(::Color))
            ?: art.backgroundColors.takeIf { art.backgroundStyle == AccountBackgroundStyle.Gradient && it.size >= 2 }
                ?.last()?.let(::Color)
            ?: appearance.accountColor()

    private fun deleteUnusedImports() {
        val unused = importedFiles.filterNot { it in savedFiles }
        importedFiles.clear()
        if (unused.isNotEmpty()) cleanupScope.launch { mediaStore.delete(unused) }
    }

    // Outlives this screen's own scope, which ends as the screen closes.
    private val cleanupScope = CoroutineScope(SupervisorJob())

    override fun onCleared() {
        deleteUnusedImports()
        super.onCleared()
    }

    /**
     * Saved bank-statement values are keyed by the old schedule's closing dates; when the
     * statement day changes they're moved to the new schedule instead of silently detaching.
     */
    private suspend fun moveSavedStatements(id: AccountId, newStatementDay: Int?) {
        val oldStatementDay = creditCardRepository.findByAccountId(id)?.statementDay
        if (newStatementDay == null || newStatementDay == oldStatementDay) return
        val saved = creditCardRepository.findStatementOverrides(id)
        if (saved.isEmpty()) return
        creditCardRepository.replaceStatementOverrides(
            id,
            StatementOverrideRemapper.remap(saved, newStatementDay)
        )
    }

    /** Readable fallback for a bank id no longer in the catalogue, e.g. "hdfc-bank" -> "Hdfc Bank". */
    private fun bankNameFromId(id: String): String =
        id.split('-').filter { it.isNotBlank() }.joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

    companion object {
        private const val MAX_RESULTS = 8

        /** The typed product name, or null when it's hidden or blank (so the bank name is used). */
        fun typedProductName(text: String, fieldVisible: Boolean): String? =
            text.trim().takeIf { fieldVisible && it.isNotEmpty() }

        /** Nickname used when the user leaves it blank: product name, else "<bank> Card". */
        fun defaultNickname(productName: String?, bankName: String?): String =
            productName ?: bankName?.trim()?.takeIf { it.isNotEmpty() }?.let { "$it Card" }.orEmpty()
    }
}
