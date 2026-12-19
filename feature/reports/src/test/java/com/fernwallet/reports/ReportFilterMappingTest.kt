@file:Suppress("MaximumLineLength", "MaxLineLength", "Wrapping", "ArgumentListWrapping", "VariableNaming", "MagicNumber")

package com.fernwallet.reports

import android.content.Context
import com.fernwallet.base.legacy.appContext
import com.fernwallet.base.model.TransactionType
import com.fernwallet.data.model.Category
import com.fernwallet.data.model.CategoryId
import com.fernwallet.data.model.TagId
import com.fernwallet.data.model.primitive.ColorInt
import com.fernwallet.data.model.primitive.NotBlankTrimmedString
import com.fernwallet.legacy.data.model.FromToTimeRange
import com.fernwallet.legacy.data.model.TimePeriod
import com.fernwallet.legacy.datamodel.Account
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class ReportFilterMappingTest {
    @Before
    fun appContextForMonthNames() {
        appContext = mockk<Context>(relaxed = true) // Month names come from resources
    }

    private val cash = Account("Cash", color = 0)
    private val card = Account("Card", color = 0)
    private val unspecified = category("Unspecified")
    private val food = category("Food")
    private val fun_ = category("Fun")
    private val tag = TagId(UUID.randomUUID())
    private val range = FromToTimeRange(Instant.ofEpochSecond(10), Instant.ofEpochSecond(20))

    private fun category(name: String) = Category(
        name = NotBlankTrimmedString.unsafe(name),
        color = ColorInt(0),
        icon = null,
        id = CategoryId(UUID.randomUUID()),
        orderNum = 0.0,
    )

    private fun filter() = ReportFilter(
        trnTypes = listOf(TransactionType.EXPENSE, TransactionType.TRANSFER),
        period = TimePeriod(fromToRange = range),
        accounts = listOf(cash),
        categories = listOf(unspecified, food),
        currency = "USD",
        minAmount = 5.0,
        maxAmount = 9.5,
        includeKeywords = listOf("rent"),
        excludeKeywords = listOf("late"),
        includedTags = listOf(tag),
        excludedTags = emptyList(),
    )

    @Test
    fun `the report filter becomes the shared one, with Reports' transfer and category rules`() {
        val shared = filter().toTransactionFilter(range, unspecified.id.value)

        shared.types shouldBe setOf(TransactionType.EXPENSE, TransactionType.TRANSFER)
        shared.accountIds shouldBe setOf(cash.id)
        shared.categoryIds shouldBe setOf(null, food.id.value) // Unspecified is "no category"
        shared.transfersIgnoreCategory shouldBe true
        shared.includeText shouldBe listOf("rent")
        shared.excludeText shouldBe listOf("late")
        shared.includeTagIds shouldBe setOf(tag.value)
        shared.from shouldBe range.from
        shared.to shouldBe range.to
        shared.amount?.min?.compareTo(BigDecimal("5")) shouldBe 0
        shared.amount?.max?.compareTo(BigDecimal("9.5")) shouldBe 0
    }

    @Test
    fun `no amount bounds means no amount filter`() {
        filter().copy(minAmount = null, maxAmount = null)
            .toTransactionFilter(range, unspecified.id.value).amount shouldBe null
    }

    @Test
    fun `a saved filter comes back as it was, with this month kept relative`() {
        val saved = filter().copy(period = TimePeriod.currentMonth(1))
            .toSaved("id", "Rent", startDayOfMonth = 1, unspecifiedCategoryId = unspecified.id.value)

        saved.period?.kind shouldBe "this_month"
        val back = saved.toReportFilter(
            "USD",
            listOf(cash, card),
            listOf(unspecified, food, fun_),
            unspecified.id.value,
            1
        )

        back.accounts shouldBe listOf(cash)
        back.categories shouldBe listOf(unspecified, food)
        back.trnTypes shouldBe listOf(TransactionType.EXPENSE, TransactionType.TRANSFER)
        back.minAmount shouldBe 5.0
        back.maxAmount shouldBe 9.5
        back.includeKeywords shouldBe listOf("rent")
        back.excludeKeywords shouldBe listOf("late")
        back.includedTags shouldBe listOf(tag)
        back.period shouldBe TimePeriod.currentMonth(1)
    }

    @Test
    fun `deleted accounts and categories are dropped, and a filter left with none uses all`() {
        val saved = filter().toSaved("id", "x", 1, unspecified.id.value)

        val gone = saved.toReportFilter("USD", listOf(card), listOf(fun_), unspecified.id.value, 1)

        gone.accounts shouldBe listOf(card)
        gone.categories shouldBe listOf(fun_)
    }

    @Test
    fun `a search saved without types or a date opens as every type, this month`() {
        val search = com.fernwallet.data.search.SavedFilter(id = "s", name = "coffee", includeText = listOf("coffee"))

        val report = search.toReportFilter("USD", listOf(cash), listOf(food), unspecified.id.value, 1)

        report.trnTypes shouldBe TransactionType.entries
        report.period shouldBe TimePeriod.currentMonth(1)
        report.includeKeywords shouldBe listOf("coffee")
        report.validate() shouldBe true
    }

    @Test
    fun `the default report is this month, every account, category and type`() {
        val default = defaultReportFilter("EUR", listOf(cash, card), listOf(unspecified, food), 1)

        default.accounts.size shouldBe 2
        default.categories.size shouldBe 2
        default.trnTypes shouldBe TransactionType.entries
        default.currency shouldBe "EUR"
        default.validate() shouldBe true
    }
}
