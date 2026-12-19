package com.fernwallet.balance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.fernwallet.base.threading.DispatchersProvider
import com.fernwallet.data.repository.CategoryRepository
import com.fernwallet.domain.insights.InsightsResult
import com.fernwallet.domain.insights.InsightsSpan
import com.fernwallet.domain.insights.InsightsUseCase
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.wallet.domain.action.viewmodel.home.ShouldHideBalanceAct
import com.fernwallet.ui.ComposeViewModel
import com.fernwallet.wallet.domain.action.settings.BaseCurrencyAct
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * Net worth and cash-flow trends (NEW-03). Each change of span cancels the load before it, so a slow older
 * span can never replace a newer one; while it runs the previous figures stay on screen and the charts move
 * from them to the new ones.
 */
@Stable
@HiltViewModel
class BalanceViewModel @Inject constructor(
    private val insightsUseCase: InsightsUseCase,
    private val baseCurrencyAct: BaseCurrencyAct,
    private val categoryRepository: CategoryRepository,
    private val shouldHideBalanceAct: ShouldHideBalanceAct,
    private val fernContext: FernWalletCtx,
    private val dispatchers: DispatchersProvider,
) : ComposeViewModel<BalanceState, BalanceEvent>() {

    private var span by mutableStateOf(InsightsSpan.SixMonths)
    private var loading by mutableStateOf(true)
    private var failed by mutableStateOf(false)
    private var insights by mutableStateOf<InsightsResult?>(null)
    private var selected by mutableIntStateOf(0)
    private var categoryNames by mutableStateOf<ImmutableMap<java.util.UUID, String>>(persistentMapOf())
    private var hidden by mutableStateOf(false)
    private var loadJob: Job? = null
    private var loadCount = 0

    @Composable
    override fun uiState(): BalanceState {
        LaunchedEffect(Unit) { start() }
        return snapshot()
    }

    internal suspend fun start() {
        hidden = shouldHideBalanceAct(Unit)
        load()
    }

    internal fun snapshot(): BalanceState {
        return BalanceState(
            span = span,
            loading = loading,
            failed = failed,
            insights = insights,
            selected = selected,
            categoryNames = categoryNames,
            hidden = hidden,
        )
    }

    override fun onEvent(event: BalanceEvent) {
        when (event) {
            is BalanceEvent.OnSetSpan -> if (event.span != span) {
                span = event.span
                load()
            }

            is BalanceEvent.OnSelect -> insights?.series?.points?.let { points ->
                selected = event.index.coerceIn(0, points.lastIndex)
            }
            BalanceEvent.OnToggleHidden -> hidden = !hidden
            BalanceEvent.OnRetry -> load()
        }
    }

    private fun load() {
        val wanted = span
        val mine = ++loadCount
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            loading = true
            failed = false
            try {
                val base = baseCurrencyAct(Unit)
                val result = withContext(dispatchers.io) {
                    insightsUseCase.load(wanted, fernContext.startDayOfMonth, base)
                }
                val names = withContext(dispatchers.io) { categoryRepository.findAll() }
                insights = result
                selected = result.series.points.lastIndex
                categoryNames = names.associate { it.id.value to it.name.value }.toImmutableMap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Loading the net worth trends failed")
                failed = true
            } finally {
                // Not the end of a cancelled load while a newer one is running.
                if (mine == loadCount) loading = false
            }
        }
    }
}
