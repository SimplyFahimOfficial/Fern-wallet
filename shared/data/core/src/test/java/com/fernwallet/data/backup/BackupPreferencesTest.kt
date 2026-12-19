package com.fernwallet.data.backup

import com.fernwallet.data.datasource.AppearanceDataSource
import com.fernwallet.data.datasource.SupportCardsDataSource
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupPreferencesTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `the names on the allow-list are the keys the app really uses`() {
        DataStoreBackupPreferences.APPEARANCE shouldBe AppearanceDataSource.AppearanceKey.name
        DataStoreBackupPreferences.SUPPORT_CARD shouldBe SupportCardsDataSource.PermanentSupportCardKey.name
    }

    @Test
    fun `exact apply removes allowed keys the copy didn't have, and leaves every other key alone`() = runTest {
        val store = preferencesStore(tempFolder.root)
        store.putBoolean("feature_compact_account_ui", true)
        store.putBoolean("disclaimer_accepted", true) // not ours to touch
        val preferences = DataStoreBackupPreferences(store)

        preferences.apply(emptyMap(), exact = true)

        store.snapshot() shouldBe mapOf("disclaimer_accepted" to true)
    }

    @Test
    fun `read returns only allow-listed keys`() = runTest {
        val store = preferencesStore(tempFolder.root)
        store.putBoolean("feature_show_decimal_number", false)
        store.putBoolean("disclaimer_accepted", true)
        store.putString("github_backup_pat", "token")

        DataStoreBackupPreferences(store).read() shouldBe mapOf("feature_show_decimal_number" to "false")
    }
}
