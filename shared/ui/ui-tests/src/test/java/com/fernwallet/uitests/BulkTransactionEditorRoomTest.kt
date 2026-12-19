@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.legacy.Theme
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.RoomDbTransactionRunner
import com.fernwallet.data.db.dao.write.WriteTransactionDao
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.AccountTypeCreditCard
import com.fernwallet.data.db.entity.SettingsEntity
import com.fernwallet.data.db.entity.TagAssociationEntity
import com.fernwallet.data.db.entity.TagEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.domain.bulk.BulkChange
import com.fernwallet.domain.bulk.BulkSkip
import com.fernwallet.domain.bulk.BulkTransactionEditor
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
    private lateinit var db: FernRoomDatabase
    private val cash = AccountEntity(name = "Cash", currency = "USD", color = 0)
    private val bank = AccountEntity(name = "Bank", currency = "USD", color = 0)
    private val euro = AccountEntity(name = "Euro", currency = "EUR", color = 0)
    private val card = AccountEntity(name = "Card", currency = "USD", color = 0, type = AccountTypeCreditCard)
    private val food = UUID.randomUUID()
    private val fun_ = UUID.randomUUID()

    @Before
    fun seed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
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
        tagDao = db.tagDao,
        settingsDao = db.settingsDao,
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

    private suspend fun tag(name: String): UUID = UUID.randomUUID().also {
        db.writeTagDao.save(TagEntity(it, name, null, 0, null, 0.0, Instant.EPOCH, false, Instant.EPOCH))
    }

    private suspend fun tagsOf(id: UUID) =
        db.tagAssociationDao.findAllByAssociatedIds(listOf(id)).map { it.tagId }.toSet()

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
        val (a, b, c) = listOf("a", "b", "c").map { tag(it) }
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
    fun `deleting takes the tags along, and Undo puts back exactly those of the rows it restores`(): Unit = runBlocking {
        val kept = tag("kept")
        val gone = tag("gone")
        val a = row()
        val b = row()
        val c = row()
        save(a, b, c)
        db.writeTagAssociationDao.save(listOf(a to kept, a to gone, b to kept, c to kept).map { (t, tag) ->
            TagAssociationEntity(tag, t.id, Instant.EPOCH, false)
        })

        val outcome = editor().apply(listOf(a.id, b.id), BulkChange.Delete)

        outcome.changed shouldBe 2
        // no association points at a transaction that is gone; the one that stayed keeps its tag
        db.tagAssociationDao.findAll().map { it.associatedId }.toSet() shouldBe setOf(c.id)

        // a tag deleted meanwhile is not attached again; a row edited meanwhile is not restored
        db.writeTagDao.deleteById(gone)
        db.writeTransactionDao.save(b.copy(amount = 99.0)) // there again, but not as the delete left it
        val result = outcome.undo!!.undo()

        result.restored shouldBe 1
        result.conflicts shouldBe 1
        tagsOf(a.id) shouldBe setOf(kept)
        tagsOf(b.id) shouldBe setOf() // not this Undo's to give tags to
        tagsOf(c.id) shouldBe setOf(kept)
    }

    @Test
    fun `Undo of a tag change leaves a transaction that was deleted since alone`(): Unit = runBlocking {
        val t = tag("t")
        val kept = row()
        val removed = row()
        save(kept, removed)
        val outcome = editor().apply(listOf(kept.id, removed.id), BulkChange.ChangeTags(setOf(t), emptySet()))
        outcome.changed shouldBe 2

        db.writeTransactionDao.deleteById(removed.id) // its tag row is left behind on purpose: Undo must not touch it
        val result = outcome.undo!!.undo()

        result.restored shouldBe 1
        result.conflicts shouldBe 1
        tagsOf(kept.id) shouldBe setOf()
        tagsOf(removed.id) shouldBe setOf(t)
    }

    @Test
    fun `Undo writes nothing once the wallet was replaced, even if that happens while it runs`(): Unit = runBlocking {
        val a = row()
        val b = row()
        save(a, b)
        // replaced before the Undo starts
        var replaced = false
        val first = editor().apply(listOf(a.id, b.id), BulkChange.Delete) { !replaced }
        replaced = true
        first.undo!!.undo().let { (it.restored to it.conflicts) shouldBe (0 to 2) }
        db.transactionDao.findAll() shouldBe emptyList()

        // replaced after the Undo's own writes, before it commits: they are rolled back
        save(a, b)
        var calls = 0
        val second = editor().apply(listOf(a.id, b.id), BulkChange.Delete) { ++calls <= 1 }
        second.undo!!.undo().let { (it.restored to it.conflicts) shouldBe (0 to 2) }
        db.transactionDao.findAll() shouldBe emptyList()
    }

    @Test
    fun `a tag that no longer exists is not added`(): Unit = runBlocking {
        val live = tag("live")
        val x = row()
        save(x)

        val outcome = editor().apply(listOf(x.id), BulkChange.ChangeTags(setOf(live, UUID.randomUUID()), emptySet()))

        outcome.changed shouldBe 1
        tagsOf(x.id) shouldBe setOf(live)
        outcome.undo!!.undo().restored shouldBe 1 // not a conflict because of the tag that was never attached
        tagsOf(x.id) shouldBe setOf()
    }

    @Test
    fun `an account with no or a blank currency is in the base currency when moving`(): Unit = runBlocking {
        db.writeSettingsDao.save(SettingsEntity(Theme.AUTO, "EUR", 0.0, ""))
        val bare = AccountEntity(name = "Bare", currency = null, color = 0)
        val blank = AccountEntity(name = "Blank", currency = "  ", color = 0)
        db.writeAccountDao.saveMany(listOf(bare, blank))
        val fromBare = row(account = bare)
        val fromBlank = row(account = blank)
        val fromEuro = row(account = euro)
        val fromUsd = row(account = cash)
        save(fromBare, fromBlank, fromEuro, fromUsd)

        // base currency EUR: the two without a currency and the euro account are interchangeable, USD is not
        val toBlank = editor().apply(listOf(fromBare.id, fromEuro.id, fromUsd.id), BulkChange.MoveToAccount(blank.id))
        toBlank.changed shouldBe 2
        toBlank.skipped shouldBe mapOf(BulkSkip.OtherCurrency to 1)
        val toEuro = editor().apply(listOf(fromBlank.id), BulkChange.MoveToAccount(euro.id))
        toEuro.changed shouldBe 1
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
