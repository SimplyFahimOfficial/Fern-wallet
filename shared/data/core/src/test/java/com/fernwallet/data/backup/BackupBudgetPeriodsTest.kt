package com.fernwallet.data.backup

import com.fernwallet.data.db.entity.BudgetEntity
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.jsonObject
import org.junit.Test
import java.time.Instant
import java.util.UUID

/**
 * NEW-08 and backups: the budget's two new fields travel in a backup, an older backup without them restores the
 * budget as the monthly one it was, and a backup with fields or values this version doesn't know still reads.
 * (The backup format ignores unknown keys, see docs/BACKUP_FORMAT.md, so an older Fern reads a newer backup too.)
 */
class BackupBudgetPeriodsTest {
    private val json = com.fernwallet.base.di.KotlinxSerializationModule.provideJson()
    private val id = UUID.fromString("00000000-0000-0000-0000-000000000001")

    @Test
    fun `a budget from before periods restores as a monthly budget with no creation time`() {
        val old = """{"name":"Food","amount":300.0,"categoryIdsSerialized":null,"accountIdsSerialized":null,
            "isSynced":false,"isDeleted":false,"orderId":1.0,"id":"$id"}"""

        val budget = json.decodeFromString<BudgetEntity>(old)

        budget.period shouldBe "MONTH"
        budget.createdAt shouldBe null
        budget.amount shouldBe 300.0
    }

    @Test
    fun `period and creation time survive a round trip`() {
        val budget = BudgetEntity(
            name = "Coffee",
            amount = 20.0,
            categoryIdsSerialized = null,
            accountIdsSerialized = null,
            orderId = 2.0,
            period = "WEEK",
            createdAt = Instant.parse("2026-12-01T08:30:00Z"),
            id = id,
        )

        val text = json.encodeToString(BudgetEntity.serializer(), budget)

        json.parseToJsonElement(text).jsonObject.keys.containsAll(listOf("period", "createdAt")) shouldBe true
        json.decodeFromString<BudgetEntity>(text) shouldBe budget
    }

    @Test
    fun `a value or field this version does not know does not stop the restore`() {
        val future = """{"name":"Food","amount":300.0,"categoryIdsSerialized":null,"accountIdsSerialized":null,
            "isSynced":false,"isDeleted":false,"orderId":1.0,"period":"QUARTER","rollover":true,"id":"$id"}"""

        val budget = json.decodeFromString<BudgetEntity>(future)

        budget.period shouldBe "QUARTER" // kept as text; the app reads an unknown period as MONTH (BudgetPeriod.parse)
        budget.createdAt shouldBe null
    }

    @Test
    fun `a monthly budget is written exactly as before, the new fields only when they are not the default`() {
        val monthly = BudgetEntity("A", 1.0, null, null, orderId = 0.0, id = id)

        val keys = json.parseToJsonElement(json.encodeToString(BudgetEntity.serializer(), monthly)).jsonObject.keys

        keys.containsAll(listOf("name", "amount", "orderId", "id")) shouldBe true
        keys.contains("period") shouldBe false
        keys.contains("createdAt") shouldBe false
    }
}
