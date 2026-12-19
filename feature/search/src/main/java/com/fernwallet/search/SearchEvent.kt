@file:Suppress("DataClassTypedIDs")

package com.fernwallet.search

import com.fernwallet.base.model.TransactionType
import com.fernwallet.domain.bulk.BulkChange
import com.fernwallet.legacy.data.model.TimePeriod
import java.math.BigDecimal
import java.util.UUID

sealed interface SearchEvent {
    data class Search(val query: String) : SearchEvent

    data class SetTypes(val types: Set<TransactionType>) : SearchEvent
    data class SetAccounts(val ids: Set<UUID>) : SearchEvent

    /** A `null` entry is "no category". */
    data class SetCategories(val ids: Set<UUID?>) : SearchEvent
    data class SetTags(val ids: Set<UUID>) : SearchEvent
    data class SetPeriod(val period: TimePeriod?) : SearchEvent
    data class SetAmount(val min: BigDecimal?, val max: BigDecimal?) : SearchEvent
    data object ClearFilters : SearchEvent
    data class RemoveRecent(val query: String) : SearchEvent
    data object ClearRecent : SearchEvent

    data class ToggleSelect(val id: UUID) : SearchEvent
    data object ClearSelection : SearchEvent
    data class Bulk(val change: BulkChange) : SearchEvent

    /** Keeps the current search as a report filter (Reports lists it). */
    data class SaveAsReport(val name: String) : SearchEvent
}
