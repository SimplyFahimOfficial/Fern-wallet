package com.fernwallet.wallet

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.ui.R
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** INT-02: skipping a planned payment is immediate and undoable, and a skip is never regenerated. */
@RunWith(AndroidJUnit4::class)
class SkipWithUndoRoomTest {
    private lateinit var db: FernRoomDatabase
    private lateinit var fx: PlannedPaymentsFixture

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
        fx = PlannedPaymentsFixture(context, db)
        runBlocking { fx.givenWallet() }
    }

    @After
    fun tearDown() = db.close()

    private suspend fun undo() = fx.offers.last().undo()

    @Test
    fun skippingARecurringOccurrenceOffersUndoAndUndoRestoresTheExactRow(): Unit = runBlocking {
        val rule = fx.rule("2027-03-10T09:00:00Z")
        val rows = fx.givenRule(rule)
        val skipped = rows[1]

        fx.logic.settleById(skipped.id, pay = false) shouldBe true

        db.transactionDao.findById(skipped.id) shouldBe skipped.copy(isDeleted = true)
        db.transactionDao.findAll().none { it.id == skipped.id } shouldBe true
        fx.offers.single().text shouldBe R.string.planned_skipped

        undo()

        db.transactionDao.findById(skipped.id) shouldBe skipped
        fx.rows(rule) shouldBe rows
    }

    @Test
    fun aTopUpBetweenSkipAndUndoMakesNoDuplicateAndNoRegeneration(): Unit = runBlocking {
        val rule = fx.rule("2027-03-10T09:00:00Z")
        val rows = fx.givenRule(rule)
        fx.logic.settleById(rows.last().id, pay = false)

        fx.clock.now = fx.clock.now.plusSeconds(3600)
        fx.topUp.topUpAll()
        fx.topUp.topUpAll()
        fx.rows(rule).size shouldBe rows.size // the skipped last occurrence is not made again

        undo()
        undo() // a second Undo is harmless
        fx.rows(rule) shouldBe rows
    }

    @Test
    fun skippingTheSameRowTwiceFromAStaleListOffersOneUndo(): Unit = runBlocking {
        val rows = fx.givenRule(fx.rule("2027-03-10T09:00:00Z"))
        fx.logic.settleById(rows[0].id, pay = false) shouldBe true

        fx.logic.settleById(rows[0].id, pay = false) // a double tap: the row is skipped already

        fx.offers.size shouldBe 1
    }

    @Test
    fun skippingAOneTimePaymentAndUndoBringBackTheRowAndItsRule(): Unit = runBlocking {
        val rule = fx.rule("2027-03-15T09:00:00Z", type = null, oneTime = true)
        val row = fx.givenRule(rule).single()

        fx.logic.settleById(row.id, pay = false)
        db.plannedPaymentRuleDao.findById(rule.id) shouldBe null
        db.transactionDao.findById(row.id) shouldBe null

        undo()

        db.plannedPaymentRuleDao.findById(rule.id) shouldBe rule
        db.transactionDao.findById(row.id) shouldBe row
    }

    @Test
    fun undoDoesNotBringBackARowOfARuleThatWasDeletedMeanwhile(): Unit = runBlocking {
        val rule = fx.rule("2027-03-10T09:00:00Z")
        val rows = fx.givenRule(rule)
        fx.logic.settleById(rows[1].id, pay = false)
        db.writePlannedPaymentRuleDao.deleteById(rule.id)
        db.writeTransactionDao.deletedByRecurringRuleIdAndNoDateTime(rule.id)

        undo()

        fx.rows(rule) shouldBe emptyList()
    }

    @Test
    fun skippingSeveralAtOnceIsOneUndo(): Unit = runBlocking {
        val rule = fx.rule("2027-03-10T09:00:00Z")
        val rows = fx.givenRule(rule)

        fx.logic.payOrGet(
            rows.take(3).map { fx.transactions.findById(com.fernwallet.data.model.TransactionId(it.id))!! },
            skipTransaction = true
        ) {}

        fx.rows(rule).count { it.isDeleted } shouldBe 3
        undo()
        fx.rows(rule) shouldBe rows
    }

    @Test
    fun payingStaysWhatItWas(): Unit = runBlocking {
        val rule = fx.rule("2027-03-10T09:00:00Z")
        val rows = fx.givenRule(rule)

        fx.logic.settleById(rows[0].id, pay = true) shouldBe true

        val paid = db.transactionDao.findById(rows[0].id)!!
        paid.dateTime shouldBe fx.clock.now
        paid.paidForDateTime shouldBe rows[0].dueDate
        paid.isDeleted shouldBe false
        fx.offers shouldBe emptyList()
        fx.topUp.topUpAll()
        fx.rows(rule).count { it.paidForDateTime == rows[0].dueDate } shouldBe 1
        fx.rows(rule).size shouldBe rows.size
    }
}
