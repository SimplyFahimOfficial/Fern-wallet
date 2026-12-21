package com.fernwallet.data.db

import android.content.Context
import com.fernwallet.base.storage.StorageIdentity
import androidx.room.*
import androidx.room.migration.AutoMigrationSpec
import com.fernwallet.data.db.dao.read.AccountDao
import com.fernwallet.data.db.dao.read.BudgetDao
import com.fernwallet.data.db.dao.read.CategoryDao
import com.fernwallet.data.db.dao.read.CreditCardDao
import com.fernwallet.data.db.dao.read.ExchangeRatesDao
import com.fernwallet.data.db.dao.read.InsightsDao
import com.fernwallet.data.db.dao.read.LoanDao
import com.fernwallet.data.db.dao.read.LoanRecordDao
import com.fernwallet.data.db.dao.read.PlannedPaymentRuleDao
import com.fernwallet.data.db.dao.read.SettingsDao
import com.fernwallet.data.db.dao.read.TagAssociationDao
import com.fernwallet.data.db.dao.read.TagDao
import com.fernwallet.data.db.dao.read.TransactionDao
import com.fernwallet.data.db.dao.read.UserDao
import com.fernwallet.data.db.dao.write.WriteAccountDao
import com.fernwallet.data.db.dao.write.WriteBudgetDao
import com.fernwallet.data.db.dao.write.WriteCategoryDao
import com.fernwallet.data.db.dao.write.WriteCreditCardDao
import com.fernwallet.data.db.dao.write.WriteExchangeRatesDao
import com.fernwallet.data.db.dao.write.WriteLoanDao
import com.fernwallet.data.db.dao.write.WriteLoanRecordDao
import com.fernwallet.data.db.dao.write.WritePlannedPaymentRuleDao
import com.fernwallet.data.db.dao.write.WriteSettingsDao
import com.fernwallet.data.db.dao.write.WriteTagAssociationDao
import com.fernwallet.data.db.dao.write.WriteTagDao
import com.fernwallet.data.db.dao.write.WriteTransactionDao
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
import com.fernwallet.data.db.entity.UserEntity
import com.fernwallet.data.db.migration.Migration123to124_LoanIncludeDateTime
import com.fernwallet.data.db.migration.Migration124to125_LoanEditDateTime
import com.fernwallet.data.db.migration.Migration126to127_LoanRecordType
import com.fernwallet.data.db.migration.Migration127to128_PaidForDateRecord
import com.fernwallet.data.db.migration.Migration128to129_DeleteIsDeleted
import com.fernwallet.data.db.migration.Migration129to130_LoanIncludeNote
import com.fernwallet.data.db.migration.Migration130to131_CreditCards
import com.fernwallet.data.db.migration.Migration131to132_AccountAppearance
import com.fernwallet.data.db.migration.Migration132to133_Indexes
import com.fernwallet.data.db.migration.Migration133to134_BudgetPeriods
import com.fernwallet.data.db.migration.Migration134to135_CardDesigns
import com.fernwallet.domain.db.RoomTypeConverters
import com.fernwallet.domain.db.migration.Migration105to106_TrnRecurringRules
import com.fernwallet.domain.db.migration.Migration106to107_Wishlist
import com.fernwallet.domain.db.migration.Migration107to108_Sync
import com.fernwallet.domain.db.migration.Migration108to109_Users
import com.fernwallet.domain.db.migration.Migration109to110_PlannedPayments
import com.fernwallet.domain.db.migration.Migration110to111_PlannedPaymentRule
import com.fernwallet.domain.db.migration.Migration111to112_User_testUser
import com.fernwallet.domain.db.migration.Migration112to113_ExchangeRates
import com.fernwallet.domain.db.migration.Migration113to114_Multi_Currency
import com.fernwallet.domain.db.migration.Migration114to115_Category_Account_Icons
import com.fernwallet.domain.db.migration.Migration115to116_Account_Include_In_Balance
import com.fernwallet.domain.db.migration.Migration116to117_SalteEdgeIntgration
import com.fernwallet.domain.db.migration.Migration117to118_Budgets
import com.fernwallet.domain.db.migration.Migration118to119_Loans
import com.fernwallet.domain.db.migration.Migration119to120_LoanTransactions
import com.fernwallet.domain.db.migration.Migration120to121_DropWishlistItem
import com.fernwallet.domain.db.migration.Migration122to123_ExchangeRates
import com.fernwallet.domain.db.migration.Migration125to126_Tags

@Database(
    entities = [
        AccountEntity::class, TransactionEntity::class, CategoryEntity::class,
        SettingsEntity::class, PlannedPaymentRuleEntity::class,
        UserEntity::class, ExchangeRateEntity::class, BudgetEntity::class,
        LoanEntity::class, LoanRecordEntity::class, TagEntity::class, TagAssociationEntity::class,
        CreditCardEntity::class,
        CreditCardStatementEntity::class
    ],
    autoMigrations = [
        AutoMigration(
            from = 121,
            to = 122,
            spec = FernRoomDatabase.DeleteSEMigration::class
        )
    ],
    version = 135,
    exportSchema = true
)
@TypeConverters(RoomTypeConverters::class)
abstract class FernRoomDatabase : RoomDatabase() {
    abstract val accountDao: AccountDao
    abstract val transactionDao: TransactionDao
    abstract val categoryDao: CategoryDao
    abstract val budgetDao: BudgetDao
    abstract val plannedPaymentRuleDao: PlannedPaymentRuleDao
    abstract val settingsDao: SettingsDao
    abstract val userDao: UserDao
    abstract val exchangeRatesDao: ExchangeRatesDao
    abstract val loanDao: LoanDao
    abstract val loanRecordDao: LoanRecordDao
    abstract val tagDao: TagDao
    abstract val tagAssociationDao: TagAssociationDao
    abstract val creditCardDao: CreditCardDao
    abstract val insightsDao: InsightsDao

    abstract val writeAccountDao: WriteAccountDao
    abstract val writeTransactionDao: WriteTransactionDao
    abstract val writeCategoryDao: WriteCategoryDao
    abstract val writeBudgetDao: WriteBudgetDao
    abstract val writePlannedPaymentRuleDao: WritePlannedPaymentRuleDao
    abstract val writeSettingsDao: WriteSettingsDao
    abstract val writeExchangeRatesDao: WriteExchangeRatesDao
    abstract val writeLoanDao: WriteLoanDao
    abstract val writeLoanRecordDao: WriteLoanRecordDao
    abstract val writeTagDao: WriteTagDao
    abstract val writeTagAssociationDao: WriteTagAssociationDao
    abstract val writeCreditCardDao: WriteCreditCardDao

    companion object {
        fun migrations() = arrayOf(
            Migration105to106_TrnRecurringRules(),
            Migration106to107_Wishlist(),
            Migration107to108_Sync(),
            Migration108to109_Users(),
            Migration109to110_PlannedPayments(),
            Migration110to111_PlannedPaymentRule(),
            Migration111to112_User_testUser(),
            Migration112to113_ExchangeRates(),
            Migration113to114_Multi_Currency(),
            Migration114to115_Category_Account_Icons(),
            Migration115to116_Account_Include_In_Balance(),
            Migration116to117_SalteEdgeIntgration(),
            Migration117to118_Budgets(),
            Migration118to119_Loans(),
            Migration119to120_LoanTransactions(),
            Migration120to121_DropWishlistItem(),
            Migration122to123_ExchangeRates(),
            Migration123to124_LoanIncludeDateTime(),
            Migration124to125_LoanEditDateTime(),
            Migration125to126_Tags(),
            Migration126to127_LoanRecordType(),
            Migration127to128_PaidForDateRecord(),
            Migration128to129_DeleteIsDeleted(),
            Migration129to130_LoanIncludeNote(),
            Migration130to131_CreditCards(),
            Migration131to132_AccountAppearance(),
            Migration132to133_Indexes(),
            Migration133to134_BudgetPeriods(),
            Migration134to135_CardDesigns(),
        )

        @Suppress("SpreadOperator")
        fun create(applicationContext: Context): FernRoomDatabase {
            return Room
                .databaseBuilder(
                    applicationContext,
                    FernRoomDatabase::class.java,
                    StorageIdentity.names(applicationContext).database
                )
                .addMigrations(*migrations())
                .build()
        }
    }

    @DeleteColumn(tableName = "accounts", columnName = "seAccountId")
    @DeleteColumn(tableName = "transactions", columnName = "seTransactionId")
    @DeleteColumn(tableName = "transactions", columnName = "seAutoCategoryId")
    @DeleteColumn(tableName = "categories", columnName = "seCategoryName")
    class DeleteSEMigration : AutoMigrationSpec
}
