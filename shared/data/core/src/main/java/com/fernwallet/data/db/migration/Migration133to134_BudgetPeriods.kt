package com.fernwallet.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * NEW-08: a budget gets a period and a creation time. Additive only. `period` is NOT NULL with the default
 * "MONTH", so every existing budget stays the monthly budget it was; `createdAt` is nullable, NULL (unknown)
 * for every budget made before. No row is changed or removed. Migration133to134SchemaTest checks the columns
 * against Room's exported v134 schema.
 */
@Suppress("ClassNaming", "MagicNumber") // database versions
class Migration133to134_BudgetPeriods : Migration(133, 134) {
    override fun migrate(db: SupportSQLiteDatabase) {
        STATEMENTS.forEach(db::execSQL)
    }

    companion object {
        val STATEMENTS = listOf(
            "ALTER TABLE budgets ADD COLUMN `period` TEXT NOT NULL DEFAULT 'MONTH'",
            "ALTER TABLE budgets ADD COLUMN `createdAt` INTEGER",
        )
    }
}
