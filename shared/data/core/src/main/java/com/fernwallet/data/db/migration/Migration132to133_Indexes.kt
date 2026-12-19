package com.fernwallet.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * PERF-02 and FIN-08. Additive only: indexes for the lookups the DAOs run on every screen, and a
 * nullable `exchange_rates.updatedAt`, NULL (unknown) for every rate stored before. No row is
 * changed or removed, and no foreign key is added: dangling references stay as they are (FIN-02).
 * The index names and columns must match the @Entity declarations; Migration132to133SchemaTest
 * checks them against Room's exported v133 schema.
 */
@Suppress("ClassNaming", "MagicNumber") // database versions
class Migration132to133_Indexes : Migration(132, 133) {
    override fun migrate(db: SupportSQLiteDatabase) {
        STATEMENTS.forEach(db::execSQL)
    }

    companion object {
        /** Table to the column lists of its indexes, in the order Room names them. */
        val INDEXES = listOf(
            "transactions" to listOf("accountId", "dateTime"), // account screens, balances
            "transactions" to listOf("toAccountId", "dateTime"), // transfers into an account
            "transactions" to listOf("categoryId", "dateTime"), // category screens, reports
            "transactions" to listOf("dateTime"), // Home and reports for a period
            "transactions" to listOf("dueDate"), // upcoming and overdue
            "transactions" to listOf("recurringRuleId"), // planned payments
            "transactions" to listOf("loanId"),
            "transactions" to listOf("loanRecordId"),
            "tags_association" to listOf("associatedId"), // tags of a transaction (tagId is the key's prefix)
            "loan_records" to listOf("loanId"),
        )

        fun indexName(table: String, columns: List<String>): String = "index_${table}_${columns.joinToString("_")}"

        val STATEMENTS = INDEXES.map { (table, columns) ->
            "CREATE INDEX IF NOT EXISTS `${indexName(table, columns)}` ON `$table` " +
                columns.joinToString(prefix = "(", postfix = ")") { "`$it`" }
        } + "ALTER TABLE exchange_rates ADD COLUMN `updatedAt` INTEGER"
    }
}
