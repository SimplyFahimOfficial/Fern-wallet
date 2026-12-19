package com.fernwallet.data.db.migration

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File

/**
 * JVM guard for 133 -> 134: the migration adds exactly the budget columns Room expects, `period` NOT NULL with the
 * default Room declares and `createdAt` nullable, and no other table changes at all.
 */
class Migration133to134SchemaTest {
    private fun entities(version: Int): Map<String, JsonObject> =
        Json.parseToJsonElement(File("schemas/com.fernwallet.data.db.FernRoomDatabase/$version.json").readText())
            .jsonObject["database"]!!.jsonObject["entities"]!!.jsonArray
            .map { it.jsonObject }
            .associateBy { it["tableName"]!!.jsonPrimitive.content }

    private fun JsonObject.fields(): List<JsonObject> = this["fields"]!!.jsonArray.map { it.jsonObject }

    private fun JsonObject.name() = this["columnName"]!!.jsonPrimitive.content

    @Test
    fun `adds only period and createdAt to budgets`() {
        val before = entities(133).getValue("budgets").fields().map { it.name() }
        val after = entities(134).getValue("budgets").fields().map { it.name() }

        after.filterNot { it in before } shouldContainExactly listOf("period", "createdAt")
        after.containsAll(before) shouldBe true
    }

    @Test
    fun `the new columns are what the migration's statements make`() {
        val fields = entities(134).getValue("budgets").fields().associateBy { it.name() }

        fields.getValue("period").let {
            it["affinity"]!!.jsonPrimitive.content shouldBe "TEXT"
            it["notNull"]!!.jsonPrimitive.content shouldBe "true"
            it["defaultValue"]!!.jsonPrimitive.content shouldBe "'MONTH'"
        }
        fields.getValue("createdAt").let {
            it["affinity"]!!.jsonPrimitive.content shouldBe "INTEGER"
            (it["notNull"]?.jsonPrimitive?.content ?: "false") shouldBe "false"
            it["defaultValue"] shouldBe null
        }
        Migration133to134_BudgetPeriods.STATEMENTS.size shouldBe 2
    }

    @Test
    fun `every other table is exactly as it was`() {
        val before = entities(133)
        val after = entities(134)

        after.keys shouldBe before.keys
        (before.keys - "budgets").forEach { table -> after.getValue(table) shouldBe before.getValue(table) }
    }
}
