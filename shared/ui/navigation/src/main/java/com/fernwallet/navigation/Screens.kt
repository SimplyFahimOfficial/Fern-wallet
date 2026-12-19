@file:UseSerializers(UuidAsString::class, UuidListSerializer::class, ImmutableUuidListSerializer::class)

package com.fernwallet.navigation

import com.fernwallet.base.model.TransactionType
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.util.UUID

@Serializable
data object MainScreen : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data object OnboardingScreen : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data class CSVScreen(
    val launchedFromOnboarding: Boolean
) : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data class EditTransactionScreen(
    val initialTransactionId: UUID?,
    val type: TransactionType,
    // extras
    val accountId: UUID? = null,
    val categoryId: UUID? = null
) : Screen {
    override val isLegacy: Boolean
        get() = true

    // Its draft lives in the entry's SavedStateHandle; the Surface of legacy screens stays.
    override val entryScopedViewModels: Boolean
        get() = true
}

@Serializable
data class TransactionsScreen(
    val accountId: UUID? = null,
    val categoryId: UUID? = null,
    val unspecifiedCategory: Boolean? = false,
    val transactionType: TransactionType? = null,
    val accountIdFilterList: List<UUID> = persistentListOf(),
    // Transactions picked on the Reports or pie chart screen: see [Navigation.holdTransactions].
    val selectionId: UUID? = null
) : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data class PieChartStatisticScreen(
    val type: TransactionType,
    val filterExcluded: Boolean = true,
    val accountList: ImmutableList<UUID> = persistentListOf(),
    val selectionId: UUID? = null,
    val treatTransfersAsIncomeExpense: Boolean = false
) : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data class EditPlannedScreen(
    val plannedPaymentRuleId: UUID?,
    val type: TransactionType,
    // Exact decimal text ("12.30"), not a Double, so the amount survives saving the back stack unchanged.
    val amount: String? = null,
    val accountId: UUID? = null,
    val categoryId: UUID? = null,
    val title: String? = null,
    val description: String? = null,
) : Screen {
    override val isLegacy: Boolean
        get() = true

    // Its draft lives in the entry's SavedStateHandle; the Surface of legacy screens stays.
    override val entryScopedViewModels: Boolean
        get() = true

    fun mandatoryFilled(): Boolean {
        return amount?.toBigDecimalOrNull()?.signum() == 1 &&
            accountId != null
    }
}

@Serializable
data object BalanceScreen : Screen {
    override val isLegacy: Boolean
        get() = true

    // Used by this screen only and started on every visit: no more "months ahead" kept from the last visit (ARCH-03).
    override val entryScopedViewModels: Boolean
        get() = true
}

@Serializable
data object PlannedPaymentsScreen : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data object CategoriesScreen : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data object SettingsScreen : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data class ImportScreen(
    val launchedFromOnboarding: Boolean
) : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data object ReportScreen : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data object BudgetScreen : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data object LoansScreen : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data object SearchScreen : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data class LoanDetailsScreen(
    val loanId: UUID
) : Screen {
    override val isLegacy: Boolean
        get() = true
}

@Serializable
data object ExchangeRatesScreen : Screen {
    override val isLegacy: Boolean
        get() = true

    // Nothing else shares its ViewModel and it loads on every visit: each visit gets a fresh one (ARCH-03).
    override val entryScopedViewModels: Boolean
        get() = true
}

@Serializable
data object FeaturesScreen : Screen

/** Settings > Automatic backups (NEW-01). */
@Serializable
data object AutoBackupScreen : Screen {
    // The status is read on every visit; nothing else shares this ViewModel.
    override val entryScopedViewModels: Boolean
        get() = true
}

@Serializable
data object AttributionsScreen : Screen

/** Help & Support: community, bug reports, project website, Support My Work and developer contact. */
@Serializable
data object HelpSupportScreen : Screen

/** "Support My Work": UPI (with an on-device QR code) and a link to more ways to pay. */
@Serializable
data object SupportScreen : Screen

@Serializable
data object AppearanceScreen : Screen

/** Settings > Financial preferences: base currency, exchange rates, start of the month, transfers. */
@Serializable
data object FinancialPreferencesScreen : Screen

/** Settings > Security & privacy: app lock, screen privacy and hidden amounts. */
@Serializable
data object SecurityPrivacyScreen : Screen

/** Settings > Backup & data: backups, import, CSV export and deleting all data. */
@Serializable
data object BackupDataScreen : Screen

/** Settings > Help & about: Help & Support, version, source code, sharing and legal. */
@Serializable
data object HelpAboutScreen : Screen

@Serializable
data object ReleasesScreen : Screen

@Serializable
data object DisclaimerScreen : Screen

/** Credit-card details: outstanding, statements, history, payment and settings. */
@Suppress("DataClassTypedIDs") // screens take raw UUIDs like the existing ones
@Serializable
data class CreditCardDetailsScreen(val accountId: UUID) : Screen

/** Add (accountId == null) or edit a credit card. */
@Suppress("DataClassTypedIDs") // screens take raw UUIDs like the existing ones
@Serializable
data class EditCreditCardScreen(val accountId: UUID?) : Screen

/** Record a bill payment (transfer from another account into the card). */
@Suppress("DataClassTypedIDs") // screens take raw UUIDs like the existing ones
@Serializable
data class PayCreditCardScreen(val accountId: UUID) : Screen

/** One closed statement, identified by its nominal closing date (epoch day). */
@Suppress("DataClassTypedIDs") // screens take raw UUIDs like the existing ones
@Serializable
data class CreditCardStatementScreen(
    val accountId: UUID,
    val nominalClosingEpochDay: Long,
) : Screen
