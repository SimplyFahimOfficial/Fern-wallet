package com.fernwallet.data.backup

import androidx.annotation.Keep
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.BudgetEntity
import com.fernwallet.data.db.entity.CategoryEntity
import com.fernwallet.data.db.entity.CreditCardEntity
import com.fernwallet.data.db.entity.CreditCardStatementEntity
import com.fernwallet.data.db.entity.ExchangeRateEntity
import com.fernwallet.data.db.entity.LoanEntity
import com.fernwallet.data.db.entity.LoanRecordEntity
import com.fernwallet.data.db.entity.PlannedPaymentRuleEntity
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TagAssociationEntity
import com.fernwallet.data.db.entity.TagEntity
import com.fernwallet.data.db.entity.TransactionEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Keep
@Serializable
@Suppress("DataClassDefaultValues")
data class FernWalletCompleteData(
    /**
     * Backup format. Missing in backups made before it was added (= [LEGACY_FORMAT_VERSION]).
     * Bump [CURRENT_FORMAT_VERSION] only for changes older app versions can't read correctly;
     * they refuse newer formats instead of importing them partially.
     */
    @SerialName("formatVersion")
    val formatVersion: Int = LEGACY_FORMAT_VERSION,
    @SerialName("accounts")
    val accounts: List<AccountEntity> = emptyList(),
    @SerialName("budgets")
    val budgets: List<BudgetEntity> = emptyList(),
    @SerialName("categories")
    val categories: List<CategoryEntity> = emptyList(),
    @SerialName("loanRecords")
    val loanRecords: List<LoanRecordEntity> = emptyList(),
    @SerialName("loans")
    val loans: List<LoanEntity> = emptyList(),
    @SerialName("plannedPaymentRules")
    val plannedPaymentRules: List<PlannedPaymentRuleEntity> = emptyList(),
    @SerialName("settings")
    val settings: List<SettingsEntity> = emptyList(),
    @SerialName("transactions")
    val transactions: List<TransactionEntity> = emptyList(),
    @SerialName("sharedPrefs")
    val sharedPrefs: HashMap<String, String> = HashMap(),
    @SerialName("tags")
    val tags: List<TagEntity> = emptyList(),
    @SerialName("tagAssociations")
    val tagAssociations: List<TagAssociationEntity> = emptyList(),
    // Added with credit cards (DB v131). Older backups simply don't have these keys.
    @SerialName("creditCards")
    val creditCards: List<CreditCardEntity> = emptyList(),
    @SerialName("creditCardStatements")
    val creditCardStatements: List<CreditCardStatementEntity> = emptyList(),
    /**
     * Exchange rates, with manual overrides and the date they were set (added when Fern became
     * offline, PR-05: rates can't be downloaded again). Null = the backup doesn't record rates (made
     * by an older version), so a restore leaves the wallet's rates alone; an empty list = the wallet
     * had none. Backups that record rates are format 3, so older versions refuse them instead of silently
     * dropping the rates; backups without rates stay format 2, which every version reads.
     */
    @SerialName("exchangeRates")
    val exchangeRates: List<ExchangeRateEntity>? = null,
    /**
     * Appearance and feature switches from the DataStore (see [BackupPreferences]), format 4 and later; null
     * in older files, which leaves the wallet's own alone. Account images are not here: they are `media/`
     * entries of the ZIP, and in format 4 an account's `customLogoPath` and `backgroundImagePath` are the
     * entry names (`media/<id>.png`), not paths of the device that made the backup.
     */
    @SerialName("dataStorePrefs")
    val dataStorePrefs: HashMap<String, String>? = null,
) {
    companion object {
        const val LEGACY_FORMAT_VERSION = 1
        const val FORMAT_VERSION_WITHOUT_RATES = 2

        /** Rates (PR-05). Still written by "previous format" exports that have rates. */
        const val FORMAT_VERSION_WITH_RATES = 3

        /**
         * Preferences, account images as `media/` entries, UTF-8 JSON (PR-11). Versions that only know 3 refuse it
         * (`NEWER_VERSION`) instead of restoring a wallet whose images and settings are silently missing.
         */
        const val FORMAT_VERSION_WITH_MEDIA = 4
        const val CURRENT_FORMAT_VERSION = FORMAT_VERSION_WITH_MEDIA
    }
}
