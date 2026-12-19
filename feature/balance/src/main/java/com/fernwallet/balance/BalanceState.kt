package com.fernwallet.balance

import androidx.compose.runtime.Immutable
import com.fernwallet.domain.insights.InsightsResult
import com.fernwallet.domain.insights.InsightsSpan
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentMapOf
import java.util.UUID

@Immutable
@Suppress("DataClassDefaultValues")
data class BalanceState(
    val span: InsightsSpan = InsightsSpan.SixMonths,
    val loading: Boolean = true,
    val failed: Boolean = false,
    /** Null until the first load finishes. While a newer span loads, the previous result stays on screen. */
    val insights: InsightsResult? = null,
    /** The month the charts are pointing at, an index into the series (the latest by default). */
    val selected: Int = 0,
    /** Category names by id; a missing id (and null) is "Unspecified". */
    val categoryNames: ImmutableMap<UUID, String> = persistentMapOf(),
    /** The user's "Hide balance" setting: amounts show as dots until the eye is tapped. */
    val hidden: Boolean = false,
)
