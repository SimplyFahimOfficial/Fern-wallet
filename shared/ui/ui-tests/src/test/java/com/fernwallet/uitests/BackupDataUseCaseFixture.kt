package com.fernwallet.uitests

import android.content.Context
import com.fernwallet.base.TestDispatchersProvider
import com.fernwallet.base.di.KotlinxSerializationModule
import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.data.DataObserver
import com.fernwallet.data.backup.BackupDataUseCase
import com.fernwallet.data.backup.PreRestoreSnapshots
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.repository.CurrencyRepository
import com.fernwallet.data.repository.mapper.AccountMapper

/** The real [BackupDataUseCase] on [db], as the app builds it: what "Delete all data" and restores run through. */
internal fun backupDataUseCaseFor(
    context: Context,
    db: FernRoomDatabase,
): BackupDataUseCase = BackupDataUseCase(
    accountDao = db.accountDao,
    budgetDao = db.budgetDao,
    categoryDao = db.categoryDao,
    loanRecordDao = db.loanRecordDao,
    loanDao = db.loanDao,
    plannedPaymentRuleDao = db.plannedPaymentRuleDao,
    settingsDao = db.settingsDao,
    transactionDao = db.transactionDao,
    transactionWriter = db.writeTransactionDao,
    sharedPrefs = SharedPrefs(context),
    accountWriter = db.writeAccountDao,
    accountMapper = AccountMapper(CurrencyRepository(db.settingsDao, db.writeSettingsDao, TestDispatchersProvider)),
    categoryWriter = db.writeCategoryDao,
    settingsWriter = db.writeSettingsDao,
    budgetWriter = db.writeBudgetDao,
    loanWriter = db.writeLoanDao,
    loanRecordWriter = db.writeLoanRecordDao,
    plannedPaymentRuleWriter = db.writePlannedPaymentRuleDao,
    context = context,
    json = KotlinxSerializationModule.provideJson(),
    dispatchersProvider = TestDispatchersProvider,
    dataObserver = DataObserver(),
    tagsReader = db.tagDao,
    tagAssociationReader = db.tagAssociationDao,
    tagsWriter = db.writeTagDao,
    tagAssociationWriter = db.writeTagAssociationDao,
    creditCardDao = db.creditCardDao,
    creditCardWriter = db.writeCreditCardDao,
    transactionRunner = RoomDbTransactionRunner(db),
    preRestoreSnapshots = PreRestoreSnapshots(context),
    exchangeRatesDao = db.exchangeRatesDao,
    exchangeRatesWriter = db.writeExchangeRatesDao,
)
