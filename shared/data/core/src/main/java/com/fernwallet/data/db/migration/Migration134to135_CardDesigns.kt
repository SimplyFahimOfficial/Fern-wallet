package com.fernwallet.data.db.migration

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Card designs: one nullable column on accounts, so every existing row reads NULL, which is the background it
 * already has. Additive; no row is changed. Migration134to135SchemaTest checks it against Room's exported v135 schema.
 */
@Suppress("ClassNaming", "MagicNumber") // database versions
class Migration134to135_CardDesigns : Migration(134, 135) {
    override fun migrate(db: SupportSQLiteDatabase) {
        STATEMENTS.forEach(db::execSQL)
    }

    companion object {
        val STATEMENTS = listOf("ALTER TABLE accounts ADD COLUMN `backgroundDesign` TEXT")
    }
}
