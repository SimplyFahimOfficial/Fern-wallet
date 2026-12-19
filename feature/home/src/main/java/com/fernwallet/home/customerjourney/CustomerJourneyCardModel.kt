package com.fernwallet.home.customerjourney

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.fernwallet.base.time.TimeProvider
import com.fernwallet.design.l0_system.Gradient
import com.fernwallet.domain.RootScreen
import com.fernwallet.legacy.FernWalletCtx
import com.fernwallet.navigation.Navigation

@Immutable
data class CustomerJourneyCardModel(
    val id: String,
    @Suppress("MaximumLineLength", "ParameterWrapping", "MaxLineLength", "ParameterListWrapping")
    val condition: suspend (trnCount: Long, plannedPaymentsCount: Long, fernContext: FernWalletCtx, deps: CustomerJourneyDeps) -> Boolean,
    val title: String,
    val description: String,
    val cta: String?,
    @DrawableRes val ctaIcon: Int,

    val hasDismiss: Boolean = true,

    val background: Gradient,
    val onAction: (Navigation, FernWalletCtx, RootScreen) -> Unit
)

@Immutable
data class CustomerJourneyDeps(
    val timeProvider: TimeProvider,
)
