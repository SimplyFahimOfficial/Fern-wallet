package com.fernwallet.balance

import com.fernwallet.domain.insights.InsightsSpan

sealed interface BalanceEvent {
    data class OnSetSpan(val span: InsightsSpan) : BalanceEvent
    data class OnSelect(val index: Int) : BalanceEvent
    data object OnToggleHidden : BalanceEvent
    data object OnRetry : BalanceEvent
}
