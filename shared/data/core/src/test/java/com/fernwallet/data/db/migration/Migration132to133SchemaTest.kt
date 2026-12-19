package com.fernwallet.data.db.migration

import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File

/**
 * JVM guard for 132 -> 133: the migration creates exactly the indexes Room declares (same names,
 * columns and SQL), adds only the nullable `exchange_rates.updatedAt`, and no table loses or
 * changes a column. (FernRoomDatabaseMigrationTest runs it on a device, with data.)
 */
class Migration132to133SchemaTest {
    private fun entities(version: Int): Map<String, JsonObject> =
        Json.parseToJsonElement(File("schemas/com.fernwallet.data.db.FernRoomDatabase/$version.json").readText())
            .jsonObject["database"]!!.jsonObject["entities"]!!.jsonArray
            .map { it.jsonObject }
            .associateBy { it["tableName"]!!.jsonPrimitive.content }

    private fun JsonObject.list(key: String): List<JsonObject> = this[key]?.jsonArray?.map { it.jsonObject }.orEmpty()

    private fun JsonObject.text(key: String) = this[key]!!.jsonPrimitive.content

    @Test
    fun `creates exactly Room's indexes, with Room's SQL`() {
        val expected = entities(133).flatMap { (table, entity) ->
            entity.list("indices").map { it.text("createSql").replace("\${TABLE_NAME}", table) }
        }
        val created = Migration132to133_Indexes.STATEMENTS.filter { it.startsWith("CREATE INDEX") }
        created shouldContainExactlyInAnyOrder expected
        // 132 had none, so nothing existing is replaced.
        entities(132).values.flatMap { it.list("indices") } shouldBe emptyList()
    }

    @Test
    fun `adds only a nullable updatedAt to exchange_rates and changes no other column`() {
        val before = entities(132)
        val after = entities(133)
        after.keys shouldBe before.keys
        after.forEach { (table, entity) ->
            val added = entity.list("fields") - before.getValue(table).list("fields").toSet()
            val removed = before.getValue(table).list("fields") - entity.list("fields").toSet()
            removed shouldBe emptyList()
            if (table == "exchange_rates") {
                val field = added.single()
                field.text("columnName") shouldBe "updatedAt"
                field.text("affinity") shouldBe "INTEGER"
                (field["notNull"]?.jsonPrimitive?.content ?: "false") shouldBe "false" // Room omits it when nullable
                field["defaultValue"] shouldBe null
            } else {
                added shouldBe emptyList()
            }
        }
        Migration132to133_Indexes.STATEMENTS.last() shouldBe "ALTER TABLE exchange_rates ADD COLUMN `updatedAt` INTEGER"
    }
}
