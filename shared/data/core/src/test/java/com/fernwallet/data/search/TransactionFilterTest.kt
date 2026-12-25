@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.data.search

import com.fernwallet.base.model.TransactionType
import io.kotest.matchers.shouldBe
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class TransactionFilterTest {
    @Test
    fun `like pattern escapes wildcards and widens what SQLite can't fold`() {
        likePattern("100%") shouldBe "%100\\%%"
        likePattern("a_b") shouldBe "%a\\_b%"
        likePattern("c:\\x") shouldBe "%c:\\\\x%"
        likePattern("café") shouldBe "%caf_%"
        likePattern("\uD83C\uDF55 pizza") shouldBe "%_ p_zza%" // one emoji is one character for SQLite
        likePattern("kiwi") shouldBe "%__w_%" // `i`, `k`: lower-cased İ and the Kelvin sign
        likePattern("i\u0307zm") shouldBe "%_%zm%" // `İ` lower-cases to two characters
        likePattern("молоко") shouldBe "%______%" // still one position per character
        likePattern("") shouldBe "%%"
        likePattern("ab\u0000cd") shouldBe "%ab%" // SQLite would stop the pattern at NUL and drop the closing %
        likePattern("%".repeat(30_000)) shouldBe "%" + "\\%".repeat(1_000) + "%" // bounded prefix
    }

    @Test
    fun `text matches case-insensitively in Unicode, in the title or the description`() {
        val filter = TransactionFilter(includeText = listOf("Café"))
        filter.matchesText("CAFÉ Paris", null) shouldBe true
        filter.matchesText(null, "petit café") shouldBe true
        filter.matchesText("cafe", null) shouldBe false // SQL's `_` lets it through; the exact rule drops it
        TransactionFilter(includeText = listOf("İzmir")).matchesText("Taxi İzmir", null) shouldBe true
        TransactionFilter(includeText = listOf("i\u0307zmir")).matchesText("İzmir", null) shouldBe true
        TransactionFilter(includeText = listOf("молоко")).matchesText("МОЛОКО 2%", null) shouldBe true
    }

    @Test
    fun `text terms are trimmed, any one is enough, an empty term wants some text`() {
        TransactionFilter(includeText = listOf("  rent ")).matchesText("Rent", null) shouldBe true
        TransactionFilter(includeText = listOf("rent", "tax")).matchesText("Income tax", null) shouldBe true
        TransactionFilter(includeText = listOf("")).matchesText(null, null) shouldBe false
        TransactionFilter(includeText = listOf("")).matchesText("x", null) shouldBe true
        TransactionFilter().matchesText(null, null) shouldBe true
    }

    @Test
    fun `excluded text removes a match in either field`() {
        val filter = TransactionFilter(includeText = listOf("coffee"), excludeText = listOf("Work"))
        filter.matchesText("Coffee", "with work friends") shouldBe false
        filter.matchesText("Coffee", "alone") shouldBe true
    }

    @Test
    fun `an amount range may not be inverted`() {
        runCatching { AmountRange(BigDecimal.TEN, BigDecimal.ONE) }.isFailure shouldBe true
        AmountRange.exact(BigDecimal("12.30")).min shouldBe BigDecimal("12.30")
    }

    @Test
    fun `an empty filter is a plain select of the live rows`() {
        val query = TransactionFilterSql.build(TransactionFilter())
        query.sql shouldBe "SELECT t.* FROM transactions t WHERE t.isDeleted = 0 " +
            "ORDER BY t.dateTime DESC, t.dueDate ASC, t.id"
        query.args shouldBe emptyList()
    }

    @Test
    fun `every value is bound, in the order of the placeholders`() {
        val account = UUID.randomUUID()
        val category = UUID.randomUUID()
        val tag = UUID.randomUUID()
        val filter = TransactionFilter(
            includeText = listOf("a"),
            types = setOf(TransactionType.EXPENSE),
            accountIds = setOf(account),
            categoryIds = setOf(category, null),
            includeTagIds = setOf(tag),
            from = Instant.ofEpochMilli(1_000),
            to = Instant.ofEpochMilli(2_000),
            amount = AmountRange(BigDecimal("5"), BigDecimal("9")),
        )
        val query = TransactionFilterSql.build(filter, AmountContext("USD", mapOf("EUR" to 0.9)))

        parameterCount(query.sql) shouldBe query.args.size
        // nothing typed by the user is part of the statement text
        listOf("%a%", account.toString(), category.toString(), tag.toString()).forEach {
            query.sql.contains(it) shouldBe false
        }
        query.args.first() shouldBe "%a%"
        query.args.contains(account.toString()) shouldBe true
    }

    /** The parameters SQLite counts: a plain `?` is one more than the highest so far, `?n` is number n. */
    private fun parameterCount(sql: String): Int =
        Regex("\\?(\\d+)?").findAll(sql).fold(0) { highest, match ->
            match.groupValues[1].toIntOrNull()?.let { maxOf(highest, it) } ?: (highest + 1)
        }

    @Test
    fun `the rates are two bound values however many currencies there are`() {
        val rates = (0 until 5_000).associate { "ZA%04d".format(it) to 1.0 + it }
        val filter = TransactionFilter(amount = AmountRange(BigDecimal("5"), BigDecimal("9")))
        val few = TransactionFilterSql.build(filter, AmountContext("USD", mapOf("EUR" to 0.9)))
        val many = TransactionFilterSql.build(filter, AmountContext("USD", rates))

        many.args.size shouldBe few.args.size // rates string, base, and the two bounds
        parameterCount(many.sql) shouldBe many.args.size
        many.sql shouldBe few.sql
    }

    @Test
    fun `a hostile text can't change the statement`() {
        val evil = "'; DROP TABLE transactions; --"
        val query = TransactionFilterSql.build(TransactionFilter(includeText = listOf(evil, "x\u0000y")))
        query.sql.contains("DROP") shouldBe false
        parameterCount(query.sql) shouldBe query.args.size
    }

    @Test
    fun `a long list is one bound string, so it can't reach the variable limit`() {
        val many = List(5_000) { UUID.randomUUID() }.toSet()
        val query = TransactionFilterSql.build(TransactionFilter(accountIds = many))

        query.args.size shouldBe 2 // one delimited string for the account and one for the transfer's end
        query.sql.count { it == '?' } shouldBe 2
    }

    @Test
    fun `an amount filter needs the rates`() {
        runCatching {
            TransactionFilterSql.build(TransactionFilter(amount = AmountRange.exact(BigDecimal.ONE)))
        }.isFailure shouldBe true
    }

    @Test
    fun `saved period, filters and recent searches survive and never crash on bad text`() {
        val filter = SavedFilter(id = "1", name = "Rent", includeText = listOf("rent"), minAmount = "10.50")
        SavedFilterStore.decode(SavedFilterStore.encode(listOf(filter))) shouldBe listOf(filter)
        SavedFilterStore.decode("not json") shouldBe emptyList()
        SavedFilterStore.decode(null) shouldBe emptyList()
        SavedFilterStore.decode("""[{"id":"","name":"x"}]""") shouldBe emptyList() // no id: unusable
        filter.amountRange() shouldBe AmountRange(BigDecimal("10.50"), null)
        SavedFilter(id = "2", name = "x", minAmount = "abc").amountRange() shouldBe null
        listOf("a", "not-a-uuid", UUID(0, 1).toString()).toUuidSet() shouldBe setOf(UUID(0, 1))

        RecentSearchStore.withRecent(listOf("a", "b"), " B ") shouldBe listOf("B", "a")
        RecentSearchStore.withRecent(listOf("a"), "   ") shouldBe listOf("a")
        RecentSearchStore.withRecent(listOf("a"), "x".repeat(101)) shouldBe listOf("a")
        RecentSearchStore.withRecent(List(8) { "q$it" }, "new").size shouldBe 8
        RecentSearchStore.withRecent(List(8) { "q$it" }, "new").first() shouldBe "new"
    }
}
