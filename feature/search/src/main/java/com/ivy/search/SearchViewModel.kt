package com.ivy.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.viewModelScope
import com.ivy.base.legacy.TransactionHistoryItem
import com.ivy.base.threading.DispatchersProvider
import com.ivy.base.trace.traceAsync
import com.ivy.data.model.Category
import com.ivy.data.model.primitive.NotBlankTrimmedString
import com.ivy.data.repository.CategoryRepository
import com.ivy.data.repository.TransactionRepository
import com.ivy.legacy.datamodel.Account
import com.ivy.legacy.utils.getDefaultFIATCurrency
import com.ivy.ui.ComposeViewModel
import com.ivy.wallet.domain.action.account.AccountsAct
import com.ivy.wallet.domain.action.settings.BaseCurrencyAct
import com.ivy.wallet.domain.action.transaction.TrnsWithDateDivsAct
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@Stable
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val trnsWithDateDivsAct: TrnsWithDateDivsAct,
    private val accountsAct: AccountsAct,
    private val categoryRepository: CategoryRepository,
    private val baseCurrencyAct: BaseCurrencyAct,
    private val transactionRepository: TransactionRepository,
    private val dispatchers: DispatchersProvider,
) : ComposeViewModel<SearchState, SearchEvent>() {

    private val transactions =
        mutableStateOf<ImmutableList<TransactionHistoryItem>>(persistentListOf())
    private val baseCurrency = mutableStateOf<String>(getDefaultFIATCurrency().currencyCode)
    private val accounts = mutableStateOf<ImmutableList<Account>>(persistentListOf())
    private val categories = mutableStateOf<ImmutableList<Category>>(persistentListOf())
    private val searchQuery = mutableStateOf("")

    // Only the latest query runs: a newer keystroke cancels it, so an older, slower result can never
    // replace a newer one.
    private var searchJob: Job? = null

    @Composable
    override fun uiState(): SearchState {
        LaunchedEffect(Unit) {
            search(searchQuery.value)
        }

        return SearchState(
            searchQuery = searchQuery.value,
            transactions = transactions.value,
            baseCurrency = baseCurrency.value,
            accounts = accounts.value,
            categories = categories.value,
        )
    }

    override fun onEvent(event: SearchEvent) {
        when (event) {
            is SearchEvent.Search -> search(event.query)
        }
    }

    private fun search(query: String) {
        searchQuery.value = query
        val normalizedQuery = query.lowercase().trim()

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MILLIS) // typing: wait for a pause
            val queryResult = traceAsync("FernSearch") {
                withContext(dispatchers.io) {
                    val filteredTransactions = transactionRepository
                        .findAllByTitleOrDescriptionLike(likePattern(normalizedQuery))
                        .filter { transaction ->
                            transaction.title.matchesQuery(normalizedQuery) ||
                                transaction.description.matchesQuery(normalizedQuery)
                        }
                    trnsWithDateDivsAct(
                        TrnsWithDateDivsAct.Input(
                            baseCurrency = baseCurrencyAct(Unit),
                            transactions = filteredTransactions
                        )
                    ).toImmutableList()
                }
            }

            transactions.value = queryResult
            baseCurrency.value = baseCurrencyAct(Unit)
            accounts.value = accountsAct(Unit)
            categories.value = categoryRepository.findAll().toImmutableList()
        }
    }

    // The exact rule (Unicode-aware, case-insensitive); the SQL pattern only narrows the rows to check.
    private fun NotBlankTrimmedString?.matchesQuery(query: String): Boolean {
        return this?.value?.lowercase()?.contains(query) == true
    }

    private companion object {
        const val DEBOUNCE_MILLIS = 150L
    }
}

/**
 * The SQL LIKE pattern for a search: `%query%` with `%`, `_` and `\` escaped (by `\`). SQLite's LIKE
 * ignores case for ASCII letters only, so every other character becomes `_` (exactly one character), as
 * do `i` and `k`, which Kotlin also gets from lower-casing `İ` and the Kelvin sign. Lower-casing keeps
 * one character per character except `İ`, which becomes `i` + U+0307: a U+0307 in the query may stand
 * for no character of the title, so it becomes `%`. The pattern then matches every row the exact Kotlin
 * rule does (and still has one position per typed character, so non-Latin queries stay selective); that
 * rule filters the rest.
 *
 * Only the first [MaxPatternCodePoints] characters of the query go into the pattern, so it stays far
 * below SQLite's 50,000-byte LIKE limit for any pasted text. A row containing the whole query contains
 * its beginning too, so this only widens the candidates; the whole query still decides the match.
 */
internal fun likePattern(query: String): String = buildString {
    append('%')
    // SQLite ends a LIKE pattern at NUL, so only the part before it is used (it only widens the candidates).
    query.substringBefore('\u0000').codePoints().limit(MaxPatternCodePoints.toLong()).forEach { codePoint ->
        when {
            codePoint in LikeSpecial -> append('\\').appendCodePoint(codePoint)
            codePoint < AsciiLimit && codePoint != 'i'.code && codePoint != 'k'.code -> appendCodePoint(codePoint)
            codePoint == CombiningDotAbove -> append('%')
            else -> append('_')
        }
    }
    append('%')
}

private const val AsciiLimit = 128
private const val CombiningDotAbove = 0x0307
private const val MaxPatternCodePoints = 1_000 // at most ~8 KB of pattern (2 chars x 4 bytes each)
private val LikeSpecial = setOf('%'.code, '_'.code, '\\'.code)
