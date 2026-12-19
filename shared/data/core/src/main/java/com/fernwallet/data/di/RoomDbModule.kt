package com.fernwallet.data.di

import android.content.Context
import com.fernwallet.data.db.CategoryCheckedBudgetDao
import com.fernwallet.data.db.CategoryCheckedPlannedPaymentRuleDao
import com.fernwallet.data.db.CategoryCheckedTransactionDao
import com.fernwallet.data.db.CategoryReferenceGuard
import com.fernwallet.data.db.DbTransactionRunner
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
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
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RoomDbModule {

    @Provides
    @Singleton
    fun provideFernRoomDatabase(
        @ApplicationContext appContext: Context,
    ): FernRoomDatabase {
        return FernRoomDatabase.create(
            applicationContext = appContext,
        )
    }

    @Provides
    fun provideDbTransactionRunner(db: FernRoomDatabase): DbTransactionRunner = RoomDbTransactionRunner(db)

    @Provides
    fun provideInsightsDao(db: FernRoomDatabase): InsightsDao = db.insightsDao

    @Provides
    fun provideUserDao(db: FernRoomDatabase): UserDao {
        return db.userDao
    }

    @Provides
    fun provideAccountDao(db: FernRoomDatabase): AccountDao {
        return db.accountDao
    }

    @Provides
    fun provideTransactionDao(db: FernRoomDatabase): TransactionDao {
        return db.transactionDao
    }

    @Provides
    fun provideCategoryDao(db: FernRoomDatabase): CategoryDao {
        return db.categoryDao
    }

    @Provides
    fun provideBudgetDao(db: FernRoomDatabase): BudgetDao {
        return db.budgetDao
    }

    @Provides
    fun provideSettingsDao(db: FernRoomDatabase): SettingsDao {
        return db.settingsDao
    }

    @Provides
    fun provideLoanDao(db: FernRoomDatabase): LoanDao {
        return db.loanDao
    }

    @Provides
    fun provideLoanRecordDao(db: FernRoomDatabase): LoanRecordDao {
        return db.loanRecordDao
    }

    @Provides
    fun providePlannedPaymentRuleDao(db: FernRoomDatabase): PlannedPaymentRuleDao {
        return db.plannedPaymentRuleDao
    }

    @Provides
    fun provideTagDao(db: FernRoomDatabase): TagDao {
        return db.tagDao
    }

    @Provides
    fun provideTagAssociationDao(db: FernRoomDatabase): TagAssociationDao {
        return db.tagAssociationDao
    }

    @Provides
    fun provideExchangeRatesDao(
        roomDatabase: FernRoomDatabase
    ): ExchangeRatesDao {
        return roomDatabase.exchangeRatesDao
    }

    @Provides
    fun provideWriteAccountDao(db: FernRoomDatabase): WriteAccountDao {
        return db.writeAccountDao
    }

    @Provides
    fun provideWriteTransactionDao(db: FernRoomDatabase, guard: CategoryReferenceGuard): WriteTransactionDao {
        return CategoryCheckedTransactionDao(db.writeTransactionDao, guard)
    }

    @Provides
    fun provideWriteCategoryDao(db: FernRoomDatabase): WriteCategoryDao {
        return db.writeCategoryDao
    }

    @Provides
    fun provideWriteBudgetDao(db: FernRoomDatabase, guard: CategoryReferenceGuard): WriteBudgetDao {
        return CategoryCheckedBudgetDao(db.writeBudgetDao, guard)
    }

    @Provides
    fun provideWriteSettingsDao(db: FernRoomDatabase): WriteSettingsDao {
        return db.writeSettingsDao
    }

    @Provides
    fun provideWriteLoanDao(db: FernRoomDatabase): WriteLoanDao {
        return db.writeLoanDao
    }

    @Provides
    fun provideWriteLoanRecordDao(db: FernRoomDatabase): WriteLoanRecordDao {
        return db.writeLoanRecordDao
    }

    @Provides
    fun provideWritePlannedPaymentRuleDao(
        db: FernRoomDatabase,
        guard: CategoryReferenceGuard,
    ): WritePlannedPaymentRuleDao {
        return CategoryCheckedPlannedPaymentRuleDao(db.writePlannedPaymentRuleDao, guard)
    }

    @Provides
    fun provideWriteExchangeRatesDao(db: FernRoomDatabase): WriteExchangeRatesDao {
        return db.writeExchangeRatesDao
    }

    @Provides
    fun provideWriteTagDao(db: FernRoomDatabase): WriteTagDao {
        return db.writeTagDao
    }

    @Provides
    fun provideWriteTagAssociationDao(db: FernRoomDatabase): WriteTagAssociationDao {
        return db.writeTagAssociationDao
    }

    @Provides
    fun provideCreditCardDao(db: FernRoomDatabase): CreditCardDao {
        return db.creditCardDao
    }

    @Provides
    fun provideWriteCreditCardDao(db: FernRoomDatabase): WriteCreditCardDao {
        return db.writeCreditCardDao
    }
}
