package com.ivy.exchangerates

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import arrow.core.Either
import arrow.core.raise.either
import arrow.core.raise.ensure
import com.ivy.base.Toaster
import com.ivy.base.legacy.refreshWidget
import com.ivy.base.threading.DispatchersProvider
import com.ivy.base.time.TimeProvider
import com.ivy.data.model.ExchangeRate
import com.ivy.data.model.primitive.AssetCode
import com.ivy.data.model.primitive.PositiveDouble
import com.ivy.data.repository.CurrencyRepository
import com.ivy.data.repository.ExchangeRatesRepository
import com.ivy.exchangerates.data.RateUi
import com.ivy.ui.ComposeViewModel
import com.ivy.ui.R
import com.ivy.wallet.domain.data.IvyCurrency
import com.ivy.widget.balance.WalletBalanceWidgetReceiver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import javax.inject.Inject

/**
 * Exchange rates are entered by the user; Fern never downloads them. Rates downloaded by versions
 * before that stay as they were (with an unknown date) until the user edits or deletes them.
 */
@Stable
@HiltViewModel
class ExchangeRatesViewModel @Inject constructor(
    private val currencyRepo: CurrencyRepository,
    private val exchangeRatesRepo: ExchangeRatesRepository,
    private val dispatchers: DispatchersProvider,
    private val toaster: Toaster,
    private val timeProvider: TimeProvider,
) : ComposeViewModel<RatesState, RatesEvent>() {
    private var searchQuery by mutableStateOf("")
    private var baseCurrency by mutableStateOf<AssetCode?>(null)

    private fun toUi(exchangeRate: ExchangeRate): RateUi = RateUi(
        from = exchangeRate.baseCurrency.code,
        to = exchangeRate.currency.code,
        rate = exchangeRate.rate.value,
        updatedAt = exchangeRate.updatedAt,
        mayBeOutdated = exchangeRate.updatedAt
            ?.let { Duration.between(it, timeProvider.utcNow()) > Duration.ofDays(OUTDATED_AFTER_DAYS) } ?: true,
    )

    @Composable
    override fun uiState(): RatesState {
        LaunchedEffect(Unit) {
            baseCurrency = currencyRepo.getBaseCurrency()
        }

        val rates = getRates()

        return RatesState(
            baseCurrency = baseCurrency?.code ?: "",
            manual = rates.filter { it.manualOverride }.map(::toUi).toImmutableList(),
            savedEarlier = rates.filter { !it.manualOverride }.map(::toUi).toImmutableList(),
        )
    }

    @Composable
    private fun getRates(): List<ExchangeRate> {
        val rates by remember { exchangeRatesRepo.findAll() }
            .collectAsState(initial = emptyList())

        return rates.filter {
            if (searchQuery.isNotBlank()) {
                it.currency.code.contains(searchQuery, ignoreCase = true)
            } else {
                true
            }
        }.filter { baseCurrency == it.baseCurrency }
    }

    // region Event Handling
    override fun onEvent(event: RatesEvent) {
        viewModelScope.launch {
            when (event) {
                is RatesEvent.DeleteRate -> handleDelete(event)
                is RatesEvent.Search -> searchQuery = event.query.trim()
                // An existing pair keeps its codes (older versions stored codes Fern no longer lists).
                is RatesEvent.UpdateRate -> save(event.rate.from, event.rate.to, event.newRate, newPair = false)
                is RatesEvent.AddRate -> save(event.rate.from, event.rate.to, event.rate.rate, newPair = true)
            }
        }
    }

    private suspend fun handleDelete(event: RatesEvent.DeleteRate) {
        withContext(dispatchers.io) {
            either {
                exchangeRatesRepo.deleteByBaseCurrencyAndCurrency(
                    baseCurrency = AssetCode.from(event.rate.from).bind(),
                    currency = AssetCode.from(event.rate.to).bind()
                )
            }.onRight { refreshWidget(WalletBalanceWidgetReceiver::class.java) }.onLeft { toaster.show(it) }
        }
    }

    private suspend fun save(from: String, to: String, rate: Double, newPair: Boolean) {
        withContext(dispatchers.io) {
            when (val result = validRate(from, to, rate, timeProvider.utcNow(), newPair)) {
                is Either.Right -> {
                    exchangeRatesRepo.save(result.value)
                    refreshWidget(WalletBalanceWidgetReceiver::class.java)
                }
                is Either.Left -> toaster.show(result.value)
            }
        }
    }
    // endregion

    private companion object {
        const val OUTDATED_AFTER_DAYS = 30L
    }
}

/**
 * A rate the user may save: the currencies differ, the rate is finite and above zero, and for a
 * [newPair] both currencies are ones Fern knows (fiat or its crypto list). The error is a string resource.
 */
internal fun validRate(
    from: String,
    to: String,
    rate: Double,
    now: java.time.Instant,
    newPair: Boolean,
): Either<Int, ExchangeRate> =
    either {
        val base = code(from, newPair) ?: raise(R.string.exchange_rate_invalid_currency)
        val currency = code(to, newPair) ?: raise(R.string.exchange_rate_invalid_currency)
        ensure(base != currency) { R.string.exchange_rate_same_currency }
        ExchangeRate(
            baseCurrency = base,
            currency = currency,
            rate = PositiveDouble.from(rate).getOrNull() ?: raise(R.string.exchange_rate_invalid_rate),
            manualOverride = true,
            updatedAt = now,
        )
    }

private fun code(code: String, mustBeKnown: Boolean): AssetCode? {
    val normalized = code.trim().uppercase()
    if (mustBeKnown && IvyCurrency.fromCode(normalized) == null) return null
    return AssetCode.from(normalized).getOrNull()
}
