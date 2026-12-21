package com.fernwallet.data.db.migration

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.File

/** JVM guard for 134 -> 135: only a nullable `backgroundDesign` TEXT column is added to accounts. */
class Migration134to135SchemaTest {
    private fun entities(version: Int): Map<String, JsonObject> =
        Json.parseToJsonElement(File("schemas/com.fernwallet.data.db.FernRoomDatabase/$version.json").readText())
            .jsonObject["database"]!!.jsonObject["entities"]!!.jsonArray
            .map { it.jsonObject }
            .associateBy { it["tableName"]!!.jsonPrimitive.content }

    private fun JsonObject.fields(): List<JsonObject> = this["fields"]!!.jsonArray.map { it.jsonObject }

    @Test
    fun `adds only a nullable backgroundDesign text column to accounts`() {
        val before = entities(
            134
        ).getValue("accounts").fields().associateBy { it["columnName"]!!.jsonPrimitive.content }
        val after = entities(135).getValue("accounts").fields().associateBy { it["columnName"]!!.jsonPrimitive.content }

        (after.keys - before.keys) shouldBe setOf("backgroundDesign")
        before.keys.forEach { after.getValue(it) shouldBe before.getValue(it) }
        after.getValue("backgroundDesign").let {
            it["affinity"]!!.jsonPrimitive.content shouldBe "TEXT"
            (it["notNull"]?.jsonPrimitive?.content ?: "false") shouldBe "false"
        }
        Migration134to135_CardDesigns.STATEMENTS.size shouldBe 1
    }

    @Test
    fun `every other table is exactly as it was`() {
        val before = entities(134)
        val after = entities(135)
        after.keys shouldBe before.keys
        (before.keys - "accounts").forEach { after.getValue(it) shouldBe before.getValue(it) }
    }
}
