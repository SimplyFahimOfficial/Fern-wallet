package com.fernwallet.ui.selection

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fernwallet.domain.bulk.BulkChange
import com.fernwallet.domain.bulk.SelectedAmount
import com.fernwallet.domain.bulk.SelectionTotal
import com.fernwallet.domain.bulk.SelectionTotals
import com.fernwallet.domain.insights.RateTable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.UUID

/**
 * The selection of one list screen: which transactions are ticked, and the one running bulk change. A screen's
 * ViewModel holds one; the list reads [ids], the bar reads [total], and the actions call [run]. A second change
 * while one runs is ignored (no double submit).
 */
@Stable
class SelectionHost(private val actions: BulkActions, private val scope: CoroutineScope) {
    var ids: Set<UUID> by mutableStateOf(emptySet())
        private set
    var busy: Boolean by mutableStateOf(false)
        private set
    private var rates: RateTable? by mutableStateOf(null)

    val active: Boolean get() = ids.isNotEmpty()

    fun toggle(id: UUID) {
        ids = if (id in ids) ids - id else ids + id
        if (rates == null) scope.launch { rates = runCatching { actions.rates() }.getOrNull() }
    }

    fun clear() {
        ids = emptySet()
    }

    /** Drops selected transactions the list no longer shows (deleted elsewhere, filtered out). */
    fun retain(visible: Collection<UUID>) {
        val keep = ids.intersect(visible.toSet())
        if (keep.size != ids.size) ids = keep
    }

    /**
     * The bar's total for [items] (the selected transactions), or null until the rates are read. [items] is only
     * called when something is selected, so an empty selection costs no scan of the list.
     */
    fun total(items: () -> List<SelectedAmount>): SelectionTotal? {
        if (ids.isEmpty()) return null
        return rates?.let { SelectionTotals.compute(items(), it) }
    }

    fun run(change: BulkChange) {
        if (busy || ids.isEmpty()) return
        busy = true
        val chosen = ids
        scope.launch {
            try {
                actions.run(chosen, change)
                clear()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "The bulk change failed; nothing was changed")
            } finally {
                busy = false
            }
        }
    }
}
