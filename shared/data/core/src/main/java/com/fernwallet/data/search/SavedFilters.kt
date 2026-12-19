@file:Suppress("DataClassDefaultValues", "DataClassTypedIDs", "DataClassFunctions")

package com.fernwallet.data.search

import com.fernwallet.base.legacy.SharedPrefs
import com.fernwallet.base.model.TransactionType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

/**
 * A filter the user keeps to use again (NEW-04: "save this search as a report"). Everything is by id, so
 * an account, category or tag that has been deleted since simply no longer matches anything; [period] is
 * relative where the user picked "this month", so a saved monthly report stays current.
 *
 * Stored on the device only (see [SavedFilterStore]); not part of a backup.
 */
@Serializable
data class SavedFilter(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("types") val types: List<TransactionType> = emptyList(),
    @SerialName("period") val period: SavedPeriod? = null,
    @SerialName("accountIds") val accountIds: List<String> = emptyList(),
    /** An empty string stands for "no category". Null: every category. */
    @SerialName("categoryIds") val categoryIds: List<String>? = null,
    @SerialName("includeText") val includeText: List<String> = emptyList(),
    @SerialName("excludeText") val excludeText: List<String> = emptyList(),
    @SerialName("includeTagIds") val includeTagIds: List<String> = emptyList(),
    @SerialName("excludeTagIds") val excludeTagIds: List<String> = emptyList(),
    /** Decimal text, so no digit is lost to a double. */
    @SerialName("minAmount") val minAmount: String? = null,
    @SerialName("maxAmount") val maxAmount: String? = null,
) {
    fun amountRange(): AmountRange? {
        val min = minAmount?.toBigDecimalOrNull()
        val max = maxAmount?.toBigDecimalOrNull()
        return if (min == null && max == null) null else AmountRange(min, max)
    }
}

/** The ids in [this] that are UUIDs; stored text that isn't one (a damaged entry) is skipped. */
fun List<String>.toUuidSet(): Set<UUID> = mapNotNullTo(
    mutableSetOf()
) { runCatching { UUID.fromString(it) }.getOrNull() }

/** How a saved period is read again: the moving ones relative to today, the others as stored. */
@Serializable
data class SavedPeriod(
    /** [THIS_MONTH], [LAST_MONTH], [MONTH], [LAST_N] or [RANGE]. */
    @SerialName("kind") val kind: String,
    /** [MONTH]: the year; [LAST_N]: how many; [RANGE]: from, in epoch milliseconds (null: open). */
    @SerialName("a") val a: Long? = null,
    /** [MONTH]: the month (1-12); [RANGE]: to, in epoch milliseconds (null: open). */
    @SerialName("b") val b: Long? = null,
    /** [LAST_N]: the unit, an `IntervalType` name. */
    @SerialName("unit") val unit: String? = null,
) {
    companion object {
        const val THIS_MONTH = "this_month"
        const val LAST_MONTH = "last_month"
        const val MONTH = "month"
        const val LAST_N = "last_n"
        const val RANGE = "range"
    }
}

/** The saved filters, newest first, in the device's preferences. Wiped with "Delete all data". */
class SavedFilterStore @Inject constructor(private val prefs: SharedPrefs) {
    fun all(): List<SavedFilter> = decode(prefs.getString(KEY, null))

    /** Adds [filter], or replaces the one with its id. Keeps the [MaxSaved] newest. */
    fun save(filter: SavedFilter) {
        val rest = all().filter { it.id != filter.id }
        prefs.putString(KEY, encode((listOf(filter) + rest).take(MaxSaved)))
    }

    fun delete(id: String) {
        prefs.putString(KEY, encode(all().filter { it.id != id }))
    }

    companion object {
        const val KEY = "saved_filters"
        const val MaxSaved = 20
        private val json = Json { ignoreUnknownKeys = true }

        /** Never throws: unreadable stored text is "no saved filters", not a crash on the Reports screen. */
        internal fun decode(text: String?): List<SavedFilter> =
            text?.let { runCatching { json.decodeFromString(ListSerializer(SavedFilter.serializer()), it) } }
                ?.getOrNull().orEmpty().filter { it.id.isNotBlank() }

        internal fun encode(filters: List<SavedFilter>): String =
            json.encodeToString(ListSerializer(SavedFilter.serializer()), filters)
    }
}

/** The last searches the user made, newest first, on the device only. */
class RecentSearchStore @Inject constructor(private val prefs: SharedPrefs) {
    fun all(): List<String> = prefs.getString(KEY, null)?.let {
        runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }
            .getOrNull()
    }.orEmpty()

    fun add(query: String): Unit = write(Companion.withRecent(all(), query))

    fun remove(query: String): Unit = write(all() - query)

    fun clear(): Unit = prefs.remove(KEY)

    private fun write(values: List<String>): Unit =
        prefs.putString(KEY, json.encodeToString(ListSerializer(String.serializer()), values))

    companion object {
        const val KEY = "recent_searches"
        const val MaxRecent = 8
        private const val MaxLength = 100
        private val json = Json

        /**
         * [recent] with [query] first: trimmed, once (ignoring case), and not blank or longer than 100
         * characters (a pasted text is not a search to repeat). At most [MaxRecent].
         */
        fun withRecent(recent: List<String>, query: String): List<String> {
            val text = query.trim()
            if (text.isEmpty() || text.length > MaxLength) return recent
            return (listOf(text) + recent.filterNot { it.equals(text, ignoreCase = true) }).take(MaxRecent)
        }
    }
}
