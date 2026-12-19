package com.fernwallet.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.fernwallet.data.datasource.AppearanceDataSource
import com.fernwallet.data.datasource.SupportCardsDataSource
import com.fernwallet.data.datastore.DatastoreKeys
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * The DataStore preferences a backup carries: appearance and feature switches. An allow-list, never a copy of
 * the whole store: the store also holds one-time flags (the accepted disclaimer, dismissed cards) and the
 * leftovers of removed features (a GitHub token), none of which may travel.
 *
 * Values come from a file, so each is checked before it is stored; a value that doesn't pass is ignored.
 */
interface BackupPreferences {
    /** The allow-listed preferences that are set, as text: booleans "true"/"false", appearance as stored. */
    suspend fun read(): Map<String, String>

    /**
     * Stores the valid entries of [values]. With [exact] a preference that is allowed but missing from [values]
     * is removed (going back to a copy of the preferences); without it, such a preference is left as it is.
     */
    suspend fun apply(values: Map<String, String>, exact: Boolean)
}

internal object NoBackupPreferences : BackupPreferences {
    override suspend fun read(): Map<String, String> = emptyMap()
    override suspend fun apply(values: Map<String, String>, exact: Boolean): Unit = Unit
}

class DataStoreBackupPreferences @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : BackupPreferences {

    override suspend fun read(): Map<String, String> {
        val stored = dataStore.data.first()
        val values = linkedMapOf<String, String>()
        stored[AppearanceDataSource.AppearanceKey]?.takeIf(::isValidAppearance)?.let { values[APPEARANCE] = it }
        booleanKeys.forEach { (name, key) -> stored[key]?.let { values[name] = it.toString() } }
        return values
    }

    override suspend fun apply(values: Map<String, String>, exact: Boolean) {
        dataStore.edit { prefs ->
            val appearance = values[APPEARANCE]?.takeIf(::isValidAppearance)
            when {
                appearance != null -> prefs[AppearanceDataSource.AppearanceKey] = appearance
                exact -> prefs.remove(AppearanceDataSource.AppearanceKey)
            }
            booleanKeys.forEach { (name, key) ->
                val flag = values[name]?.let(::parseFlag)
                when {
                    flag != null -> prefs[key] = flag
                    exact -> prefs.remove(key)
                }
            }
        }
    }

    companion object {
        const val APPEARANCE = "appearance_v1"
        const val SUPPORT_CARD = "home_support_card_enabled"

        /**
         * Keys of the switches in `FernFeatures`; a test in `:shared:domain` fails if a feature is added there
         * and not here, so a new switch is a decision about backups, not an oversight.
         */
        val FEATURE_KEYS = listOf(
            "sort_categories_ascending",
            "compact_account_ui",
            "compact_category_ui",
            "show_title_suggestions",
            "search_categories",
            "hide_total_balance",
            "show_decimal_number",
            "enable_standard_keypad_layout",
            "show_account_color",
            "compact_transaction_rows",
        )

        private val booleanKeys: Map<String, Preferences.Key<Boolean>> =
            FEATURE_KEYS.associate { "feature_$it" to DatastoreKeys.fernFeature(it) } +
                (SUPPORT_CARD to SupportCardsDataSource.PermanentSupportCardKey)

        /** Every key a backup may carry. */
        val ALLOWED_KEYS: Set<String> = booleanKeys.keys + APPEARANCE

        // The encoding is ASCII text (see Appearance.kt); decodeAppearance skips what it doesn't know.
        private const val MAX_APPEARANCE_CHARS = 32 * 1024

        internal fun isValidAppearance(value: String): Boolean =
            value.length <= MAX_APPEARANCE_CHARS && value.all { it in ' '..'~' }

        private fun parseFlag(value: String): Boolean? = when (value) {
            "true" -> true
            "false" -> false
            else -> null
        }
    }
}
