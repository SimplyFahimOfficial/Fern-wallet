package com.fernwallet.uitests

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.db.FernRoomDatabase
import com.fernwallet.data.db.entity.AccountEntity
import com.fernwallet.data.db.entity.TransactionEntity
import com.fernwallet.data.search.TransactionFilter
import com.fernwallet.data.search.TransactionFilterSql
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Real SQLite on the JVM (Robolectric). The hot queries use the PERF-02 indexes (the SQL is the
 * DAOs' own, with `?` for the arguments), and the search query escapes LIKE wildcards.
 */
@RunWith(AndroidJUnit4::class)
class QueryPlanRoomTest {
    private lateinit var db: FernRoomDatabase

    @Before
    fun createDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, FernRoomDatabase::class.java).build()
    }

    @After
    fun closeDb() = db.close()

    private fun plan(sql: String): String = db.openHelper.writableDatabase
        .query("EXPLAIN QUERY PLAN $sql", Array<Any?>(sql.count { it == '?' }) { "x" })
        .use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("detail"))) }
        }.joinToString("\n")

    @Test
    fun `hot queries search an index instead of scanning the table`() {
        val between = "dateTime >= ? AND dateTime <= ? ORDER BY dateTime DESC"
        mapOf(
            "SELECT * FROM transactions WHERE isDeleted = 0 AND accountId = ? AND $between" to
                "index_transactions_accountId_dateTime",
            "SELECT * FROM transactions WHERE isDeleted = 0 AND toAccountId = ? AND $between" to
                "index_transactions_toAccountId_dateTime",
            "SELECT * FROM transactions WHERE isDeleted = 0 AND (categoryId = ?) AND $between" to
                "index_transactions_categoryId_dateTime",
            "SELECT * FROM transactions WHERE isDeleted = 0 AND $between" to "index_transactions_dateTime",
            "SELECT * FROM transactions WHERE isDeleted = 0 AND dueDate >= ? AND dueDate <= ? ORDER BY dueDate ASC" to
                "index_transactions_dueDate",
            "SELECT * FROM transactions WHERE isDeleted = 0 AND recurringRuleId = ? ORDER BY dateTime DESC" to
                "index_transactions_recurringRuleId",
            "SELECT * FROM transactions WHERE isDeleted = 0 AND loanId = ?" to "index_transactions_loanId",
            "SELECT * FROM transactions WHERE isDeleted = 0 AND loanRecordId = ?" to "index_transactions_loanRecordId",
            "SELECT * FROM tags_association WHERE associatedId = ?" to "index_tags_association_associatedId",
            "SELECT * FROM loan_records WHERE loanId = ? AND isDeleted = 0 ORDER BY dateTime DESC" to
                "index_loan_records_loanId",
        ).forEach { (sql, index) -> plan(sql) shouldContain "USING INDEX $index" }
    }

    @Test
    fun `search finds literal wildcards and backslashes, ASCII in any case, nothing deleted`(): Unit = runBlocking {
        val account = AccountEntity(name = "Cash", currency = "EUR", color = 0)
        db.writeAccountDao.save(account)
        val titles = listOf("100% done", "100 done", "a_b", "axb", "c:\\x", "c:x", "Café", "CAFÉ", "Coffee", "İzmir")
        fun expense(title: String?, description: String? = null, second: Long = 0, deleted: Boolean = false) =
            TransactionEntity(
                accountId = account.id,
                type = TransactionType.EXPENSE,
                amount = 1.0,
                title = title,
                description = description,
                dateTime = Instant.ofEpochSecond(second),
                isDeleted = deleted,
            )
        titles.forEachIndexed { i, title -> db.writeTransactionDao.save(expense(title, second = i.toLong())) }
        db.writeTransactionDao.save(expense(title = null, description = "coffee beans"))
        db.writeTransactionDao.save(expense(title = "coffee", deleted = true))
        suspend fun search(term: String) = db.transactionDao
            .findAllByFilter(TransactionFilterSql.build(TransactionFilter(includeText = listOf(term))).toSupportQuery())
            .map { it.title ?: it.description }

        search("100%") shouldBe listOf("100% done")
        search("a_b") shouldBe listOf("a_b")
        search("c:\\x") shouldBe listOf("c:\\x")
        // `_` stands for a character SQLite can't fold; the repository then keeps exact matches.
        search("caf\u00e9") shouldBe listOf("CAFÉ", "Café")
        search("COFFEE") shouldBe listOf("Coffee", "coffee beans") // newest first, description too
        search("i\u0307zmir") shouldBe listOf("İzmir") // lower-cased İ is i, U+0307
        search("nothing") shouldBe emptyList()
        // LIKE stops at NUL, so such rows always reach the exact Kotlin filter with their full text.
        db.writeTransactionDao.save(expense(title = "Trip", description = "memo\u0000valet"))
        search("valet") shouldBe listOf("Trip")
        // A substring search reads every row: one query per (debounced) search, not one per keystroke.
        val like = "title LIKE ? ESCAPE '\\' OR description LIKE ? ESCAPE '\\' " +
            "OR instr(title, char(0)) > 0 OR instr(description, char(0)) > 0"
        plan("SELECT * FROM transactions WHERE isDeleted = 0 AND ($like)") shouldNotContain "INDEX"
    }
}
