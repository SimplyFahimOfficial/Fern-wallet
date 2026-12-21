package com.fernwallet.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fernwallet.data.db.migration.Migration123to124_LoanIncludeDateTime
import com.fernwallet.data.db.migration.Migration124to125_LoanEditDateTime
import com.fernwallet.data.db.migration.Migration126to127_LoanRecordType
import com.fernwallet.data.db.migration.Migration129to130_LoanIncludeNote
import com.fernwallet.data.db.migration.Migration130to131_CreditCards
import com.fernwallet.data.db.migration.Migration131to132_AccountAppearance
import com.fernwallet.data.db.migration.Migration132to133_Indexes
import com.fernwallet.data.db.migration.Migration133to134_BudgetPeriods
import com.fernwallet.data.db.migration.Migration134to135_CardDesigns
import com.fernwallet.data.model.LoanType
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FernRoomDatabaseMigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        FernRoomDatabase::class.java,
        listOf(FernRoomDatabase.DeleteSEMigration()),
        FrameworkSQLiteOpenHelperFactory()
    )

    @Test
    fun migrate130to131_CreditCards_keepsAccountsAndTransactions() {
        val accountId = UUID.randomUUID().toString()
        val transactionId = UUID.randomUUID().toString()
        helper.createDatabase(TestDb, 130).apply {
            execSQL(
                "INSERT INTO accounts (name, currency, color, icon, orderNum, includeInBalance, " +
                    "isSynced, isDeleted, id) VALUES ('Bank', 'INR', 7, NULL, 1.0, 1, 0, 0, '$accountId')"
            )
            execSQL(
                "INSERT INTO transactions (accountId, type, amount, toAccountId, toAmount, title, " +
                    "description, dateTime, categoryId, dueDate, recurringRuleId, attachmentUrl, " +
                    "loanId, loanRecordId, isSynced, isDeleted, id, paidForDateTime) VALUES " +
                    "('$accountId', 'EXPENSE', 110.5, NULL, NULL, 'Groceries', NULL, 1700000000000, " +
                    "NULL, NULL, NULL, NULL, NULL, NULL, 0, 0, '$transactionId', NULL)"
            )
            close()
        }

        val newDb = helper.runMigrationsAndValidate(
            TestDb,
            131,
            true,
            Migration130to131_CreditCards()
        )

        newDb.query("SELECT name, type FROM accounts WHERE id = '$accountId'").apply {
            moveToFirst() shouldBe true
            getString(0) shouldBe "Bank"
            getString(1) shouldBe "ASSET"
            close()
        }
        newDb.query("SELECT amount, title FROM transactions WHERE id = '$transactionId'").apply {
            moveToFirst() shouldBe true
            getDouble(0) shouldBe 110.5
            getString(1) shouldBe "Groceries"
            close()
        }
        newDb.query("SELECT COUNT(*) FROM credit_cards").apply {
            moveToFirst() shouldBe true
            getInt(0) shouldBe 0
            close()
        }
        newDb.close()
    }

    @Test
    fun migrate132to133_Indexes_keepsEveryRowAndRate() {
        val account = UUID.randomUUID().toString()
        val deletedAccount = UUID.randomUUID().toString() // a dangling transfer target stays dangling (FIN-02)
        val transfer = UUID.randomUUID().toString()
        val expense = UUID.randomUUID().toString()
        helper.createDatabase(TestDb, 132).apply {
            execSQL(
                "INSERT INTO accounts (name, currency, color, orderNum, includeInBalance, type, isSynced, " +
                    "isDeleted, id) VALUES ('Wallet', 'INR', 42, 0.0, 1, 'ASSET', 0, 0, '$account')"
            )
            execSQL(
                "INSERT INTO transactions (accountId, type, amount, toAccountId, toAmount, title, dateTime, " +
                    "isSynced, isDeleted, id) VALUES ('$account', 'TRANSFER', 1234.56, '$deletedAccount', " +
                    "15.3, 'Rent', 1700000000000, 0, 0, '$transfer')"
            )
            execSQL(
                "INSERT INTO transactions (accountId, type, amount, title, dueDate, isSynced, isDeleted, id) " +
                    "VALUES ('$account', 'EXPENSE', 0.1, 'Planned', 1800000000000, 0, 0, '$expense')"
            )
            execSQL("INSERT INTO exchange_rates VALUES ('INR', 'USD', 0.012, 0)") // downloaded by an old version
            execSQL("INSERT INTO exchange_rates VALUES ('INR', 'EUR', 0.011, 1)") // the user's own
            close()
        }

        // Validates every table, column and index against the exported v133 schema.
        val newDb = helper.runMigrationsAndValidate(TestDb, 133, true, Migration132to133_Indexes())

        val rows = "SELECT id, amount, toAccountId, toAmount, dateTime, dueDate FROM transactions ORDER BY title DESC"
        newDb.query(rows)
            .apply {
                moveToFirst() shouldBe true
                getString(0) shouldBe transfer
                getDouble(1) shouldBe 1234.56
                getString(2) shouldBe deletedAccount
                getDouble(3) shouldBe 15.3
                getLong(4) shouldBe 1700000000000
                moveToNext() shouldBe true
                getString(0) shouldBe expense
                getDouble(1) shouldBe 0.1
                getLong(5) shouldBe 1800000000000
                moveToNext() shouldBe false
                close()
            }
        newDb.query("SELECT currency, rate, manualOverride, updatedAt FROM exchange_rates ORDER BY currency").apply {
            moveToFirst() shouldBe true
            getString(0) shouldBe "EUR"
            getDouble(1) shouldBe 0.011
            getInt(2) shouldBe 1
            isNull(3) shouldBe true // never invented: stored before the date was recorded
            moveToNext() shouldBe true
            getString(0) shouldBe "USD"
            getDouble(1) shouldBe 0.012
            getInt(2) shouldBe 0
            isNull(3) shouldBe true
            close()
        }
        newDb.close()
    }

    @Test
    fun migrate133to134_BudgetPeriods_keepsEveryBudgetMonthly() {
        val food = UUID.randomUUID().toString()
        helper.createDatabase(TestDb, 133).apply {
            execSQL(
                "INSERT INTO budgets (name, amount, categoryIdsSerialized, accountIdsSerialized, isSynced, " +
                    "isDeleted, orderId, id) VALUES ('Food', 300.5, 'c1,c2', NULL, 0, 0, 1.0, '$food')"
            )
            close()
        }

        // Validates every table, column and index against the exported v134 schema.
        val newDb = helper.runMigrationsAndValidate(TestDb, 134, true, Migration133to134_BudgetPeriods())

        newDb.query("SELECT name, amount, categoryIdsSerialized, orderId, period, createdAt FROM budgets").apply {
            moveToFirst() shouldBe true
            getString(0) shouldBe "Food"
            getDouble(1) shouldBe 300.5
            getString(2) shouldBe "c1,c2"
            getDouble(3) shouldBe 1.0
            getString(4) shouldBe "MONTH" // what every budget always was
            isNull(5) shouldBe true // never invented
            close()
        }
        newDb.close()
    }

    @Test
    fun migrate132to133_Indexes_onAnEmptyDatabase() {
        helper.createDatabase(TestDb, 132).close()
        helper.runMigrationsAndValidate(TestDb, 133, true, Migration132to133_Indexes()).apply {
            query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name LIKE 'index_%'").apply {
                moveToFirst()
                getInt(0) shouldBe Migration132to133_Indexes.INDEXES.size
                close()
            }
            close()
        }
    }

    @Test
    fun migrate131to132_AccountAppearance_keepsAccountsLookingTheSame() {
        val accountId = UUID.randomUUID().toString()
        helper.createDatabase(TestDb, 131).apply {
            execSQL(
                "INSERT INTO accounts (name, currency, color, icon, orderNum, includeInBalance, " +
                    "type, isSynced, isDeleted, id) VALUES " +
                    "('Wallet', 'INR', 42, 'cash', 2.0, 1, 'ASSET', 0, 0, '$accountId')"
            )
            close()
        }

        val newDb = helper.runMigrationsAndValidate(
            TestDb,
            132,
            true,
            Migration131to132_AccountAppearance()
        )

        newDb.query(
            "SELECT name, color, icon, logoKey, customLogoPath, backgroundStyle, backgroundColors, " +
                "backgroundAngle, backgroundImagePath, backgroundDim FROM accounts WHERE id = '$accountId'"
        ).apply {
            moveToFirst() shouldBe true
            getString(0) shouldBe "Wallet"
            getInt(1) shouldBe 42
            getString(2) shouldBe "cash"
            // Every appearance column is NULL: the account keeps its original look.
            for (columnIndex in 3..9) {
                isNull(columnIndex) shouldBe true
            }
            close()
        }
        newDb.close()
    }

    @Test
    fun migrate129to130_LoanIncludeNote() {
        helper.createDatabase(TestDb, 129).apply {
            val insertSql = """
                INSERT INTO loans (name, amount, type, color, icon, orderNum, accountId, isSynced, isDeleted, dateTime, id) 
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
            """.trimIndent()

            val preparedStatement = compileStatement(insertSql).apply {
                // Bind values
                bindString(1, "Loan 1")
                bindDouble(2, 123.50)
                bindString(3, LoanType.BORROW.name) // Assuming you store enum as name
                bindLong(4, 13)
                bindString(5, "ic")
                bindDouble(6, 3.14)
                bindString(7, UUID.randomUUID().toString())
                bindLong(8, 1)
                bindLong(9, 0)
                bindString(10, "")
                bindString(11, UUID.randomUUID().toString())
            }
            preparedStatement.executeInsert()
            close()
        }

        val newDb = helper.runMigrationsAndValidate(
            TestDb,
            130,
            true,
            Migration129to130_LoanIncludeNote()
        )

        newDb.query("SELECT * FROM loans").apply {
            moveToFirst() shouldBe true
            getString(0) shouldBe "Loan 1"
            getDouble(1) shouldBe 123.50
            getString(2) shouldBe LoanType.BORROW.name
        }
        newDb.close()
    }

    @Test
    fun migrate123to125_LoanDateTime() {
        // given
        helper.createDatabase(TestDb, 123).apply {
            // Database has schema version 1. Insert some data using SQL queries.
            // You can't use DAO classes because they expect the latest schema.
            val insertSql = """
                INSERT INTO loans (name, amount, type, color, icon, orderNum, accountId, isSynced, isDeleted, id) 
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
            """.trimIndent()

            // Assuming you have an instance of LoanEntity named loanEntity
            val preparedStatement = compileStatement(insertSql).apply {
                // Bind the values from your LoanEntity instance to the prepared statement
                bindString(1, "Loan 1")
                bindDouble(2, 123.50)
                bindString(3, LoanType.BORROW.name) // Assuming you store enum as name
                bindLong(4, 13)
                bindString(5, "ic")
                bindDouble(6, 3.14)
                bindString(7, UUID.randomUUID().toString())
                bindLong(8, 1)
                bindLong(9, 0)
                bindString(10, UUID.randomUUID().toString())
            }
            preparedStatement.executeInsert()
            close()
        }

        // when
        helper.runMigrationsAndValidate(
            TestDb,
            124,
            true,
            Migration123to124_LoanIncludeDateTime()
        )
        val newDb = helper.runMigrationsAndValidate(
            TestDb,
            125,
            true,
            Migration124to125_LoanEditDateTime()
        )

        // then
        newDb.query("SELECT * FROM loans").apply {
            moveToFirst() shouldBe true
            getString(0) shouldBe "Loan 1"
            getDouble(1) shouldBe 123.50
            getString(2) shouldBe LoanType.BORROW.name
        }
        newDb.close()
    }

    @Test
    fun migrate126to127_LoanRecordType() {
        // given
        val loanId = UUID.randomUUID().toString()
        val noteString = "here is your note"
        helper.createDatabase(TestDb, 126).apply {
            // Database has schema version 1. Insert some data using SQL queries.
            // You can't use DAO classes because they expect the latest schema.
            val insertSql = """
                INSERT INTO loan_records (loanId, amount, note, dateTime, interest, accountId, convertedAmount, isSynced, isDeleted, id) 
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
            """.trimIndent()
            // Assuming you have an instance of LoanRecordEntity named loanRecordEntity
            val preparedStatement = compileStatement(insertSql).apply {
                // Bind the values from your LoanRecordEntity instance to the prepared statement
                bindString(1, loanId)
                bindDouble(2, 123.50)
                bindString(3, noteString)
                bindString(4, "this will fail, LocalDateTimeNeeded")
                bindLong(5, 0) // interest
                bindString(6, UUID.randomUUID().toString())
                bindDouble(7, 3.14) // convertedAmount
                bindLong(8, 1)
                bindLong(9, 0)
                bindString(10, UUID.randomUUID().toString())
            }
            preparedStatement.executeInsert()
            close()
        }

        // when
        val newDb = helper.runMigrationsAndValidate(
            TestDb,
            127,
            true,
            Migration126to127_LoanRecordType()
        )

        // then
        newDb.query("SELECT * FROM loan_records").apply {
            moveToFirst() shouldBe true
            getString(0) shouldBe loanId
            getDouble(1) shouldBe 123.50
            getString(2) shouldBe noteString
            getString(10) shouldBe "DECREASE"
        }
        newDb.close()
    }

    @Test
    fun migrateAll() {
        // given:
        // Create earliest version of the database:
        // for Ivy Wallet versions below 106 are broken :/
        helper.createDatabase(TestDb, 106).apply {
            close()
        }

        // then:
        // Open latest version of the database.
        // Room validates and executes all migrations.
        Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            FernRoomDatabase::class.java,
            TestDb
        ).addMigrations(*FernRoomDatabase.migrations()).build().apply {
            openHelper.writableDatabase.close()
        }
    }

    /** TST-02: every migration from 125 (the oldest schema with today's money columns) keeps the money. */
    @Test
    fun migrateFrom125_keepsAccountsTransactionsAndRates() {
        val account = UUID.randomUUID().toString()
        val transaction = UUID.randomUUID().toString()
        helper.createDatabase(TestDb, 125).apply {
            execSQL(
                "INSERT INTO accounts (name, currency, color, orderNum, includeInBalance, isSynced, isDeleted, id) " +
                    "VALUES ('Cash', 'EUR', 1, 0.0, 1, 0, 0, '$account')"
            )
            execSQL(
                "INSERT INTO transactions (accountId, type, amount, title, dateTime, isSynced, isDeleted, id) " +
                    "VALUES ('$account', 'EXPENSE', 25000000.0, 'Car', 1600000000000, 0, 0, '$transaction')"
            )
            execSQL("INSERT INTO exchange_rates VALUES ('EUR', 'USD', 1.08, 0)")
            close()
        }

        val db = Room.databaseBuilder(
            InstrumentationRegistry.getInstrumentation().targetContext,
            FernRoomDatabase::class.java,
            TestDb
        ).addMigrations(*FernRoomDatabase.migrations()).build()
        db.openHelper.writableDatabase.apply {
            val joined = "SELECT a.name, a.type, t.amount, t.dateTime FROM transactions t " +
                "JOIN accounts a ON a.id = t.accountId"
            query(joined)
                .apply {
                    moveToFirst() shouldBe true
                    getString(0) shouldBe "Cash"
                    getString(1) shouldBe "ASSET"
                    getDouble(2) shouldBe 25000000.0
                    getLong(3) shouldBe 1600000000000
                    close()
                }
            query("SELECT rate, manualOverride, updatedAt FROM exchange_rates").apply {
                moveToFirst() shouldBe true
                getDouble(0) shouldBe 1.08
                getInt(1) shouldBe 0
                isNull(2) shouldBe true
                close()
            }
        }
        db.close()
    }

    @Test
    fun migrate134to135_CardDesigns_keepsAccountsAndLeavesTheDesignEmpty() {
        val accountId = UUID.randomUUID().toString()
        helper.createDatabase(TestDb, 134).apply {
            execSQL(
                "INSERT INTO accounts (name, currency, color, icon, orderNum, includeInBalance, type, backgroundStyle, " +
                    "backgroundColors, isSynced, isDeleted, id) VALUES " +
                    "('Card', 'INR', 42, 'cash', 2.0, 1, 'ASSET', 'Gradient', 'FFE91E63,FF3F51B5', 0, 0, '$accountId')"
            )
            close()
        }

        // Validates every table, column and index against the exported v135 schema.
        val newDb = helper.runMigrationsAndValidate(TestDb, 135, true, Migration134to135_CardDesigns())

        newDb.query(
            "SELECT name, backgroundStyle, backgroundColors, backgroundDesign FROM accounts WHERE id = '$accountId'"
        ).apply {
            moveToFirst() shouldBe true
            getString(0) shouldBe "Card"
            getString(1) shouldBe "Gradient"
            getString(2) shouldBe "FFE91E63,FF3F51B5"
            isNull(3) shouldBe true // the background it already had
            close()
        }
        newDb.close()
    }

    companion object {
        private const val TestDb = "migration-test"
    }
}
