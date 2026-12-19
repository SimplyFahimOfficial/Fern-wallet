package com.fernwallet.wallet.domain.deprecated.logic.csv

import com.fernwallet.legacy.domain.deprecated.logic.csv.model.ImportType
import com.fernwallet.wallet.domain.deprecated.logic.csv.model.RowMapping
import io.kotest.matchers.shouldBe
import org.junit.Test

/**
 * The import presets as they are today, pinned (PR-10 Part C, section 15): the column of every field for each
 * supported app. This is a **characterisation** of the old importer, not proof that it reads a real export: the
 * repository has no real export file of any app (see docs/FERN_WALLET_MASTER_PLAN.md, section 13). Replacing the
 * old importer by presets of the reviewed one has to reproduce each line below on a real sample first; until then
 * a change to a mapping fails here and has to be made on purpose.
 */
@OptIn(ExperimentalStdlibApi::class)
class ImportPresetsPinnedTest {
    private val mapper = CSVMapper()

    private fun describe(m: RowMapping): String = listOf(
        "type" to m.type, "defaultTypeToExpense" to m.defaultTypeToExpense.takeIf { it }, "amount" to m.amount,
        "account" to m.account, "accountCurrency" to m.accountCurrency, "accountOrderNum" to m.accountOrderNum,
        "accountColor" to m.accountColor, "accountIcon" to m.accountIcon, "date" to m.date,
        "dateOnlyFormat" to m.dateOnlyFormat, "dateTimeFormat" to m.dateTimeFormat, "timeOnly" to m.timeOnly,
        "dueDate" to m.dueDate, "transferAmount" to m.transferAmount, "toAccount" to m.toAccount,
        "toAmount" to m.toAmount, "toAccountCurrency" to m.toAccountCurrency, "toAccountColor" to m.toAccountColor,
        "toAccountOrderNum" to m.toAccountOrderNum, "toAccountIcon" to m.toAccountIcon, "category" to m.category,
        "categoryOrderNum" to m.categoryOrderNum, "categoryColor" to m.categoryColor,
        "categoryIcon" to m.categoryIcon, "title" to m.title, "description" to m.description, "id" to m.id,
        "fernExport" to m.fernExport.takeIf { it },
    ).filter { it.second != null }.joinToString(" ") { "${it.first}=${it.second}" }

    private fun all(): Map<String, String> = mapOf(
        "FERN (Fern export)" to mapper.mapping(ImportType.FERN, "Date,Title,Tags"),
        "FERN (v2, with currency)" to mapper.mapping(ImportType.FERN, "Date,Title,Currency"),
        "FERN (v1)" to mapper.mapping(ImportType.FERN, "Date,Title"),
    ).plus(
        ImportType.entries.filter { it != ImportType.FERN }.associate { it.name to mapper.mapping(it, null) },
    ).mapValues { describe(it.value) }

    @Test
    fun `every supported app keeps its columns`() {
        all() shouldBe EXPECTED
    }

    @Test
    fun `all ten app types have a mapping, and Wallet by BudgetBakers alone is normalised`() {
        ImportType.entries.size shouldBe 10
        ImportType.entries.forEach { mapper.mapping(it, null) } // none throws
        val normalizer = CSVNormalizer()
        normalizer.normalize("a,b;c", ImportType.WALLET_BY_BUDGET_BAKERS) shouldBe "a b,c"
        ImportType.entries.filter { it != ImportType.WALLET_BY_BUDGET_BAKERS }.forEach {
            normalizer.normalize("a,b;c", it) shouldBe "a,b;c"
        }
    }

    private companion object {
        val EXPECTED: Map<String, String> = mapOf(
            "FERN (Fern export)" to
                "type=6 amount=4 account=3 accountCurrency=5 date=0 dueDate=13 transferAmount=7 " +
                "toAccount=9 toAmount=10 toAccountCurrency=11 category=2 title=1 description=12 " +
                "fernExport=true",
            "FERN (v2, with currency)" to
                "type=6 amount=4 account=3 accountCurrency=5 accountOrderNum=16 accountColor=15 " +
                "accountIcon=21 date=0 dueDate=13 transferAmount=7 toAccount=9 toAmount=10 " +
                "toAccountCurrency=11 toAccountColor=19 toAccountOrderNum=20 toAccountIcon=23 " +
                "category=2 categoryOrderNum=18 categoryColor=17 categoryIcon=22 title=1 " +
                "description=12",
            "FERN (v1)" to
                "type=5 amount=4 account=3 date=0 dueDate=9 transferAmount=6 toAccount=7 " +
                "category=2 title=1 description=8",
            "MONEY_MANAGER" to
                "type=6 amount=8 account=1 accountCurrency=9 date=0 category=2 title=4 " +
                "description=7",
            "WALLET_BY_BUDGET_BAKERS" to
                "type=5 amount=3 account=0 accountCurrency=2 date=9 category=1 title=8",
            "SPENDEE" to
                "type=2 amount=4 account=1 accountCurrency=5 date=0 category=3 title=6",
            "MONEFY" to
                "defaultTypeToExpense=true amount=3 account=1 accountCurrency=4 date=0 " +
                "dateOnlyFormat=dd/MM/yyyy category=2 title=7",
            "ONE_MONEY" to
                "type=1 amount=4 account=2 accountCurrency=5 date=0 category=3 title=9",
            "BLUE_COINS" to
                "type=0 amount=4 account=9 accountCurrency=5 date=1 category=8 title=3 " +
                "description=10",
            "KTW_MONEY_MANAGER" to
                "type=1 amount=3 account=6 accountCurrency=4 date=0 category=2 title=5",
            "FORTUNE_CITY" to
                "amount=2 account=0 accountCurrency=3 date=4 category=1 title=5",
            "FINANCISTO" to
                "type=10 defaultTypeToExpense=true amount=3 account=2 accountCurrency=4 date=0 " +
                "timeOnly=1 transferAmount=3 category=7 title=9 description=12",
        )
    }
}
