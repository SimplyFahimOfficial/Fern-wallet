package com.fernwallet.base.legacy

import android.content.Context
import com.fernwallet.base.storage.StorageIdentity
import android.content.SharedPreferences
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

@Deprecated("Use Context.dataStore from com.fernwallet.data.datastore instead.")
class SharedPrefs @Inject constructor(
    @ApplicationContext
    appContext: Context
) {
    companion object {
        const val ONBOARDING_COMPLETED = "onboarding_completed"

        // -------------------------------------- UX ------------------------------------------------
        const val LAST_SELECTED_ACCOUNT_ID = "last_selected_account_id"
        const val FAB_LABEL_SHOWN = "fab_label_shown"
        const val SAVINGS_GOAL_CELEBRATED = "savings_goal_celebrated"
        // -------------------------------------- UX ------------------------------------------------

        // ----------------------------- App Settings -----------------------------------------------
        const val APP_LOCK_ENABLED = "lock_app"
        const val APP_LOCK_TIMEOUT_SECONDS = "lock_app_timeout_seconds"

        /** Defaults to the app lock's state when never set (see [hideInRecents]). */
        const val HIDE_IN_RECENTS = "hide_in_recents"
        const val BLOCK_SCREENSHOTS = "block_screenshots"
        const val NOTIFICATION_PERMISSION_ASKED = "notification_permission_asked"
        const val START_DATE_OF_MONTH = "start_date_of_month"
        const val SHOW_NOTIFICATIONS = "show_notifications"

        /** Planned-payment reminders: -1 off, 0 on the due day, N > 0 also N days before. */
        const val PLANNED_REMINDER_DAYS = "planned_reminder_days"

        /** The values Settings offers for [PLANNED_REMINDER_DAYS]; anything else (a backup) is ignored. */
        val PLANNED_REMINDER_DAY_OPTIONS = listOf(-1, 0, 1, 3, 7)
        const val PLANNED_REMINDERS_SENT = "planned_reminders_sent"
        const val HIDE_CURRENT_BALANCE = "hide_current_balance"

        /** The dark theme last left was AMOLED, so switching back to dark returns to it. */
        const val DARK_WAS_AMOLED = "dark_was_amoled"
        const val HIDE_INCOME = "hide_income"
        const val TRANSFERS_AS_INCOME_EXPENSE = "transfers_as_inc_exp"
        // ----------------------------- App Settings -----------------------------------------------

        // -------------------------------- Customer Journey ----------------------------------------
        const val _CARD_DISMISSED = "_cj_dismissed"
        // -------------------------------- Customer Journey ----------------------------------------

        // ----------------------------- Others -----------------------------------------------
        const val CATEGORY_SORT_ORDER = "categorySortOrder"
        const val DATA_BACKUP_COMPLETED = "data_backup_completed"
    }

    private val preferences = appContext.getSharedPreferences(
        StorageIdentity.names(appContext).sharedPrefs,
        Context.MODE_PRIVATE
    )

    /** Every change, as its key, for settings that must apply at once (the lock and privacy flags). */
    fun changes(): Flow<String?> = callbackFlow {
        // Preferences hold listeners weakly; this flow keeps the reference while it's collected.
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> trySend(key) }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun appLockEnabled(): Boolean = getBoolean(APP_LOCK_ENABLED, false)

    /** On by default while the app lock is on. */
    fun hideInRecents(): Boolean = getBoolean(HIDE_IN_RECENTS, appLockEnabled())

    fun has(key: String): Boolean {
        return preferences.contains(key)
    }

    val all: Map<String, *>
        get() = preferences.all

    fun putInt(key: String, value: Int) {
        val editor = preferences.edit()
        editor.putInt(key, value)
        editor.apply()
    }

    fun putFloat(key: String, value: Float) {
        val editor = preferences.edit()
        editor.putFloat(key, value)
        editor.apply()
    }

    fun putDouble(key: String, value: Double) {
        val editor = preferences.edit()
        editor.putFloat(key, value.toFloat())
        editor.apply()
    }

    fun putLong(key: String, value: Long) {
        val editor = preferences.edit()
        editor.putLong(key, value)
        editor.apply()
    }

    fun putString(key: String, value: String?) {
        val editor = preferences.edit()
        editor.putString(key, value)
        editor.apply()
    }

    /** Written to disk before it returns (`commit`): for what must survive the process being killed right after. */
    fun putStringNow(key: String, value: String?): Unit = putAllNow(mapOf(key to value))

    /**
     * Writes all [values] (null removes the key) in one `commit`: the file on disk is replaced as a whole, so after a
     * kill it has all of them or none, and they are on disk when this returns. If the commit fails it throws and the
     * old values are put back in memory (Android keeps the new ones there after a failed commit), so memory and disk
     * agree on the old state. Values are Boolean, Int, Long or String.
     */
    fun putAllNow(values: Map<String, Any?>) {
        val before = values.keys.associateWith { preferences.all[it] }
        if (!edit(values).commit()) {
            edit(before).commit()
            error("Couldn't save preferences")
        }
    }

    private fun edit(values: Map<String, Any?>): SharedPreferences.Editor = preferences.edit().also { editor ->
        values.forEach { (key, value) ->
            when (value) {
                null -> editor.remove(key)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is String -> editor.putString(key, value)
                else -> error("Unsupported preference type")
            }
        }
    }

    fun putBoolean(key: String, value: Boolean) {
        val editor = preferences.edit()
        editor.putBoolean(key, value)
        editor.apply()
    }

    fun getLong(key: String, defValue: Long): Long {
        return preferences.getLong(key, defValue)
    }

    fun getInt(key: String, defValue: Int): Int {
        return preferences.getInt(key, defValue)
    }

    fun getFloat(key: String, defValue: Float): Float {
        return preferences.getFloat(key, defValue)
    }

    fun getBoolean(key: String, defValue: Boolean): Boolean {
        return preferences.getBoolean(key, defValue)
    }

    fun getString(key: String): String {
        return preferences.getString(key, null)
            ?: throw IllegalStateException("SharePrefs key '$key' cannot be null")
    }

    fun getString(key: String, defValue: String?): String? {
        return preferences.getString(key, defValue)
    }

    fun remove(key: String) {
        preferences.edit().remove(key).apply()
    }

    /** Synchronous, so a wipe only counts as done once the file is cleared. Call off the main thread. */
    fun removeAll() {
        check(preferences.edit().clear().commit()) { "Couldn't clear preferences" }
    }
}
