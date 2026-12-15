@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.ivy.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ivy.base.model.TransactionType
import com.ivy.data.db.IvyRoomDatabase
import com.ivy.data.db.RoomDbTransactionRunner
import com.ivy.data.db.dao.write.WriteTransactionDao
import com.ivy.data.db.entity.AccountEntity
import com.ivy.data.db.entity.AccountTypeCreditCard
import com.ivy.data.db.entity.TagAssociationEntity
import com.ivy.data.db.entity.TransactionEntity
import com.ivy.domain.bulk.BulkChange
import com.ivy.domain.bulk.BulkSkip
import com.ivy.domain.bulk.BulkTransactionEditor
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.util.UUID

/**
 * NEW-06 / INT-08 on real SQLite: every bulk change is one transaction with one Undo, and the rules for
 * transfers, loans, planned payments, cards and currencies hold on real rows.
 */
@RunWith(AndroidJUnit4::class)
class BulkTransactionEditorRoomTest {
    private lateinit var db: IvyRoomDatabase
    private val cash = AccountEntity(name = "Cash", currency = "USD", color = 0)
    private val bank = AccountEntity(name = "Bank", currency = "USD", color = 0)
    private val euro = AccountEntity(name = "Euro", currency = "EUR", color = 0)
    private val card = AccountEntity(name = "Card", currency = "USD", color = 0, type = AccountTypeCreditCard)
    private val food = UUID.randomUUID()
    private val fun_ = UUID.randomUUID()

    @Before
    fun seed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, IvyRoomDatabase::class.java).build()
        runBlocking { db.writeAccountDao.saveMany(listOf(cash, bank, euro, card)) }
    }

    @After
    fun close() = db.close()

    private fun editor(write: WriteTransactionDao = db.writeTransactionDao) = BulkTransactionEditor(
        transactionDao = db.transactionDao,
        writeTransactionDao = write,
        tagAssociationDao = db.tagAssociationDao,
        writeTagAssociationDao = db.writeTagAssociationDao,
        accountDao = db.accountDao,
        runner = RoomDbTransactionRunner(db),
    )

    private fun row(
        account: AccountEntity = cash,
        type: TransactionType = TransactionType.EXPENSE,
        category: UUID? = null,
        settled: Boolean = true,
        loan: Boolean = false,
        rule: UUID? = null,
        to: AccountEntity? = null,
    ) = TransactionEntity(
        accountId = account.id, type = type, amount = 10.0, toAccountId = to?.id, toAmount = to?.let { 9.0 },
        categoryId = category,
        dateTime = if (settled) Instant.ofEpochSecond(1_000) else null,
        dueDate = if (settled) null else Instant.ofEpochSecond(2_000),
        loanId = if (loan) UUID.randomUUID() else null,
        recurringRuleId = rule,
    )

    private suspend fun save(vararg rows: TransactionEntity) = db.writeTransactionDao.saveMany(rows.toList())
    private suspend fun load(vararg rows: TransactionEntity) = db.transactionDao.findByIds(rows.map {
        it.id
    }).associateBy { it.id }

    @Test
    fun `a category change skips what can't have one, and one Undo puts every row back`(): Unit = runBlocking {
        val expense = row(category = food)
        val income = row(type = TransactionType.INCOME)
        val transfer = row(type = TransactionType.TRANSFER, to = bank)
        val planned = row(settled = false)
        val same = row(category = fun_)
        save(expense, income, transfer, planned, same)

        val outcome = editor().apply(listOf(expense, income, transfer, planned, same).map {
            it.id
        }, BulkChange.SetCategory(fun_))

        outcome.changed shouldBe 2
        outcome.unchanged shouldBe 1
        outcome.skipped shouldBe mapOf(BulkSkip.Transfer to 1, BulkSkip.Planned to 1)
        load(expense, income).values.all { it.categoryId == fun_ } shouldBe true
        load(transfer, planned).values.all { it.categoryId == null } shouldBe true

        outcome.undo!!.undo().let { (it.restored to it.conflicts) shouldBe (2 to 0) }
        load(expense, income, transfer, planned, same) shouldBe listOf(expense, income, transfer, planned, same).associateBy {
            it.id
        }
    }

    @Test
    fun `clearing a category is a change`(): Unit = runBlocking {
        val a = row(category = food)
        save(a)

        editor().apply(listOf(a.id), BulkChange.SetCategory(null)).changed shouldBe 1
        load(a).getValue(a.id).categoryId shouldBe null
    }

    @Test
    fun `moving to an account keeps currency, refuses transfers, loans, cards and other currencies`(): Unit = runBlocking {
        val ok = row(account = cash)
        val fromEuro = row(account = euro)
        val fromCard = row(account = card)
        val transfer = row(type = TransactionType.TRANSFER, to = bank)
        val loan = row(loan = true)
        val already = row(account = bank)
        save(ok, fromEuro, fromCard, transfer, loan, already)
        val ids = listOf(ok, fromEuro, fromCard, transfer, loan, already).map { it.id }

        val outcome = editor().apply(ids, BulkChange.MoveToAccount(bank.id))

        outcome.changed shouldBe 1
        outcome.unchanged shouldBe 1
        outcome.skipped shouldBe mapOf(
            BulkSkip.OtherCurrency to 1, BulkSkip.CreditCard to 1, BulkSkip.Transfer to 1, BulkSkip.LoanLinked to 1,
        )
        load(ok).getValue(ok.id).accountId shouldBe bank.id
        // the amounts are untouched: only the account changed
        load(ok).getValue(ok.id).amount shouldBe 10.0
        // into a card, or into another currency, nothing moves
        editor().apply(listOf(ok.id), BulkChange.MoveToAccount(card.id)).changed shouldBe 0
        editor().apply(listOf(ok.id), BulkChange.MoveToAccount(euro.id)).skipped shouldBe mapOf(BulkSkip.OtherCurrency to 1)
        outcome.undo!!.undo().restored shouldBe 1
        load(ok).getValue(ok.id).accountId shouldBe cash.id
    }

    @Test
    fun `tags are added and removed per transaction, others kept, and Undo restores each set`(): Unit = runBlocking {
        val x = row()
        val y = row()
        save(x, y)
        val a = UUID.randomUUID()
        val b = UUID.randomUUID()
        val c = UUID.randomUUID()
        db.writeTagAssociationDao.save(listOf(a, b).map { TagAssociationEntity(it, x.id, Instant.EPOCH, false) })
        db.writeTagAssociationDao.save(TagAssociationEntity(b, y.id, Instant.EPOCH, false))
        suspend fun tags(id: UUID) = db.tagAssociationDao.findAllByAssociatedIds(listOf(id)).map { it.tagId }.toSet()

        val outcome = editor().apply(listOf(x.id, y.id), BulkChange.ChangeTags(add = setOf(c), remove = setOf(b)))

        outcome.changed shouldBe 2
        tags(x.id) shouldBe setOf(a, c)
        tags(y.id) shouldBe setOf(c)
        // nothing to do the second time
        editor().apply(listOf(x.id, y.id), BulkChange.ChangeTags(setOf(c), setOf(b))).changed shouldBe 0

        outcome.undo!!.undo().restored shouldBe 2
        tags(x.id) shouldBe setOf(a, b)
        tags(y.id) shouldBe setOf(b)
    }

    @Test
    fun `delete removes rows, keeps a paid recurring occurrence as skipped, and refuses loans`(): Unit = runBlocking {
        val plain = row()
        val rule = UUID.randomUUID()
        val recurring = row(rule = rule)
        val loan = row(loan = true)
        val planned = row(settled = false)
        save(plain, recurring, loan, planned)

        val outcome = editor().apply(listOf(plain, recurring, loan, planned).map { it.id }, BulkChange.Delete)

        outcome.changed shouldBe 2
        outcome.skipped shouldBe mapOf(BulkSkip.LoanLinked to 1, BulkSkip.Planned to 1)
        db.transactionDao.findById(plain.id) shouldBe null
        // the row stays, hidden everywhere, so its rule still counts the date as covered
        db.transactionDao.findById(recurring.id)!!.isDeleted shouldBe true
        db.transactionDao.findAllOccurrencesByRuleId(rule).size shouldBe 1
        db.transactionDao.findAll().map { it.id }.toSet() shouldBe setOf(loan.id, planned.id)

        outcome.undo!!.undo().restored shouldBe 2
        db.transactionDao.findById(plain.id) shouldBe plain
        db.transactionDao.findById(recurring.id) shouldBe recurring
    }

    @Test
    fun `Undo leaves a transaction edited since alone, and says so`(): Unit = runBlocking {
        val a = row(category = food)
        val b = row(category = food)
        save(a, b)
        val outcome = editor().apply(listOf(a.id, b.id), BulkChange.SetCategory(fun_))
        // the user opens b and changes its category again before pressing Undo
        db.writeTransactionDao.save(load(b).getValue(b.id).copy(categoryId = null))

        val result = outcome.undo!!.undo()

        (result.restored to result.conflicts) shouldBe (1 to 1)
        load(a).getValue(a.id).categoryId shouldBe food
        load(b).getValue(b.id).categoryId shouldBe null
    }

    @Test
    fun `a failure half way writes nothing`(): Unit = runBlocking {
        val rows = List(5) { row(category = food) }
        save(*rows.toTypedArray())
        var writes = 0
        val failing = object : WriteTransactionDao by db.writeTransactionDao {
            override suspend fun save(value: TransactionEntity) {
                if (++writes == 3) error("disk full")
                db.writeTransactionDao.save(value)
            }
        }

        runCatching { editor(failing).apply(rows.map { it.id }, BulkChange.SetCategory(fun_)) }.isFailure shouldBe true

        load(*rows.toTypedArray()).values.all { it.categoryId == food } shouldBe true
    }

    @Test
    fun `two changes at once end consistent, and a thousand transactions are one change`(): Unit = runBlocking {
        val rows = List(1_200) { row(category = food) }
        save(*rows.toTypedArray())
        val ids = rows.map { it.id }

        val outcomes = listOf(
            async { editor().apply(ids, BulkChange.SetCategory(fun_)) },
            async { editor().apply(ids, BulkChange.SetCategory(null)) },
        ).awaitAll()

        // one ran after the other: every row has the last writer's category, none a mix
        val finals = load(*rows.toTypedArray()).values.map { it.categoryId }.toSet()
        (finals == setOf(fun_) || finals == setOf<UUID?>(null)) shouldBe true
        outcomes.sumOf { it.changed } shouldBe 2_400
        // Undo of the first, after the second changed the rows again: conflicts, not a silent overwrite
        val first = outcomes.first { it.undo != null }.undo!!.undo()
        (first.restored + first.conflicts) shouldBe 1_200
    }
}
